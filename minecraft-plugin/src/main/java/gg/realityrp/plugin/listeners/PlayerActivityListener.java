package gg.realityrp.plugin.listeners;

import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.state.PlayerSessionTracker.SessionCounters;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerActivityListener implements Listener {

    private final RealityRPPlugin plugin;

    public PlayerActivityListener(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        String uuid = player.getUniqueId().toString();
        String username = player.getName();
        String world = player.getWorld().getName();
        int onlineCount = Bukkit.getOnlinePlayers().size();
        int maxPlayers = Bukkit.getMaxPlayers();

        plugin.tracker().startSession(player.getUniqueId(), username, world);

        JsonObject body = new JsonObject();
        body.addProperty("uuid", uuid);
        body.addProperty("username", username);
        body.addProperty("world", world);
        body.addProperty("playersOnline", onlineCount);
        body.addProperty("maxPlayers", maxPlayers);

        plugin.backend().postAsync("/api/plugin/players/join", body, true);

        // Enforce character gate & load character state (which loads character-scoped economy once entered)
        plugin.characterManager().onPlayerJoin(player);

        // Enforce require-mod if configured (allows a short grace period for client_hello)
        if (plugin.pluginConfig().requireMod()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && !plugin.hudSync().hasModClient(player.getUniqueId())) {
                    player.kick(Component.text("This server requires the RealityRP client mod.", NamedTextColor.RED));
                }
            }, 60L);
        }

        // Pre-warm link cache asynchronously
        plugin.backend().getAsync("/api/plugin/players/" + uuid + "/link-status").thenAccept(res -> {
            if (res.isOk()) {
                boolean linked = res.body().has("linked") && res.body().get("linked").getAsBoolean();
                String discordUser = res.body().has("discordUsername") && !res.body().get("discordUsername").isJsonNull()
                        ? res.body().get("discordUsername").getAsString()
                        : null;
                plugin.tracker().cacheLink(player.getUniqueId(), linked, discordUser);
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        plugin.phoneManager().onPlayerQuit(player);
        plugin.characterManager().onPlayerQuit(player);
        plugin.hudSync().handleDisconnect(player.getUniqueId());
        plugin.economy().removeCached(player.getUniqueId());

        SessionCounters session = plugin.tracker().endSession(player.getUniqueId());
        long now = System.currentTimeMillis();
        long sessionSeconds = session != null ? Math.max(0L, (now - session.joinedAtMillis) / 1000L) : 0L;
        JsonObject delta = session != null ? session.drainDeltas(false, now) : new JsonObject();

        int remainingOnline = Math.max(0, Bukkit.getOnlinePlayers().size() - 1);

        JsonObject body = new JsonObject();
        body.addProperty("uuid", player.getUniqueId().toString());
        body.addProperty("username", player.getName());
        body.addProperty("sessionDurationSeconds", sessionSeconds);
        body.add("statsDelta", delta);
        body.addProperty("world", player.getWorld().getName());
        body.addProperty("playersOnline", remainingOnline);

        plugin.backend().postAsync("/api/plugin/players/leave", body, true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        plugin.tracker().updateWorld(player.getUniqueId(), player.getWorld().getName());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!plugin.pluginConfig().trackStatistics()) return;
        SessionCounters c = plugin.tracker().get(event.getPlayer().getUniqueId());
        if (c != null) c.blocksBroken.incrementAndGet();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!plugin.pluginConfig().trackStatistics()) return;
        SessionCounters c = plugin.tracker().get(event.getPlayer().getUniqueId());
        if (c != null) c.blocksPlaced.incrementAndGet();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!plugin.pluginConfig().trackStatistics()) return;
        Player victim = event.getEntity();
        SessionCounters vc = plugin.tracker().get(victim.getUniqueId());
        if (vc != null) vc.deaths.incrementAndGet();

        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            SessionCounters kc = plugin.tracker().get(killer.getUniqueId());
            if (kc != null) kc.kills.incrementAndGet();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        if (!plugin.pluginConfig().trackStatistics()) return;
        if (event.getEntity() instanceof Player) return;
        Player killer = event.getEntity().getKiller();
        if (killer != null) {
            SessionCounters kc = plugin.tracker().get(killer.getUniqueId());
            if (kc != null) kc.mobKills.incrementAndGet();
        }
    }
}
