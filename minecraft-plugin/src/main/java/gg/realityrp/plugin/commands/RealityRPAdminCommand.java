package gg.realityrp.plugin.commands;

import gg.realityrp.plugin.RealityRPPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public final class RealityRPAdminCommand implements CommandExecutor, TabCompleter {

    private final RealityRPPlugin plugin;

    public RealityRPAdminCommand(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            long lastMs = plugin.backend().lastSuccessMillis();
            String lastAgo = lastMs == 0 ? "never" : ((System.currentTimeMillis() - lastMs) / 1000L) + "s ago";
            sender.sendMessage(Component.text("RealityRP Status:", NamedTextColor.GOLD));
            sender.sendMessage(Component.text(" - Backend URL: " + plugin.pluginConfig().backendUrl(), NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - Configured: " + plugin.pluginConfig().isConfigured(), NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - WebSocket: " + (plugin.backend().isWebSocketConnected() ? "Connected" : "Disconnected (Polling fallback)"), NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - Retry Queue: " + plugin.backend().retryQueueSize() + " pending", NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - Last Backend Sync: " + lastAgo, NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - Access Control: " + (plugin.pluginConfig().accessControlEnabled() ? "Enabled (" + plugin.pluginConfig().roleMatchMode().toUpperCase() + ")" : "Disabled"), NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - Custom Regen: " + (plugin.pluginConfig().customRegenEnabled()
                    ? plugin.pluginConfig().regenPercentPerInterval() + "% every " + plugin.pluginConfig().regenIntervalSeconds() + "s"
                    : "Disabled"), NamedTextColor.GRAY));
            sender.sendMessage(Component.text(" - Auth Cache Entries: " + plugin.authManager().cacheSize(), NamedTextColor.GRAY));
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadRealityConfig();
            sender.sendMessage(Component.text("RealityRP configuration reloaded.", NamedTextColor.GREEN));
            return true;
        }

        if (args[0].equalsIgnoreCase("clearcache")) {
            plugin.authManager().clearCache();
            sender.sendMessage(Component.text("Cleared Discord authorization cache.", NamedTextColor.GREEN));
            return true;
        }

        sender.sendMessage(Component.text("Usage: /" + label + " <status|reload|clearcache>", NamedTextColor.RED));
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("status", "reload", "clearcache");
        }
        return List.of();
    }
}
