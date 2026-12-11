package gg.realityrp.mod.auth;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.auth.BackendApiClient.ApiException;
import gg.realityrp.mod.auth.BackendApiClient.ClientStartResult;
import gg.realityrp.mod.auth.BackendApiClient.UnlinkRequestResult;
import gg.realityrp.mod.auth.BackendApiClient.UnlinkStatusResult;
import gg.realityrp.mod.config.ModConfig;
import gg.realityrp.mod.config.SessionStore;
import gg.realityrp.mod.ui.AvatarTextureManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.util.Util;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DiscordAuthManager {

    public enum AuthState {
        LOGGED_OUT,
        AUTHENTICATING,
        LOGGED_IN
    }

    public enum UnlinkState {
        IDLE,
        REQUESTING,
        PENDING_CONFIRMATION,
        EXPIRED,
        INVALID_CODE,
        DM_FAILED,
        SUCCESS,
        NETWORK_ERROR
    }

    public enum LinkState {
        IDLE,
        LINKING,
        SUCCESS,
        ERROR
    }

    private final BackendApiClient api;
    private final SessionStore sessionStore;
    private final AvatarTextureManager avatarManager;
    private final ScheduledExecutorService scheduler;

    private volatile AuthState authState = AuthState.LOGGED_OUT;
    private volatile AccountSnapshot account;
    private volatile String jwtToken;
    private volatile boolean refreshing = false;
    private volatile String statusMessage;
    private volatile boolean statusIsError = false;
    private volatile long statusExpiresAtMillis = 0L;

    private HttpServer activeCallbackServer;
    private ScheduledFuture<?> activeLoginPoller;
    private String activeTxId;
    private String activePollSecret;
    private final AtomicBoolean loginCompleting = new AtomicBoolean(false);

    private volatile UnlinkState unlinkState = UnlinkState.IDLE;
    private volatile String unlinkMessage;
    private volatile long unlinkExpiresAtMillis = 0L;
    private ScheduledFuture<?> activeUnlinkPoller;

    private volatile LinkState linkState = LinkState.IDLE;
    private volatile String linkMessage;

    public DiscordAuthManager(ModConfig config) {
        this.api = new BackendApiClient(config);
        this.sessionStore = new SessionStore();
        this.avatarManager = new AvatarTextureManager();
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "realityrp-auth-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    public void initialize() {
        SessionStore.StoredSession saved = sessionStore.load();
        if (saved != null && saved.jwtToken != null && !saved.jwtToken.isBlank()) {
            this.jwtToken = saved.jwtToken;
            this.account = saved.cachedAccount;
            this.authState = AuthState.LOGGED_IN;
            refreshAccount(false);
        }
    }

    public AuthState authState() { return authState; }
    public AccountSnapshot account() { return account; }
    public boolean isRefreshing() { return refreshing; }
    public AvatarTextureManager avatarManager() { return avatarManager; }

    public String statusMessage() {
        if (statusMessage != null && System.currentTimeMillis() > statusExpiresAtMillis) {
            statusMessage = null;
        }
        return statusMessage;
    }

    public boolean statusIsError() { return statusIsError; }
    public UnlinkState unlinkState() { return unlinkState; }
    public String unlinkMessage() { return unlinkMessage; }
    public long unlinkExpiresAtMillis() { return unlinkExpiresAtMillis; }
    public LinkState linkState() { return linkState; }
    public String linkMessage() { return linkMessage; }

    public void startDiscordLogin() {
        if (authState == AuthState.AUTHENTICATING) {
            return;
        }
        cleanupLoginFlow();
        loginCompleting.set(false);
        authState = AuthState.AUTHENTICATING;
        setStatus("Opening Discord in browser...", false, 15_000L);

        api.executor().submit(() -> {
            try {
                HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
                int port = server.getAddress().getPort();
                this.activeCallbackServer = server;

                User mcUser = Minecraft.getInstance().getUser();
                String mcUsername = mcUser != null ? mcUser.getName() : null;

                ClientStartResult tx = api.startClientAuth(port, mcUsername);
                this.activeTxId = tx.transactionId();
                this.activePollSecret = tx.pollSecret();

                server.createContext("/callback", this::handleLoopbackCallback);
                server.setExecutor(api.executor());
                server.start();

                if (mcUser != null && mcUser.getAccessToken() != null
                        && !mcUser.getAccessToken().isBlank()
                        && !"0".equals(mcUser.getAccessToken())) {
                    try {
                        Minecraft.getInstance().services().sessionService().joinServer(
                                mcUser.getProfileId(),
                                mcUser.getAccessToken(),
                                tx.challengeId()
                        );
                        api.submitMojangProof(tx.transactionId(), tx.pollSecret(), mcUser.getName());
                    } catch (Exception e) {
                        RealityRPClientMod.LOGGER.debug("Mojang session proof skipped/unavailable: {}", e.getMessage());
                    }
                }

                Minecraft.getInstance().execute(() -> {
                    try {
                        Util.getPlatform().openUri(tx.authorizeUrl());
                    } catch (Exception e) {
                        failLogin("Could not open system browser.");
                    }
                });

                this.activeLoginPoller = scheduler.scheduleAtFixedRate(
                        () -> checkLoginWatchdog(tx.transactionId(), tx.pollSecret()),
                        3,
                        3,
                        TimeUnit.SECONDS
                );
            } catch (ApiException e) {
                failLogin(e.getMessage());
            } catch (IOException e) {
                failLogin("Could not start local authentication listener.");
            }
        });
    }

    public void cancelLogin() {
        if (authState == AuthState.AUTHENTICATING) {
            cleanupLoginFlow();
            authState = AuthState.LOGGED_OUT;
            setStatus("Discord login cancelled.", false, 4_000L);
        }
    }

    private void handleLoopbackCallback(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        String error = query.get("error");
        String message = query.get("message");
        String code = query.get("code");
        String tx = query.get("tx");

        if (error != null && !error.isBlank()) {
            String userError = (message != null && !message.isBlank())
                    ? message
                    : ("access_denied".equals(error) ? "Discord authorization was cancelled." : "Authentication failed: " + error);
            sendHtmlResponse(exchange, 400, "Authentication Cancelled", userError, false);
            failLogin(userError);
            return;
        }

        if (code == null || code.isBlank() || tx == null || !tx.equals(activeTxId)) {
            sendHtmlResponse(exchange, 400, "Invalid Callback", "Missing or mismatched authentication transaction.", false);
            failLogin("Invalid authentication callback received.");
            return;
        }

        if (!loginCompleting.compareAndSet(false, true)) {
            sendHtmlResponse(exchange, 200, "Authentication Complete", "You may close this browser tab and return to Minecraft.", true);
            return;
        }

        try {
            String token = api.exchangeClientAuthCode(activeTxId, code, activePollSecret);
            AccountSnapshot snap = api.fetchAccount(token);
            byte[] avatarPng = api.fetchAvatarPng(token);

            sendHtmlResponse(
                    exchange,
                    200,
                    "Discord Connected",
                    "Signed in as @" + snap.discordUsername() + ". You can now return to Minecraft and close this tab.",
                    true
            );

            completeLoginSuccess(token, snap, avatarPng);
        } catch (ApiException e) {
            sendHtmlResponse(exchange, 400, "Sign-In Failed", e.getMessage(), false);
            failLogin(e.getMessage());
        }
    }

    private void checkLoginWatchdog(String txId, String pollSecret) {
        if (authState != AuthState.AUTHENTICATING || loginCompleting.get()) {
            return;
        }
        try {
            JsonObject st = api.getClientAuthStatus(txId, pollSecret);
            String status = st.has("status") && !st.get("status").isJsonNull() ? st.get("status").getAsString() : "pending";
            if ("expired".equals(status)) {
                failLogin("Discord login session expired. Please try again.");
            } else if ("failed".equals(status)) {
                String msg = st.has("errorMessage") && !st.get("errorMessage").isJsonNull()
                        ? st.get("errorMessage").getAsString()
                        : "Discord authorization failed.";
                failLogin(msg);
            }
        } catch (ApiException e) {
            if (e.isUnauthorized() || e.statusCode() == 404) {
                failLogin("Discord login session expired.");
            }
        }
    }

    private void completeLoginSuccess(String token, AccountSnapshot snap, byte[] avatarPng) {
        cleanupLoginFlow();
        Minecraft.getInstance().execute(() -> {
            this.jwtToken = token;
            this.account = snap;
            this.authState = AuthState.LOGGED_IN;
            sessionStore.save(token, snap);
            if (avatarPng != null) {
                avatarManager.updateFromPngBytes(avatarPng);
            }
            setStatus(
                    snap.isLinked() ? "Discord connected & linked!" : "Discord signed in (link in-game via /link)",
                    false,
                    5_000L
            );
        });
    }

    private void failLogin(String errorMessage) {
        cleanupLoginFlow();
        Minecraft.getInstance().execute(() -> {
            this.authState = (this.jwtToken != null && this.account != null) ? AuthState.LOGGED_IN : AuthState.LOGGED_OUT;
            setStatus(errorMessage, true, 7_000L);
        });
    }

    private synchronized void cleanupLoginFlow() {
        if (activeLoginPoller != null) {
            activeLoginPoller.cancel(false);
            activeLoginPoller = null;
        }
        if (activeCallbackServer != null) {
            try {
                activeCallbackServer.stop(0);
            } catch (Exception ignored) {
            }
            activeCallbackServer = null;
        }
        activeTxId = null;
        activePollSecret = null;
    }

    public void refreshAccount(boolean liveRoleRefresh) {
        String token = this.jwtToken;
        if (token == null || token.isBlank() || refreshing) {
            return;
        }
        refreshing = true;
        if (liveRoleRefresh) {
            setStatus("Refreshing account...", false, 10_000L);
        }

        api.executor().submit(() -> {
            try {
                AccountSnapshot snap = liveRoleRefresh ? api.refreshAccount(token) : api.fetchAccount(token);
                byte[] avatarPng = api.fetchAvatarPng(token);
                Minecraft.getInstance().execute(() -> {
                    this.account = snap;
                    this.authState = AuthState.LOGGED_IN;
                    this.refreshing = false;
                    sessionStore.save(token, snap);
                    if (avatarPng != null) {
                        avatarManager.updateFromPngBytes(avatarPng);
                    }
                    if (liveRoleRefresh) {
                        setStatus(
                                snap.botOnline() || !snap.isLinked()
                                        ? "Account refreshed."
                                        : "Account refreshed (Discord bot offline for live role check).",
                                false,
                                4_000L
                        );
                    }
                });
            } catch (ApiException e) {
                Minecraft.getInstance().execute(() -> {
                    this.refreshing = false;
                    if (e.isUnauthorized()) {
                        clearLocalSession();
                        setStatus("Session expired or unlinked. Please sign in again.", true, 6_000L);
                    } else if (liveRoleRefresh) {
                        setStatus(e.getMessage(), true, 6_000L);
                    }
                });
            }
        });
    }

    public void beginUnlinkFlow() {
        resetUnlinkState();
        String token = this.jwtToken;
        if (token == null || token.isBlank()) {
            unlinkState = UnlinkState.NETWORK_ERROR;
            unlinkMessage = "Not signed in.";
            return;
        }
        if (account != null && !account.isLinked()) {
            unlinkState = UnlinkState.NETWORK_ERROR;
            unlinkMessage = "Your Discord account is not linked yet. Use Link Minecraft Account or Sign Out.";
            return;
        }

        unlinkState = UnlinkState.REQUESTING;
        unlinkMessage = "Sending confirmation code to your Discord DMs...";

        api.executor().submit(() -> {
            try {
                UnlinkRequestResult req = api.requestUnlink(token);
                this.unlinkExpiresAtMillis = parseIsoMillis(req.expiresAt(), System.currentTimeMillis() + 300_000L);

                Minecraft.getInstance().execute(() -> {
                    this.unlinkState = UnlinkState.PENDING_CONFIRMATION;
                    this.unlinkMessage = req.message();
                });

                startUnlinkPolling(req.transactionId(), req.txSecret());
            } catch (ApiException e) {
                Minecraft.getInstance().execute(() -> {
                    if (e.isUnauthorized()) {
                        clearLocalSession();
                        this.unlinkState = UnlinkState.SUCCESS;
                        this.unlinkMessage = "Account session is no longer active.";
                    } else if ("NOT_LINKED".equals(e.errorCode())) {
                        this.unlinkState = UnlinkState.NETWORK_ERROR;
                        this.unlinkMessage = "No linked Minecraft account found.";
                    } else {
                        this.unlinkState = UnlinkState.NETWORK_ERROR;
                        this.unlinkMessage = e.getMessage();
                    }
                });
            }
        });
    }

    private synchronized void startUnlinkPolling(String txId, String txSecret) {
        if (activeUnlinkPoller != null) {
            activeUnlinkPoller.cancel(false);
        }
        activeUnlinkPoller = scheduler.scheduleAtFixedRate(
                () -> pollUnlinkStatus(txId, txSecret),
                2,
                2,
                TimeUnit.SECONDS
        );
    }

    private void pollUnlinkStatus(String txId, String txSecret) {
        try {
            UnlinkStatusResult st = api.getUnlinkStatus(txId, txSecret);
            String s = st.status() == null ? "pending" : st.status().toLowerCase();
            switch (s) {
                case "completed" -> {
                    stopUnlinkPolling();
                    Minecraft.getInstance().execute(() -> {
                        clearLocalSession();
                        this.unlinkState = UnlinkState.SUCCESS;
                        this.unlinkMessage = "Minecraft account unlinked successfully.";
                    });
                }
                case "expired" -> {
                    stopUnlinkPolling();
                    Minecraft.getInstance().execute(() -> {
                        this.unlinkState = UnlinkState.EXPIRED;
                        this.unlinkMessage = "The 5-minute confirmation code has expired.";
                    });
                }
                case "dm_failed" -> {
                    stopUnlinkPolling();
                    Minecraft.getInstance().execute(() -> {
                        this.unlinkState = UnlinkState.DM_FAILED;
                        this.unlinkMessage = st.lastError() != null
                                ? st.lastError()
                                : "Could not send confirmation DM. Enable Direct Messages from server members.";
                    });
                }
                case "cancelled" -> {
                    stopUnlinkPolling();
                    boolean invalidTooMany = st.lastError() != null && st.lastError().toLowerCase().contains("attempt");
                    Minecraft.getInstance().execute(() -> {
                        this.unlinkState = invalidTooMany ? UnlinkState.INVALID_CODE : UnlinkState.NETWORK_ERROR;
                        this.unlinkMessage = st.lastError() != null ? st.lastError() : "Unlink request was cancelled.";
                    });
                }
                default -> {
                    if (st.lastError() != null && st.lastError().toLowerCase().contains("invalid")) {
                        Minecraft.getInstance().execute(() ->
                                this.unlinkMessage = "Invalid code entered in Discord DM (check DM for remaining attempts)."
                        );
                    }
                }
            }
        } catch (ApiException e) {
            if (e.statusCode() == 0) {
                Minecraft.getInstance().execute(() -> {
                    this.unlinkState = UnlinkState.NETWORK_ERROR;
                    this.unlinkMessage = "Lost connection to backend while waiting for unlink confirmation.";
                });
                stopUnlinkPolling();
            }
        }
    }

    public synchronized void stopUnlinkPolling() {
        if (activeUnlinkPoller != null) {
            activeUnlinkPoller.cancel(false);
            activeUnlinkPoller = null;
        }
    }

    public void resetUnlinkState() {
        stopUnlinkPolling();
        unlinkState = UnlinkState.IDLE;
        unlinkMessage = null;
        unlinkExpiresAtMillis = 0L;
    }

    public void resetLinkState() {
        this.linkState = LinkState.IDLE;
        this.linkMessage = null;
    }

    public void beginLinkCurrentAccount() {
        String token = this.jwtToken;
        if (token == null || token.isBlank()) {
            this.linkState = LinkState.ERROR;
            this.linkMessage = "Please sign in with Discord first.";
            return;
        }
        User mcUser = Minecraft.getInstance().getUser();
        if (mcUser == null || mcUser.getName() == null || mcUser.getName().isBlank() || mcUser.getProfileId() == null) {
            this.linkState = LinkState.ERROR;
            this.linkMessage = "Could not detect your active Minecraft profile.";
            return;
        }

        boolean onlineSession = mcUser.getAccessToken() != null
                && !mcUser.getAccessToken().isBlank()
                && !"0".equals(mcUser.getAccessToken());
        boolean offlineMode = !onlineSession;
        String uuid = mcUser.getProfileId().toString();
        String username = mcUser.getName();

        this.linkState = LinkState.LINKING;
        this.linkMessage = "Linking " + username + " to your Discord account...";

        api.executor().submit(() -> {
            try {
                AccountSnapshot snap = api.linkAccount(token, uuid, username, offlineMode);
                byte[] avatarPng = api.fetchAvatarPng(token);
                Minecraft.getInstance().execute(() -> {
                    this.account = snap;
                    this.authState = AuthState.LOGGED_IN;
                    sessionStore.save(token, snap);
                    if (avatarPng != null) {
                        avatarManager.updateFromPngBytes(avatarPng);
                    }
                    this.linkState = LinkState.SUCCESS;
                    this.linkMessage = "Linked " + snap.displayMinecraftName(username) + " to @" + snap.discordUsername() + "!";
                    setStatus("Linked " + snap.displayMinecraftName(username) + "!", false, 5_000L);
                });
            } catch (ApiException e) {
                Minecraft.getInstance().execute(() -> {
                    if (e.isUnauthorized()) {
                        clearLocalSession();
                    }
                    this.linkState = LinkState.ERROR;
                    this.linkMessage = e.getMessage();
                });
            }
        });
    }

    public void signOut() {
        String token = this.jwtToken;
        cleanupLoginFlow();
        stopUnlinkPolling();
        clearLocalSession();
        setStatus("Signed out of Discord.", false, 4_000L);
        if (token != null && !token.isBlank()) {
            api.executor().submit(() -> api.logoutSession(token));
        }
    }

    public void clearLocalSession() {
        this.jwtToken = null;
        this.account = null;
        this.authState = AuthState.LOGGED_OUT;
        sessionStore.clear();
        avatarManager.clear();
    }

    public void shutdown() {
        cleanupLoginFlow();
        stopUnlinkPolling();
        scheduler.shutdownNow();
    }

    private void setStatus(String message, boolean isError, long durationMs) {
        this.statusMessage = message;
        this.statusIsError = isError;
        this.statusExpiresAtMillis = System.currentTimeMillis() + durationMs;
    }

    private static long parseIsoMillis(String iso, long fallback) {
        if (iso == null || iso.isBlank()) return fallback;
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception e) {
            return fallback;
        }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isBlank()) return map;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static void sendHtmlResponse(HttpExchange exchange, int status, String title, String bodyText, boolean success)
            throws IOException {
        String accent = success ? "#34D399" : "#F87171";
        String html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width,initial-scale=1" />
                  <title>%s | RealityRP Auth</title>
                  <style>
                    body { margin:0; font-family: system-ui, -apple-system, sans-serif; background:#0B0E14; color:#E2E8F0;
                           display:flex; align-items:center; justify-content:center; min-height:100vh; }
                    .card { max-width:440px; padding:28px; border-radius:8px; background:#121722;
                            border:1px solid rgba(255,255,255,0.1); box-shadow:0 16px 40px rgba(0,0,0,0.45); }
                    .badge { display:inline-block; padding:4px 10px; border-radius:4px; font-size:12px; font-weight:600;
                             color:%s; border:1px solid %s44; background:%s18; margin-bottom:14px; }
                    h1 { margin:0 0 10px; font-size:20px; color:#FFFFFF; }
                    p { margin:0; font-size:14px; line-height:1.5; color:#94A3B8; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <div class="badge">RealityRP Authentication</div>
                    <h1>%s</h1>
                    <p>%s</p>
                  </div>
                </body>
                </html>
                """.formatted(escapeHtml(title), accent, accent, accent, escapeHtml(title), escapeHtml(bodyText));
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escapeHtml(String input) {
        if (input == null) return "";
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
