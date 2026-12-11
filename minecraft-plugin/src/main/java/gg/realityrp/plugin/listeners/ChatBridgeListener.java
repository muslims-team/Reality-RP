package gg.realityrp.plugin.listeners;

import gg.realityrp.plugin.RealityRPPlugin;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class ChatBridgeListener implements Listener {

    private final RealityRPPlugin plugin;

    public ChatBridgeListener(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!plugin.characterManager().isInWorld(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        String plain = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();
        if (plain.isEmpty()) {
            event.setCancelled(true);
            return;
        }
        if (plain.length() > 450) {
            plain = plain.substring(0, 450);
        }

        // Route all chat through RpChatManager so modded clients never get duplicate vanilla+custom messages
        event.setCancelled(true);
        final String msg = plain;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                plugin.rpChatManager().dispatchGlobalChat(player, msg);
            }
        });
    }
}
