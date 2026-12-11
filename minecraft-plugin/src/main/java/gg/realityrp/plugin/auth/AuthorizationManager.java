package gg.realityrp.plugin.auth;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.config.PluginConfig;
import gg.realityrp.plugin.http.BackendClient.ApiResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public final class AuthorizationManager {

    public record AuthDecision(
            boolean allowed,
            String reason,
            String denyMessage,
            String discordUsername,
            long expiresAtMillis
    ) {
        public boolean isExpired() {
            return System.currentTimeMillis() > expiresAtMillis;
        }
    }

    private final RealityRPPlugin plugin;
    private final Map<UUID, AuthDecision> cache = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<AuthDecision>> inFlight = new ConcurrentHashMap<>();

    public AuthorizationManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public AuthDecision getCachedValidDecision(UUID uuid) {
        AuthDecision cached = cache.get(uuid);
        if (cached == null) return null;
        if (cached.isExpired()) {
            cache.remove(uuid, cached);
            return null;
        }
        return cached;
    }

    public void invalidate(UUID uuid) {
        cache.remove(uuid);
    }

    public void clearCache() {
        cache.clear();
    }

    public int cacheSize() {
        return cache.size();
    }

    public AuthDecision verifyForJoin(UUID uuid, String username) {
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.accessControlEnabled()) {
            return new AuthDecision(true, "DISABLED", "", null, System.currentTimeMillis() + 60_000L);
        }

        AuthDecision cached = getCachedValidDecision(uuid);
        if (cached != null && cached.allowed()) {
            return cached;
        }

        CompletableFuture<AuthDecision> created = new CompletableFuture<>();
        CompletableFuture<AuthDecision> active = inFlight.putIfAbsent(uuid, created);
        if (active != null) {
            try {
                return active.get(Math.max(4, cfg.timeoutSeconds() + 2), TimeUnit.SECONDS);
            } catch (Exception e) {
                return onBackendFailure(cfg, "Concurrent verification timed out");
            }
        }

        try {
            AuthDecision result = executeSingleVerify(cfg, uuid, username);
            created.complete(result);
            return result;
        } catch (Exception ex) {
            AuthDecision fallback = onBackendFailure(cfg, ex.getMessage());
            created.complete(fallback);
            return fallback;
        } finally {
            inFlight.remove(uuid, created);
        }
    }

    private AuthDecision executeSingleVerify(PluginConfig cfg, UUID uuid, String username) {
        if (!cfg.isConfigured()) {
            plugin.getLogger().warning("Access control denied join for " + username + ": RealityRP API key is not configured.");
            return onBackendFailure(cfg, "Plugin not configured");
        }

        JsonObject body = buildPolicyPayload(cfg);
        body.addProperty("uuid", uuid.toString());
        body.addProperty("username", username);

        Duration timeout = Duration.ofSeconds(Math.max(3, Math.min(cfg.timeoutSeconds(), 10)));
        ApiResult res = plugin.backend().postBlocking("/api/plugin/auth/verify-join", body, timeout);

        if (!res.isOk()) {
            return onBackendFailure(cfg, res.errorMessage());
        }

        return parseDecisionFromJson(cfg, uuid, res.body(), true);
    }

    public void handleLinkRevoked(UUID uuid) {
        invalidate(uuid);
        plugin.tracker().invalidateLink(uuid);
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.accessControlEnabled()) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.kick(Component.text(cfg.msgNotLinked(), NamedTextColor.RED));
            }
        });
    }

    public void handleMemberUpdated(UUID uuid) {
        invalidate(uuid);
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.accessControlEnabled()) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online == null || !online.isOnline()) return;
            String name = online.getName();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                AuthDecision decision = verifyForJoin(uuid, name);
                if (!decision.allowed() && isExplicitAccessDenial(decision.reason())) {
                    String kickMsg = "MISSING_ROLE".equals(decision.reason())
                            ? cfg.msgRoleRevokedKick()
                            : decision.denyMessage();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        Player target = Bukkit.getPlayer(uuid);
                        if (target != null && target.isOnline()) {
                            target.kick(Component.text(kickMsg, NamedTextColor.RED));
                        }
                    });
                }
            });
        });
    }

    public void refreshOnlinePlayersAsync() {
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.accessControlEnabled() || !cfg.isConfigured()) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            List<UUID> uuids = Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList();
            if (uuids.isEmpty()) return;

            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                JsonObject body = buildPolicyPayload(cfg);
                JsonArray playersArr = new JsonArray();
                for (UUID uuid : uuids) {
                    JsonObject item = new JsonObject();
                    item.addProperty("uuid", uuid.toString());
                    playersArr.add(item);
                }
                body.add("players", playersArr);

                ApiResult res = plugin.backend().postBlocking(
                        "/api/plugin/auth/verify-batch",
                        body,
                        Duration.ofSeconds(Math.max(4, cfg.timeoutSeconds()))
                );
                if (!res.isOk() || !res.body().has("results") || !res.body().get("results").isJsonObject()) {
                    return;
                }

                JsonObject results = res.body().getAsJsonObject("results");
                for (UUID uuid : uuids) {
                    String key = uuid.toString();
                    if (!results.has(key) || !results.get(key).isJsonObject()) continue;
                    JsonObject entry = results.getAsJsonObject(key);
                    AuthDecision decision = parseDecisionFromJson(cfg, uuid, entry, true);

                    if (!decision.allowed() && isExplicitAccessDenial(decision.reason())) {
                        invalidate(uuid);
                        String kickMsg = "MISSING_ROLE".equals(decision.reason())
                                ? cfg.msgRoleRevokedKick()
                                : decision.denyMessage();
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            Player target = Bukkit.getPlayer(uuid);
                            if (target != null && target.isOnline()) {
                                target.kick(Component.text(kickMsg, NamedTextColor.RED));
                            }
                        });
                    }
                }
            });
        });
    }

    private AuthDecision parseDecisionFromJson(PluginConfig cfg, UUID uuid, JsonObject obj, boolean cachePositive) {
        boolean authorized = obj.has("authorized") && obj.get("authorized").getAsBoolean();
        String reason = obj.has("reason") && !obj.get("reason").isJsonNull()
                ? obj.get("reason").getAsString()
                : "SERVICE_UNAVAILABLE";
        String discordUser = obj.has("discordUsername") && !obj.get("discordUsername").isJsonNull()
                ? obj.get("discordUsername").getAsString()
                : null;

        if (authorized) {
            long ttlMs = cfg.cacheDurationSeconds() * 1000L;
            AuthDecision decision = new AuthDecision(
                    true,
                    "AUTHORIZED",
                    "",
                    discordUser,
                    System.currentTimeMillis() + ttlMs
            );
            if (cachePositive && ttlMs > 0) {
                cache.put(uuid, decision);
            }
            if (discordUser != null) {
                plugin.tracker().cacheLink(uuid, true, discordUser);
            }
            return decision;
        }

        if ("SERVICE_UNAVAILABLE".equals(reason) || "GUILD_NOT_CONFIGURED".equals(reason)) {
            return onBackendFailure(cfg, reason);
        }

        String denyMsg = switch (reason) {
            case "NOT_LINKED" -> cfg.msgNotLinked();
            case "MISSING_ROLE" -> cfg.msgMissingRole();
            case "NOT_IN_GUILD" -> cfg.msgNotMember();
            case "ACCOUNT_BLOCKED" -> cfg.msgBlocked();
            default -> cfg.msgBackendUnavailable();
        };
        return new AuthDecision(false, reason, denyMsg, discordUser, 0L);
    }

    private AuthDecision onBackendFailure(PluginConfig cfg, String detail) {
        if (!cfg.failClosedOnBackendError()) {
            plugin.getLogger().warning("Backend auth check unavailable (" + detail + "), allowing due to fail-closed=false");
            return new AuthDecision(true, "FAIL_OPEN", "", null, 0L);
        }
        return new AuthDecision(false, "SERVICE_UNAVAILABLE", cfg.msgBackendUnavailable(), null, 0L);
    }

    private static boolean isExplicitAccessDenial(String reason) {
        return "NOT_LINKED".equals(reason)
                || "MISSING_ROLE".equals(reason)
                || "NOT_IN_GUILD".equals(reason)
                || "ACCOUNT_BLOCKED".equals(reason);
    }

    private static JsonObject buildPolicyPayload(PluginConfig cfg) {
        JsonObject body = new JsonObject();
        if (!cfg.discordGuildId().isBlank()) {
            body.addProperty("guildId", cfg.discordGuildId());
        }
        if (!cfg.requiredRoleIds().isEmpty()) {
            JsonArray arr = new JsonArray();
            cfg.requiredRoleIds().forEach(arr::add);
            body.add("requiredRoleIds", arr);
        }
        body.addProperty("roleMatchMode", cfg.roleMatchMode());
        return body;
    }
}
