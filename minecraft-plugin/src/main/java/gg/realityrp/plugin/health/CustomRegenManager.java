package gg.realityrp.plugin.health;

import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent.RegainReason;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CustomRegenManager implements Listener {

    private final RealityRPPlugin plugin;
    private final Map<UUID, Long> lastRegenMillis = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastSyncMillis = new ConcurrentHashMap<>();
    private BukkitTask regenTask;

    public CustomRegenManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        // Check every 10 ticks (0.5s) while enforcing per-player intervalMillis so regen is exact and non-duplicated
        this.regenTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRegen, 10L, 10L);
    }

    public void stop() {
        if (regenTask != null) {
            regenTask.cancel();
            regenTask = null;
        }
        lastRegenMillis.clear();
        lastSyncMillis.clear();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanillaRegainHealth(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        PluginConfig cfg = plugin.pluginConfig();

        if (cfg.customRegenEnabled()
                && (event.getRegainReason() == RegainReason.SATIATED || event.getRegainReason() == RegainReason.REGEN)) {
            event.setCancelled(true);
            return;
        }

        // Non-vanilla heals (potions, golden apples, etc.) still trigger an immediate HUD refresh
        scheduleHudSync(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        scheduleHudSync(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        scheduleHudSync(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        lastRegenMillis.remove(event.getPlayer().getUniqueId());
        scheduleHudSync(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastRegenMillis.remove(uuid);
        lastSyncMillis.remove(uuid);
    }

    private void tickRegen() {
        PluginConfig cfg = plugin.pluginConfig();
        if (!cfg.customRegenEnabled()) return;

        long now = System.currentTimeMillis();
        long intervalMs = Math.round(cfg.regenIntervalSeconds() * 1000.0);
        double fraction = cfg.regenPercentPerInterval() / 100.0;
        int minFood = cfg.regenMinFoodLevel();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isDead() || !player.isValid()) continue;
            if (!plugin.characterManager().isInWorld(player.getUniqueId())) continue;

            AttributeInstance maxAttr = player.getAttribute(Attribute.MAX_HEALTH);
            double maxHealth = maxAttr != null && maxAttr.getValue() > 0.0 ? maxAttr.getValue() : 20.0;
            double currentHealth = player.getHealth();

            // Stop regenerating at full health, insufficient hunger, or severe dehydration
            boolean enoughThirst = !cfg.thirstEnabled()
                    || plugin.thirstManager().getThirstPercent(player) >= cfg.thirstMinRegenPercent();
            if (currentHealth >= maxHealth || player.getFoodLevel() < minFood || !enoughThirst) {
                lastRegenMillis.put(player.getUniqueId(), now);
                continue;
            }

            long last = lastRegenMillis.computeIfAbsent(player.getUniqueId(), k -> now);
            if (now - last < intervalMs) {
                continue;
            }

            double healAmount = maxHealth * fraction;
            double nextHealth = Math.min(maxHealth, currentHealth + healAmount);
            if (nextHealth > currentHealth) {
                player.setHealth(nextHealth);
                lastRegenMillis.put(player.getUniqueId(), now);
                plugin.hudSync().sendFullSync(player);
            }
        }
    }

    private void scheduleHudSync(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long prev = lastSyncMillis.get(uuid);
        if (prev != null && now - prev < 50L) {
            return;
        }
        lastSyncMillis.put(uuid, now);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                plugin.hudSync().sendFullSync(online);
            }
        }, 1L);
    }
}
