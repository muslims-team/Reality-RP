package gg.realityrp.mod.auth;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.ModConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class BackendApiClient {

    public static final class ApiException extends Exception {
        private final int statusCode;
        private final String errorCode;

        public ApiException(int statusCode, String errorCode, String message) {
            super(message);
            this.statusCode = statusCode;
            this.errorCode = errorCode;
        }

        public int statusCode() {
            return statusCode;
        }

        public String errorCode() {
            return errorCode;
        }

        public boolean isUnauthorized() {
            return statusCode == 401;
        }
    }

    public record ClientStartResult(
            String transactionId,
            String challengeId,
            String pollSecret,
            String authorizeUrl,
            String expiresAt
    ) {}

    public record UnlinkRequestResult(
            String transactionId,
            String txSecret,
            String status,
            String expiresAt,
            String message
    ) {}

    public record UnlinkStatusResult(
            String transactionId,
            String status,
            boolean dmDelivered,
            int attempts,
            String lastError,
            String expiresAt
    ) {}

    private final Gson gson = new Gson();
    private final ModConfig config;
    private final ExecutorService executor;
    private final HttpClient http;

    public BackendApiClient(ModConfig config) {
        this.config = config;
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .executor(this.executor)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public ExecutorService executor() {
        return executor;
    }

    public ClientStartResult startClientAuth(int callbackPort, String username) throws ApiException {
        JsonObject body = new JsonObject();
        body.addProperty("callbackPort", callbackPort);
        if (username != null && !username.isBlank()) {
            body.addProperty("username", username);
        }
        JsonObject res = postJson("/api/auth/client/start", body, null);
        return new ClientStartResult(
                getStr(res, "transactionId"),
                getStr(res, "challengeId"),
                getStr(res, "pollSecret"),
                getStr(res, "authorizeUrl"),
                getStr(res, "expiresAt")
        );
    }

    public boolean submitMojangProof(String transactionId, String pollSecret, String username) {
        try {
            JsonObject body = new JsonObject();
            body.addProperty("transactionId", transactionId);
            body.addProperty("pollSecret", pollSecret);
            body.addProperty("username", username);
            JsonObject res = postJson("/api/auth/client/mc-proof", body, null);
            return res.has("verified") && res.get("verified").getAsBoolean();
        } catch (Exception ignored) {
            return false;
        }
    }

    public String exchangeClientAuthCode(String transactionId, String code, String pollSecret) throws ApiException {
        JsonObject body = new JsonObject();
        body.addProperty("transactionId", transactionId);
        body.addProperty("code", code);
        body.addProperty("pollSecret", pollSecret);
        JsonObject res = postJson("/api/auth/client/exchange", body, null);
        String token = getStr(res, "token");
        if (token == null || token.isBlank()) {
            throw new ApiException(500, "MISSING_TOKEN", "Backend did not return a session token.");
        }
        return token;
    }

    public JsonObject getClientAuthStatus(String transactionId, String pollSecret) throws ApiException {
        JsonObject body = new JsonObject();
        body.addProperty("transactionId", transactionId);
        body.addProperty("pollSecret", pollSecret);
        return postJson("/api/auth/client/status", body, null);
    }

    public AccountSnapshot fetchAccount(String jwt) throws ApiException {
        JsonObject res = getJson("/api/client/account", jwt);
        return parseAccountSnapshot(res);
    }

    public AccountSnapshot refreshAccount(String jwt) throws ApiException {
        JsonObject res = postJson("/api/client/account/refresh", new JsonObject(), jwt);
        return parseAccountSnapshot(res);
    }

    public AccountSnapshot linkAccount(String jwt, String uuid, String username, boolean offlineMode) throws ApiException {
        JsonObject body = new JsonObject();
        body.addProperty("uuid", uuid);
        body.addProperty("username", username);
        body.addProperty("offlineMode", offlineMode);
        JsonObject res = postJson("/api/client/link", body, jwt);
        return parseAccountSnapshot(res);
    }

    public void logoutSession(String jwt) {
        if (jwt == null || jwt.isBlank()) return;
        try {
            postJson("/api/auth/logout", new JsonObject(), jwt);
        } catch (Exception ignored) {
        }
    }

    public byte[] fetchAvatarPng(String jwt) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(config.backendUrl() + "/api/client/avatar"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + jwt)
                    .GET()
                    .build();
            HttpResponse<byte[]> response = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() >= 200 && response.statusCode() < 300 && response.body().length > 0) {
                return response.body();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public UnlinkRequestResult requestUnlink(String jwt) throws ApiException {
        JsonObject res = postJson("/api/client/unlink/request", new JsonObject(), jwt);
        return new UnlinkRequestResult(
                getStr(res, "transactionId"),
                getStr(res, "txSecret"),
                getStr(res, "status"),
                getStr(res, "expiresAt"),
                getStr(res, "message")
        );
    }

    public UnlinkStatusResult getUnlinkStatus(String transactionId, String txSecret) throws ApiException {
        JsonObject body = new JsonObject();
        body.addProperty("transactionId", transactionId);
        body.addProperty("txSecret", txSecret);
        JsonObject res = postJson("/api/client/unlink/status", body, null);
        return new UnlinkStatusResult(
                getStr(res, "transactionId"),
                getStr(res, "status"),
                res.has("dmDelivered") && res.get("dmDelivered").getAsBoolean(),
                res.has("attempts") ? res.get("attempts").getAsInt() : 0,
                getStr(res, "lastError"),
                getStr(res, "expiresAt")
        );
    }

    private JsonObject getJson(String path, String jwt) throws ApiException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(config.backendUrl() + path))
                .timeout(Duration.ofSeconds(12))
                .GET();
        if (jwt != null && !jwt.isBlank()) {
            builder.header("Authorization", "Bearer " + jwt);
        }
        return executeJson(builder.build());
    }

    private JsonObject postJson(String path, JsonObject body, String jwt) throws ApiException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(config.backendUrl() + path))
                .timeout(Duration.ofSeconds(12))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body)));
        if (jwt != null && !jwt.isBlank()) {
            builder.header("Authorization", "Bearer " + jwt);
        }
        return executeJson(builder.build());
    }

    private JsonObject executeJson(HttpRequest request) throws ApiException {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            JsonObject obj = parseObject(response.body());
            if (status >= 200 && status < 300) {
                return obj;
            }
            String errCode = "API_ERROR";
            String errMsg = "Request failed (" + status + ")";
            if (obj.has("error") && obj.get("error").isJsonObject()) {
                JsonObject errObj = obj.getAsJsonObject("error");
                if (errObj.has("code") && !errObj.get("code").isJsonNull()) {
                    errCode = errObj.get("code").getAsString();
                }
                if (errObj.has("message") && !errObj.get("message").isJsonNull()) {
                    errMsg = errObj.get("message").getAsString();
                }
            }
            throw new ApiException(status, errCode, errMsg);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            RealityRPClientMod.LOGGER.warn("Backend request {} failed: {} - {}", request.uri(), e.getClass().getSimpleName(), e.getMessage());
            throw new ApiException(0, "NETWORK_ERROR", "Unable to reach authentication service.");
        }
    }

    private AccountSnapshot parseAccountSnapshot(JsonObject res) {
        JsonObject user = res.has("user") && res.get("user").isJsonObject() ? res.getAsJsonObject("user") : new JsonObject();
        JsonObject mc = res.has("minecraft") && res.get("minecraft").isJsonObject() ? res.getAsJsonObject("minecraft") : null;
        JsonObject refresh = res.has("refresh") && res.get("refresh").isJsonObject() ? res.getAsJsonObject("refresh") : null;

        Boolean inGuild = null;
        if (res.has("inGuild") && !res.get("inGuild").isJsonNull()) {
            inGuild = res.get("inGuild").getAsBoolean();
        }

        return new AccountSnapshot(
                getStr(user, "discordId"),
                getStr(user, "discordUsername"),
                getStr(user, "discordGlobalName"),
                getStr(user, "avatarUrl"),
                mc != null ? getStr(mc, "uuid") : null,
                mc != null ? getStr(mc, "username") : null,
                getStr(res, "linkingStatus"),
                getStr(res, "linkedVia"),
                getStr(res, "verifiedAt"),
                getStr(res, "verificationStatus"),
                getStr(res, "lastVerifiedAt"),
                inGuild,
                refresh != null && refresh.has("liveRefreshed") && refresh.get("liveRefreshed").getAsBoolean(),
                refresh != null && refresh.has("botOnline") && refresh.get("botOnline").getAsBoolean()
        );
    }

    private static JsonObject parseObject(String raw) {
        if (raw == null || raw.isBlank()) return new JsonObject();
        try {
            JsonElement el = JsonParser.parseString(raw);
            return el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static String getStr(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return null;
        return obj.get(key).getAsString();
    }
}
