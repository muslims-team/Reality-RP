package gg.realityrp.plugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import gg.realityrp.plugin.auth.AuthorizationManager;
import gg.realityrp.plugin.character.CharacterManager;
import gg.realityrp.plugin.chat.RpChatManager;
import gg.realityrp.plugin.commands.EconomyCommands;
import gg.realityrp.plugin.commands.LinkCommand;
import gg.realityrp.plugin.commands.RealityRPAdminCommand;
import gg.realityrp.plugin.commands.RpItemCommands;
import gg.realityrp.plugin.config.PluginConfig;
import gg.realityrp.plugin.economy.EconomyManager;
import gg.realityrp.plugin.health.CustomRegenManager;
import gg.realityrp.plugin.health.ThirstManager;
import gg.realityrp.plugin.http.BackendClient;
import gg.realityrp.plugin.items.CustomItemManager;
import gg.realityrp.plugin.listeners.CharacterGateListener;
import gg.realityrp.plugin.listeners.ChatBridgeListener;
import gg.realityrp.plugin.listeners.JoinAuthListener;
import gg.realityrp.plugin.listeners.PlayerActivityListener;
import gg.realityrp.plugin.network.HudSyncMessenger;
import gg.realityrp.plugin.phone.PhoneManager;
import gg.realityrp.plugin.state.PlayerSessionTracker;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

public final class RealityRPPlugin extends JavaPlugin {

    private PluginConfig pluginConfig;
    private PlayerSessionTracker tracker;
    private BackendClient backend;
    private AuthorizationManager authManager;
    private EconomyManager economy;
    private CharacterManager characterManager;
    private CustomItemManager itemManager;
    private RpChatManager rpChatManager;
    private PhoneManager phoneManager;
    private HudSyncMessenger hudSync;
    private CustomRegenManager regenManager;
    private ThirstManager thirstManager;
    private long startedAtMillis;
    private BukkitTask heartbeatTask;
    private BukkitTask fallbackPollTask;
    private BukkitTask roleRefreshTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.pluginConfig = PluginConfig.from(getConfig());
        this.tracker = new PlayerSessionTracker();
        this.startedAtMillis = System.currentTimeMillis();
        this.backend = new BackendClient(pluginConfig, getLogger(), this::handleBackendEvent);
        this.authManager = new AuthorizationManager(this);
        this.economy = new EconomyManager(this);
        this.characterManager = new CharacterManager(this);
        this.itemManager = new CustomItemManager(this);
        this.rpChatManager = new RpChatManager(this);
        this.phoneManager = new PhoneManager(this);
        this.hudSync = new HudSyncMessenger(this);
        this.regenManager = new CustomRegenManager(this);
        this.thirstManager = new ThirstManager(this);

        if (!pluginConfig.isConfigured()) {
            getLogger().warning("================================================================");
            getLogger().warning("RealityRP is not configured! Set backend.url and backend.api-key");
            getLogger().warning("in plugins/RealityRP/config.yml and run /realityrp reload.");
            getLogger().warning("================================================================");
        }

        hudSync.register();

        getServer().getPluginManager().registerEvents(new JoinAuthListener(this), this);
        getServer().getPluginManager().registerEvents(new CharacterGateListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerActivityListener(this), this);
        getServer().getPluginManager().registerEvents(new ChatBridgeListener(this), this);
        getServer().getPluginManager().registerEvents(itemManager, this);
        getServer().getPluginManager().registerEvents(regenManager, this);
        getServer().getPluginManager().registerEvents(thirstManager, this);

        var linkCmd = getCommand("link");
        if (linkCmd != null) linkCmd.setExecutor(new LinkCommand(this));

        var adminCmd = getCommand("realityrp");
        if (adminCmd != null) {
            RealityRPAdminCommand adminExec = new RealityRPAdminCommand(this);
            adminCmd.setExecutor(adminExec);
            adminCmd.setTabCompleter(adminExec);
        }

        EconomyCommands econExec = new EconomyCommands(this);
        for (String cmdName : List.of("balance", "wallet", "bank", "deposit", "withdraw", "pay")) {
            var cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(econExec);
                cmd.setTabCompleter(econExec);
            }
        }

        RpItemCommands itemExec = new RpItemCommands(this);
        for (String cmdName : List.of("phone", "identity")) {
            var cmd = getCommand(cmdName);
            if (cmd != null) {
                cmd.setExecutor(itemExec);
                cmd.setTabCompleter(itemExec);
            }
        }

        // Handle /reload edge-case: track and load character/economy for already online players
        for (Player p : Bukkit.getOnlinePlayers()) {
            tracker.startSession(p.getUniqueId(), p.getName(), p.getWorld().getName());
            characterManager.onPlayerJoin(p);
        }

        backend.connectWebSocket();
        notifyLifecycleStarted();
        startSchedulers();
        regenManager.start();
        thirstManager.start();
        phoneManager.start();

        getLogger().info("RealityRP enabled for Paper " + Bukkit.getMinecraftVersion());
    }

    @Override
    public void onDisable() {
        if (heartbeatTask != null) heartbeatTask.cancel();
        if (fallbackPollTask != null) fallbackPollTask.cancel();
        if (roleRefreshTask != null) roleRefreshTask.cancel();
        if (regenManager != null) regenManager.stop();
        if (thirstManager != null) thirstManager.stop();
        if (phoneManager != null) phoneManager.stop();
        if (hudSync != null) hudSync.unregister();

        if (pluginConfig != null && pluginConfig.isConfigured()) {
            List<JsonObject> batches = tracker.drainPeriodicBatches();
            if (!batches.isEmpty()) {
                JsonObject statsPayload = new JsonObject();
                JsonArray arr = new JsonArray();
                batches.forEach(arr::add);
                statsPayload.add("players", arr);
                backend.postBlockingShort("/api/plugin/players/stats", statsPayload, Duration.ofSeconds(2));
            }

            JsonObject stopPayload = new JsonObject();
            stopPayload.addProperty("event", "stopped");
            stopPayload.addProperty("version", Bukkit.getMinecraftVersion());
            backend.postBlockingShort("/api/plugin/lifecycle", stopPayload, Duration.ofSeconds(2));
        }

        if (backend != null) {
            backend.shutdown();
        }
    }

    public void reloadRealityConfig() {
        reloadConfig();
        this.pluginConfig = PluginConfig.from(getConfig());
        this.backend.updateConfig(this.pluginConfig);
        this.authManager.clearCache();
        if (heartbeatTask != null) heartbeatTask.cancel();
        if (fallbackPollTask != null) fallbackPollTask.cancel();
        if (roleRefreshTask != null) roleRefreshTask.cancel();
        startSchedulers();
        regenManager.start();
        thirstManager.start();
        phoneManager.start();
        notifyLifecycleStarted();
    }

    public PluginConfig pluginConfig() {
        return pluginConfig;
    }

    public PlayerSessionTracker tracker() {
        return tracker;
    }

    public BackendClient backend() {
        return backend;
    }

    public AuthorizationManager authManager() {
        return authManager;
    }

    public EconomyManager economy() {
        return economy;
    }

    public CharacterManager characterManager() {
        return characterManager;
    }

    public CustomItemManager itemManager() {
        return itemManager;
    }

    public RpChatManager rpChatManager() {
        return rpChatManager;
    }

    public PhoneManager phoneManager() {
        return phoneManager;
    }

    public HudSyncMessenger hudSync() {
        return hudSync;
    }

    public ThirstManager thirstManager() {
        return thirstManager;
    }

    private void startSchedulers() {
        long heartbeatTicks = pluginConfig.heartbeatIntervalSeconds() * 20L;
        this.heartbeatTask = Bukkit.getScheduler().runTaskTimer(this, this::runHeartbeatTick, 40L, heartbeatTicks);

        long pollTicks = pluginConfig.fallbackPollSeconds() * 20L;
        this.fallbackPollTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            if (!backend.isWebSocketConnected()) {
                backend.connectWebSocket();
                backend.pollFallbackIfDisconnected();
            } else {
                backend.sendWsPingIfConnected();
            }
        }, 100L, pollTicks);

        int refreshSec = pluginConfig.roleRefreshIntervalSeconds();
        if (refreshSec > 0) {
            long refreshTicks = refreshSec * 20L;
            this.roleRefreshTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
                    this,
                    () -> authManager.refreshOnlinePlayersAsync(),
                    refreshTicks,
                    refreshTicks
            );
        }
    }

    private void notifyLifecycleStarted() {
        if (!pluginConfig.isConfigured()) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("event", "started");
        payload.addProperty("version", Bukkit.getMinecraftVersion());
        payload.addProperty("maxPlayers", Bukkit.getMaxPlayers());
        backend.postAsync("/api/plugin/lifecycle", payload, false);
    }

    private void runHeartbeatTick() {
        if (!pluginConfig.isConfigured()) return;

        JsonObject heartbeat = new JsonObject();
        heartbeat.addProperty("online", true);
        heartbeat.addProperty("playersOnline", Bukkit.getOnlinePlayers().size());
        heartbeat.addProperty("maxPlayers", Bukkit.getMaxPlayers());
        heartbeat.addProperty("version", Bukkit.getMinecraftVersion());
        heartbeat.addProperty("software", Bukkit.getName());
        heartbeat.addProperty("motd", PlainTextComponentSerializer.plainText().serialize(Bukkit.motd()));

        double[] tps = Bukkit.getTPS();
        if (tps.length > 0) {
            heartbeat.addProperty("tps", Math.min(20.0, Math.round(tps[0] * 100.0) / 100.0));
        }
        heartbeat.addProperty("uptimeSeconds", Math.max(0L, (System.currentTimeMillis() - startedAtMillis) / 1000L));

        JsonArray onlineArray = new JsonArray();
        for (Player p : Bukkit.getOnlinePlayers()) {
            JsonObject po = new JsonObject();
            po.addProperty("uuid", p.getUniqueId().toString());
            po.addProperty("username", p.getName());
            po.addProperty("world", p.getWorld().getName());
            onlineArray.add(po);
        }
        heartbeat.add("onlinePlayers", onlineArray);

        List<JsonObject> statBatches = tracker.drainPeriodicBatches();

        backend.postAsync("/api/plugin/heartbeat", heartbeat, false);
        backend.drainRetryQueue();

        if (!statBatches.isEmpty()) {
            JsonObject statsPayload = new JsonObject();
            JsonArray arr = new JsonArray();
            statBatches.forEach(arr::add);
            statsPayload.add("players", arr);
            backend.postAsync("/api/plugin/players/stats", statsPayload, true);
        }
    }

    private void handleBackendEvent(String type, JsonObject payload) {
        if ("discord:chat".equals(type) && pluginConfig.chatBridge()) {
            String display = payload.has("displayName") ? payload.get("displayName").getAsString() : "DiscordUser";
            String message = payload.has("message") ? payload.get("message").getAsString() : "";
            if (message.isBlank()) return;

            Bukkit.getScheduler().runTask(this, () -> rpChatManager.broadcastDiscordBridgeMessage(display, message));
            return;
        }

        if ("link:completed".equals(type)) {
            String uuidStr = payload.has("playerUuid") ? payload.get("playerUuid").getAsString() : null;
            String discordName = payload.has("discordUsername") && !payload.get("discordUsername").isJsonNull()
                    ? payload.get("discordUsername").getAsString()
                    : "Discord";
            if (uuidStr != null) {
                try {
                    UUID uuid = UUID.fromString(uuidStr);
                    tracker.cacheLink(uuid, true, discordName);
                    Bukkit.getScheduler().runTask(this, () -> {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null && p.isOnline()) {
                            p.sendMessage(Component.text(
                                    "Your Minecraft account is now linked to Discord @" + discordName + "!",
                                    NamedTextColor.GREEN
                            ));
                        }
                    });
                } catch (IllegalArgumentException ignored) {
                }
            }
            return;
        }

        if ("link:revoked".equals(type)) {
            String uuidStr = payload.has("playerUuid") ? payload.get("playerUuid").getAsString() : null;
            if (uuidStr != null) {
                try {
                    authManager.handleLinkRevoked(UUID.fromString(uuidStr));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return;
        }

        if ("auth:member_updated".equals(type)) {
            String uuidStr = payload.has("playerUuid") ? payload.get("playerUuid").getAsString() : null;
            if (uuidStr != null) {
                try {
                    authManager.handleMemberUpdated(UUID.fromString(uuidStr));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }
}
