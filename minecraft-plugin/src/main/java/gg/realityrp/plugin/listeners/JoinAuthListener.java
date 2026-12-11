package gg.realityrp.plugin.listeners;

import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.auth.AuthorizationManager.AuthDecision;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

public final class JoinAuthListener implements Listener {

    private final RealityRPPlugin plugin;

    public JoinAuthListener(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        if (!plugin.pluginConfig().accessControlEnabled()) {
            return;
        }

        AuthDecision decision = plugin.authManager().verifyForJoin(event.getUniqueId(), event.getName());
        if (!decision.allowed()) {
            event.disallow(
                    AsyncPlayerPreLoginEvent.Result.KICK_WHITELIST,
                    Component.text(decision.denyMessage(), NamedTextColor.RED)
            );
        }
    }
}
