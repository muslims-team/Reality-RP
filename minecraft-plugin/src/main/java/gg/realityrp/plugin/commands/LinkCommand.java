package gg.realityrp.plugin.commands;

import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class LinkCommand implements CommandExecutor {

    private final RealityRPPlugin plugin;

    public LinkCommand(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("Only players can run /link.", NamedTextColor.RED));
            return true;
        }

        if (!plugin.pluginConfig().isConfigured()) {
            player.sendMessage(Component.text("RealityRP backend API key is not configured yet.", NamedTextColor.RED));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(Component.text("Generating verification code...", NamedTextColor.GRAY));
            JsonObject body = new JsonObject();
            body.addProperty("uuid", player.getUniqueId().toString());
            body.addProperty("username", player.getName());

            plugin.backend().postAsync("/api/plugin/link/initiate", body, false).thenAccept(res -> {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!res.isOk()) {
                        player.sendMessage(Component.text(
                                "Could not generate link code: " + res.errorMessage(),
                                NamedTextColor.RED
                        ));
                        return;
                    }
                    String code = res.body().get("code").getAsString();
                    player.sendMessage(Component.text("Your link code is: ", NamedTextColor.GREEN)
                            .append(Component.text(code, NamedTextColor.GOLD)));
                    player.sendMessage(Component.text(
                            "Run /link code:" + code + " in Discord, or enter it on your Website Dashboard within 10 minutes.",
                            NamedTextColor.GRAY
                    ));
                });
            });
            return true;
        }

        String code = args[0].trim().toUpperCase();
        player.sendMessage(Component.text("Verifying code " + code + "...", NamedTextColor.GRAY));

        JsonObject body = new JsonObject();
        body.addProperty("code", code);
        body.addProperty("uuid", player.getUniqueId().toString());
        body.addProperty("username", player.getName());

        plugin.backend().postAsync("/api/plugin/link/verify", body, false).thenAccept(res -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!res.isOk()) {
                    player.sendMessage(Component.text(
                            "Verification failed: " + res.errorMessage(),
                            NamedTextColor.RED
                    ));
                    return;
                }
                String discordName = res.body().has("discordUsername")
                        ? res.body().get("discordUsername").getAsString()
                        : "Discord";
                plugin.tracker().cacheLink(player.getUniqueId(), true, discordName);
                player.sendMessage(Component.text(
                        "Success! Linked Minecraft account to Discord @" + discordName + ".",
                        NamedTextColor.GREEN
                ));
            });
        });

        return true;
    }
}
