package gg.realityrp.plugin.health;

import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ThirstManager implements Listener {

    private final RealityRPPlugin plugin;
    private final NamespacedKey thirstKey;
    private final Map<UUID, Double> thirstMap = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDehydrationDamageMs = new ConcurrentHashMap<>();
    private final Map<UUID, Double> lastSyncedThirst = new ConcurrentHashMap<>();
    private BukkitTask thirstTask;

    public ThirstManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
        this.thirstKey = new NamespacedKey(plugin, "thirst_percent");
    }

    public void start() {
        stop();
        for (Player p : Bukkit.getOnlinePlayers()) {
            loadPlayer(p);
        }
        // Tick every 20 ticks (1s) for smooth, responsive hydration drain & sync
        this.thirstTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickThirst, 20L, 20L);
    }

    public void stop() {
        if (thirstTask != null) {
            thirstTask.cancel();
            thirstTask = null;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            savePlayer(p);
        }
        thirstMap.clear();
        lastDehydrationDamageMs.clear();
        lastSyncedThirst.clear();
    }

    public double getThirstPercent(Player player) {
        if (player == null) return 100.0;
        return thirstMap.computeIfAbsent(player.getUniqueId(), uuid -> loadFromPdc(player));
    }

    public void setThirstPercent(Player player, double value) {
        double clamped = Math.max(0.0, Math.min(100.0, value));
        thirstMap.put(player.getUniqueId(), clamped);
        saveToPdc(player, clamped);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        loadPlayer(p);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                plugin.hudSync().sendFullSync(p);
            }
        }, 10L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        savePlayer(p);
        UUID uuid = p.getUniqueId();
        thirstMap.remove(uuid);
        lastDehydrationDamageMs.remove(uuid);
        lastSyncedThirst.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        setThirstPercent(p, 100.0);
        lastDehydrationDamageMs.remove(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                plugin.hudSync().sendFullSync(p);
            }
        }, 1L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.thirstEnabled()) return;

        Player p = event.getPlayer();
        ItemStack item = event.getItem();
        double gain = hydrationGainFor(item.getType());
        if (gain <= 0.0) return;

        double next = Math.min(100.0, getThirstPercent(p) + gain);
        setThirstPercent(p, next);
        lastSyncedThirst.put(p.getUniqueId(), next);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) {
                plugin.hudSync().sendFullSync(p);
            }
        }, 1L);
    }

    private void tickThirst() {
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.thirstEnabled()) return;

        long now = System.currentTimeMillis();
        double baseDrainPerSec = cfg.thirstDrainPerMinute() / 60.0;

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isDead() || !player.isValid()) continue;
            if (!plugin.characterManager().isInWorld(player.getUniqueId())) continue;
            GameMode gm = player.getGameMode();
            if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) continue;

            double current = getThirstPercent(player);
            double multiplier = 1.0;
            if (player.isSprinting()) {
                multiplier += 0.85;
            }
            if (player.getWorld().isUltraWarm()) {
                multiplier += 0.65;
            }

            double next = Math.max(0.0, current - (baseDrainPerSec * multiplier));
            if (next != current) {
                setThirstPercent(player, next);
            }

            Double prevSynced = lastSyncedThirst.get(player.getUniqueId());
            if (prevSynced == null || Math.abs(prevSynced - next) >= 0.5 || (next <= 0.0 && prevSynced > 0.0)) {
                lastSyncedThirst.put(player.getUniqueId(), next);
                plugin.hudSync().sendFullSync(player);
            }

            if (cfg.thirstDehydrationDamage() && next <= 0.0) {
                long lastDmg = lastDehydrationDamageMs.getOrDefault(player.getUniqueId(), 0L);
                if (now - lastDmg >= 6_000L && player.getHealth() > 1.0) {
                    lastDehydrationDamageMs.put(player.getUniqueId(), now);
                    player.damage(Math.min(1.0, Math.max(0.0, player.getHealth() - 1.0)));
                }
            }
        }
    }

    private static double hydrationGainFor(Material type) {
        return switch (type) {
            case POTION -> 40.0;
            case MILK_BUCKET -> 35.0;
            case MUSHROOM_STEW, RABBIT_STEW, BEETROOT_SOUP, SUSPICIOUS_STEW -> 25.0;
            case HONEY_BOTTLE -> 20.0;
            case MELON_SLICE, SWEET_BERRIES, GLOW_BERRIES -> 15.0;
            case APPLE, GOLDEN_APPLE, ENCHANTED_GOLDEN_APPLE -> 10.0;
            default -> 0.0;
        };
    }

    private void loadPlayer(Player player) {
        thirstMap.put(player.getUniqueId(), loadFromPdc(player));
    }

    private void savePlayer(Player player) {
        Double val = thirstMap.get(player.getUniqueId());
        if (val != null) {
            saveToPdc(player, val);
        }
    }

    private double loadFromPdc(Player player) {
        Double stored = player.getPersistentDataContainer().get(thirstKey, PersistentDataType.DOUBLE);
        return stored == null ? 100.0 : Math.max(0.0, Math.min(100.0, stored));
    }

    private void saveToPdc(Player player, double val) {
        player.getPersistentDataContainer().set(thirstKey, PersistentDataType.DOUBLE, val);
    }
}
