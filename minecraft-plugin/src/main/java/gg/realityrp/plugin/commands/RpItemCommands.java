package gg.realityrp.plugin.commands;

import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.items.CustomItemManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public final class RpItemCommands implements CommandExecutor, TabCompleter {

    private final RealityRPPlugin plugin;

    public RpItemCommands(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can use /" + label + ".", NamedTextColor.RED));
            return true;
        }
        if (!plugin.characterManager().isInWorld(player.getUniqueId())) {
            player.sendMessage(Component.text("You must enter the RP world with your character first.", NamedTextColor.RED));
            return true;
        }
        if (!plugin.hudSync().hasModClient(player.getUniqueId())) {
            player.sendMessage(Component.text("This interface requires the RealityRP client mod.", NamedTextColor.YELLOW));
            return true;
        }

        String cmd = command.getName().toLowerCase();
        if ("phone".equals(cmd)) {
            if (!plugin.itemManager().playerOwnsItemInInventory(player, CustomItemManager.ID_SMARTPHONE)) {
                var session = plugin.characterManager().getSession(player.getUniqueId());
                if (session != null && session.activeCharacter() != null) {
                    plugin.itemManager().ensureCharacterItems(player, session.activeCharacter());
                }
            }
            plugin.itemManager().openSmartphoneFor(player);
            return true;
        }

        if ("identity".equals(cmd)) {
            if (!plugin.itemManager().playerOwnsItemInInventory(player, CustomItemManager.ID_IDENTITY_CARD)) {
                var session = plugin.characterManager().getSession(player.getUniqueId());
                if (session != null && session.activeCharacter() != null) {
                    plugin.itemManager().ensureCharacterItems(player, session.activeCharacter());
                }
            }
            plugin.itemManager().openIdentityCardFor(player);
            return true;
        }

        return false;
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        return List.of();
    }
}
