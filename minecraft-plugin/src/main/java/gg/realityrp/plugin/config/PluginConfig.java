package gg.realityrp.plugin.config;

import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;
import java.util.Locale;

public final class PluginConfig {
    private final String backendUrl;
    private final String wsUrl;
    private final String apiKey;
    private final int timeoutSeconds;
    private final int heartbeatIntervalSeconds;
    private final int fallbackPollSeconds;
    private final int maxRetryQueueSize;
    private final boolean chatBridge;
    private final boolean requireLinkedChat;
    private final String discordChatFormat;
    private final boolean trackStatistics;
    private final double localChatRadius;

    // Economy settings
    private final String currencySymbol;
    private final long startingWalletCents;
    private final long startingBankCents;
    private final long minTransactionCents;
    private final long maxTransactionCents;

    // Custom health regeneration settings
    private final boolean customRegenEnabled;
    private final double regenPercentPerInterval;
    private final double regenIntervalSeconds;
    private final int regenMinFoodLevel;

    // Thirst settings
    private final boolean thirstEnabled;
    private final double thirstDrainPerMinute;
    private final double thirstMinRegenPercent;
    private final boolean thirstDehydrationDamage;

    // Client mod compatibility
    private final boolean requireMod;
    private final boolean warnIncompatibleVersion;

    // Character creation settings
    private final boolean characterCreationEnabled;

    // Access control settings
    private final boolean accessControlEnabled;
    private final String discordGuildId;
    private final List<String> requiredRoleIds;
    private final String roleMatchMode;
    private final int cacheDurationSeconds;
    private final int roleRefreshIntervalSeconds;
    private final boolean failClosedOnBackendError;
    private final boolean requireDiscordEvenIfWhitelisted;
    private final String msgNotLinked;
    private final String msgMissingRole;
    private final String msgNotMember;
    private final String msgBlocked;
    private final String msgBackendUnavailable;
    private final String msgRoleRevokedKick;

    private PluginConfig(
            String backendUrl,
            String apiKey,
            int timeoutSeconds,
            int heartbeatIntervalSeconds,
            int fallbackPollSeconds,
            int maxRetryQueueSize,
            boolean chatBridge,
            boolean requireLinkedChat,
            String discordChatFormat,
            boolean trackStatistics,
            double localChatRadius,
            String currencySymbol,
            long startingWalletCents,
            long startingBankCents,
            long minTransactionCents,
            long maxTransactionCents,
            boolean customRegenEnabled,
            double regenPercentPerInterval,
            double regenIntervalSeconds,
            int regenMinFoodLevel,
            boolean thirstEnabled,
            double thirstDrainPerMinute,
            double thirstMinRegenPercent,
            boolean thirstDehydrationDamage,
            boolean requireMod,
            boolean warnIncompatibleVersion,
            boolean characterCreationEnabled,
            boolean accessControlEnabled,
            String discordGuildId,
            List<String> requiredRoleIds,
            String roleMatchMode,
            int cacheDurationSeconds,
            int roleRefreshIntervalSeconds,
            boolean failClosedOnBackendError,
            boolean requireDiscordEvenIfWhitelisted,
            String msgNotLinked,
            String msgMissingRole,
            String msgNotMember,
            String msgBlocked,
            String msgBackendUnavailable,
            String msgRoleRevokedKick
    ) {
        String cleanUrl = backendUrl.endsWith("/") ? backendUrl.substring(0, backendUrl.length() - 1) : backendUrl;
        this.backendUrl = cleanUrl;
        this.wsUrl = cleanUrl.replaceFirst("^http", "ws") + "/ws/plugin";
        this.apiKey = apiKey;
        this.timeoutSeconds = Math.max(3, Math.min(30, timeoutSeconds));
        this.heartbeatIntervalSeconds = Math.max(10, Math.min(120, heartbeatIntervalSeconds));
        this.fallbackPollSeconds = Math.max(5, Math.min(60, fallbackPollSeconds));
        this.maxRetryQueueSize = Math.max(10, Math.min(500, maxRetryQueueSize));
        this.chatBridge = chatBridge;
        this.requireLinkedChat = requireLinkedChat;
        this.discordChatFormat = discordChatFormat;
        this.trackStatistics = trackStatistics;
        this.localChatRadius = Math.max(4.0, Math.min(256.0, localChatRadius));

        this.currencySymbol = (currencySymbol == null || currencySymbol.isBlank()) ? "$" : currencySymbol.trim();
        this.startingWalletCents = Math.max(0L, startingWalletCents);
        this.startingBankCents = Math.max(0L, startingBankCents);
        this.minTransactionCents = Math.max(1L, minTransactionCents);
        this.maxTransactionCents = Math.max(this.minTransactionCents, maxTransactionCents);

        this.customRegenEnabled = customRegenEnabled;
        this.regenPercentPerInterval = Math.max(0.5, Math.min(100.0, regenPercentPerInterval));
        this.regenIntervalSeconds = Math.max(0.5, Math.min(120.0, regenIntervalSeconds));
        this.regenMinFoodLevel = Math.max(0, Math.min(20, regenMinFoodLevel));

        this.thirstEnabled = thirstEnabled;
        this.thirstDrainPerMinute = Math.max(0.1, Math.min(60.0, thirstDrainPerMinute));
        this.thirstMinRegenPercent = Math.max(0.0, Math.min(100.0, thirstMinRegenPercent));
        this.thirstDehydrationDamage = thirstDehydrationDamage;

        this.requireMod = requireMod;
        this.warnIncompatibleVersion = warnIncompatibleVersion;
        this.characterCreationEnabled = characterCreationEnabled;

        this.accessControlEnabled = accessControlEnabled;
        this.discordGuildId = discordGuildId == null ? "" : discordGuildId.trim();
        this.requiredRoleIds = requiredRoleIds == null
                ? List.of()
                : requiredRoleIds.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.roleMatchMode = "ALL".equalsIgnoreCase(roleMatchMode) ? "all" : "any";
        this.cacheDurationSeconds = Math.max(0, Math.min(3600, cacheDurationSeconds));
        this.roleRefreshIntervalSeconds = Math.max(0, Math.min(3600, roleRefreshIntervalSeconds));
        this.failClosedOnBackendError = failClosedOnBackendError;
        this.requireDiscordEvenIfWhitelisted = requireDiscordEvenIfWhitelisted;
        this.msgNotLinked = msgNotLinked;
        this.msgMissingRole = msgMissingRole;
        this.msgNotMember = msgNotMember;
        this.msgBlocked = msgBlocked;
        this.msgBackendUnavailable = msgBackendUnavailable;
        this.msgRoleRevokedKick = msgRoleRevokedKick;
    }

    public static PluginConfig from(FileConfiguration cfg) {
        return new PluginConfig(
                cfg.getString("backend.url", "http://localhost:4000"),
                cfg.getString("backend.api-key", ""),
                cfg.getInt("backend.timeout-seconds", 10),
                cfg.getInt("sync.heartbeat-interval-seconds", 25),
                cfg.getInt("sync.fallback-poll-seconds", 15),
                cfg.getInt("sync.max-retry-queue-size", 100),
                cfg.getBoolean("features.chat-bridge", true),
                cfg.getBoolean("features.require-linked-chat", false),
                cfg.getString(
                        "features.discord-chat-format",
                        "<gray>[<aqua>Discord</aqua>]</gray> <white>{display}</white><gray>:</gray> <gray>{message}</gray>"
                ),
                cfg.getBoolean("features.track-statistics", true),
                cfg.getDouble("features.local-chat-radius", 32.0),
                cfg.getString("economy.currency-symbol", "$"),
                Math.round(cfg.getDouble("economy.starting-wallet", 0.0) * 100.0),
                Math.round(cfg.getDouble("economy.starting-bank", 0.0) * 100.0),
                Math.round(cfg.getDouble("economy.min-transaction", 1.0) * 100.0),
                Math.round(cfg.getDouble("economy.max-transaction", 1_000_000_000.0) * 100.0),
                cfg.getBoolean("health-regen.enabled", true),
                cfg.getDouble("health-regen.percent-per-interval", 4.0),
                cfg.getDouble("health-regen.interval-seconds", 4.0),
                cfg.getInt("health-regen.min-food-level", 18),
                cfg.getBoolean("thirst.enabled", true),
                cfg.getDouble("thirst.drain-per-minute", 2.5),
                cfg.getDouble("thirst.min-regen-percent", 15.0),
                cfg.getBoolean("thirst.dehydration-damage", true),
                cfg.getBoolean("client-mod.require-mod", false),
                cfg.getBoolean("client-mod.warn-incompatible-version", true),
                cfg.getBoolean("character-creation.enabled", true),
                cfg.getBoolean("access-control.enabled", true),
                cfg.getString("access-control.discord-guild-id", ""),
                cfg.getStringList("access-control.required-role-ids"),
                cfg.getString("access-control.role-match-mode", "ANY").toUpperCase(Locale.ROOT),
                cfg.getInt("access-control.cache-duration-seconds", 60),
                cfg.getInt("access-control.role-refresh-interval-seconds", 120),
                cfg.getBoolean("access-control.fail-closed-on-backend-error", true),
                cfg.getBoolean("access-control.require-discord-even-if-whitelisted", true),
                cfg.getString(
                        "access-control.messages.not-linked",
                        "You must link your Minecraft account with Discord before joining."
                ),
                cfg.getString(
                        "access-control.messages.missing-role",
                        "You do not have the required Discord role to access this server."
                ),
                cfg.getString(
                        "access-control.messages.not-member",
                        "You must join our official Discord server first."
                ),
                cfg.getString(
                        "access-control.messages.blocked",
                        "Your linked account is currently blocked from accessing this server."
                ),
                cfg.getString(
                        "access-control.messages.backend-unavailable",
                        "Authentication service is temporarily unavailable. Please try again later."
                ),
                cfg.getString(
                        "access-control.messages.role-revoked-kick",
                        "Your access was revoked because you no longer hold the required Discord role."
                )
        );
    }

    public String backendUrl() { return backendUrl; }
    public String wsUrl() { return wsUrl; }
    public String apiKey() { return apiKey; }
    public int timeoutSeconds() { return timeoutSeconds; }
    public int heartbeatIntervalSeconds() { return heartbeatIntervalSeconds; }
    public int fallbackPollSeconds() { return fallbackPollSeconds; }
    public int maxRetryQueueSize() { return maxRetryQueueSize; }
    public boolean chatBridge() { return chatBridge; }
    public boolean requireLinkedChat() { return requireLinkedChat; }
    public String discordChatFormat() { return discordChatFormat; }
    public boolean trackStatistics() { return trackStatistics; }
    public double localChatRadius() { return localChatRadius; }

    public String currencySymbol() { return currencySymbol; }
    public long startingWalletCents() { return startingWalletCents; }
    public long startingBankCents() { return startingBankCents; }
    public long minTransactionCents() { return minTransactionCents; }
    public long maxTransactionCents() { return maxTransactionCents; }

    public boolean customRegenEnabled() { return customRegenEnabled; }
    public double regenPercentPerInterval() { return regenPercentPerInterval; }
    public double regenIntervalSeconds() { return regenIntervalSeconds; }
    public int regenMinFoodLevel() { return regenMinFoodLevel; }

    public boolean thirstEnabled() { return thirstEnabled; }
    public double thirstDrainPerMinute() { return thirstDrainPerMinute; }
    public double thirstMinRegenPercent() { return thirstMinRegenPercent; }
    public boolean thirstDehydrationDamage() { return thirstDehydrationDamage; }

    public boolean requireMod() { return requireMod; }
    public boolean warnIncompatibleVersion() { return warnIncompatibleVersion; }
    public boolean characterCreationEnabled() { return characterCreationEnabled; }

    public boolean accessControlEnabled() { return accessControlEnabled; }
    public String discordGuildId() { return discordGuildId; }
    public List<String> requiredRoleIds() { return requiredRoleIds; }
    public String roleMatchMode() { return roleMatchMode; }
    public int cacheDurationSeconds() { return cacheDurationSeconds; }
    public int roleRefreshIntervalSeconds() { return roleRefreshIntervalSeconds; }
    public boolean failClosedOnBackendError() { return failClosedOnBackendError; }
    public boolean requireDiscordEvenIfWhitelisted() { return requireDiscordEvenIfWhitelisted; }
    public String msgNotLinked() { return msgNotLinked; }
    public String msgMissingRole() { return msgMissingRole; }
    public String msgNotMember() { return msgNotMember; }
    public String msgBlocked() { return msgBlocked; }
    public String msgBackendUnavailable() { return msgBackendUnavailable; }
    public String msgRoleRevokedKick() { return msgRoleRevokedKick; }

    public boolean isConfigured() {
        return !apiKey.isBlank() && !apiKey.equals("replace-with-secure-plugin-api-key");
    }
}
