package gg.realityrp.plugin.chat;

import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.state.PlayerSessionTracker.LinkedCacheEntry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.UUID;

public final class RpChatManager {

    private final RealityRPPlugin plugin;

    public RpChatManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public void handleChatSend(Player sender, JsonObject payload) {
        if (sender == null || !sender.isOnline()) return;
        if (!plugin.characterManager().isInWorld(sender.getUniqueId())) {
            sendSystemToPlayer(sender, "Complete character selection before chatting.");
            return;
        }

        String rawMsg = payload.has("message") && !payload.get("message").isJsonNull()
                ? payload.get("message").getAsString().trim()
                : "";
        if (rawMsg.isEmpty()) return;
        if (rawMsg.length() > 450) {
            rawMsg = rawMsg.substring(0, 450);
        }

        String channel = payload.has("channel") && !payload.get("channel").isJsonNull()
                ? payload.get("channel").getAsString().trim().toLowerCase(Locale.ROOT)
                : "global";
        String target = payload.has("target") && !payload.get("target").isJsonNull()
                ? payload.get("target").getAsString().trim()
                : "";

        switch (channel) {
            case "local" -> dispatchLocalChat(sender, rawMsg);
            case "pm" -> dispatchPrivateMessage(sender, target, rawMsg);
            case "group" -> dispatchGroupChat(sender, target, rawMsg);
            default -> dispatchGlobalChat(sender, rawMsg);
        }
    }

    public void dispatchGlobalChat(Player sender, String message) {
        String charName = resolveSenderName(sender);
        JsonObject msgObj = buildChatPayload("global", sender.getUniqueId().toString(), sender.getName(), charName, message, null);

        for (Player recipient : Bukkit.getOnlinePlayers()) {
            if (!plugin.characterManager().isInWorld(recipient.getUniqueId())) continue;
            if (plugin.hudSync().hasModClient(recipient.getUniqueId())) {
                plugin.hudSync().sendChatMessage(recipient, msgObj);
            } else {
                recipient.sendMessage(Component.text("[Global] " + charName + ": ", NamedTextColor.AQUA)
                        .append(Component.text(message, NamedTextColor.WHITE)));
            }
        }

        relayToDiscord(sender, charName, message);
    }

    public void dispatchLocalChat(Player sender, String message) {
        String charName = resolveSenderName(sender);
        double radiusSq = Math.pow(plugin.pluginConfig().localChatRadius(), 2.0);
        JsonObject msgObj = buildChatPayload("local", sender.getUniqueId().toString(), sender.getName(), charName, message, null);

        for (Player recipient : Bukkit.getOnlinePlayers()) {
            if (!plugin.characterManager().isInWorld(recipient.getUniqueId())) continue;
            if (!recipient.getWorld().equals(sender.getWorld())) continue;
            if (recipient.getLocation().distanceSquared(sender.getLocation()) > radiusSq) continue;

            if (plugin.hudSync().hasModClient(recipient.getUniqueId())) {
                plugin.hudSync().sendChatMessage(recipient, msgObj);
            } else {
                recipient.sendMessage(Component.text("[Local] " + charName + ": ", NamedTextColor.BLUE)
                        .append(Component.text(message, NamedTextColor.GRAY)));
            }
        }
    }

    public void dispatchPrivateMessage(Player sender, String targetIdentifier, String message) {
        if (targetIdentifier == null || targetIdentifier.isBlank()) {
            sendSystemToPlayer(sender, "Specify a recipient player name for Private Message.");
            return;
        }
        Player target = resolveOnlinePlayer(targetIdentifier);
        if (target == null || !target.isOnline() || !plugin.characterManager().isInWorld(target.getUniqueId())) {
            sendSystemToPlayer(sender, "Player \"" + targetIdentifier + "\" is not currently online.");
            return;
        }
        if (target.getUniqueId().equals(sender.getUniqueId())) {
            sendSystemToPlayer(sender, "You cannot private message yourself.");
            return;
        }

        String senderDisplay = resolveSenderName(sender);
        String targetDisplay = resolveSenderName(target);
        JsonObject outgoing = buildChatPayload("pm", sender.getUniqueId().toString(), sender.getName(),
                "To " + targetDisplay, message, targetDisplay);
        JsonObject incoming = buildChatPayload("pm", sender.getUniqueId().toString(), sender.getName(),
                "From " + senderDisplay, message, senderDisplay);

        if (plugin.hudSync().hasModClient(sender.getUniqueId())) {
            plugin.hudSync().sendChatMessage(sender, outgoing);
        } else {
            sender.sendMessage(Component.text("[PM -> " + targetDisplay + "] " + message, NamedTextColor.LIGHT_PURPLE));
        }
        if (plugin.hudSync().hasModClient(target.getUniqueId())) {
            plugin.hudSync().sendChatMessage(target, incoming);
        } else {
            target.sendMessage(Component.text("[PM <- " + senderDisplay + "] " + message, NamedTextColor.LIGHT_PURPLE));
        }
    }

    private void dispatchGroupChat(Player sender, String conversationId, String message) {
        if (conversationId == null || conversationId.isBlank()) {
            sendSystemToPlayer(sender, "Select a group conversation ID or use the Smartphone Messages app.");
            return;
        }
        JsonObject action = new JsonObject();
        action.addProperty("action", "message_send");
        action.addProperty("conversationId", conversationId);
        action.addProperty("body", message);
        action.addProperty("echoToChat", true);
        plugin.phoneManager().handlePhoneAction(sender, action);
    }

    public void broadcastDiscordBridgeMessage(String displayName, String message) {
        JsonObject msgObj = buildChatPayload("discord", "", displayName, displayName, message, null);
        Component fallback = MiniMessage.miniMessage().deserialize(
                plugin.pluginConfig().discordChatFormat(),
                Placeholder.unparsed("display", displayName),
                Placeholder.unparsed("message", message)
        );
        for (Player recipient : Bukkit.getOnlinePlayers()) {
            if (plugin.hudSync().hasModClient(recipient.getUniqueId())) {
                plugin.hudSync().sendChatMessage(recipient, msgObj);
            } else {
                recipient.sendMessage(fallback);
            }
        }
    }

    public void sendSystemToPlayer(Player player, String message) {
        if (player == null || !player.isOnline()) return;
        if (plugin.hudSync().hasModClient(player.getUniqueId())) {
            JsonObject msgObj = buildChatPayload("system", "", "System", "RealityRP", message, null);
            plugin.hudSync().sendChatMessage(player, msgObj);
        } else {
            player.sendMessage(Component.text(message, NamedTextColor.YELLOW));
        }
    }

    private void relayToDiscord(Player sender, String charName, String message) {
        if (!plugin.pluginConfig().chatBridge()) return;
        if (!sender.hasPermission("realityrp.chat.discord")) return;

        if (plugin.pluginConfig().requireLinkedChat()) {
            LinkedCacheEntry link = plugin.tracker().getCachedLink(sender.getUniqueId());
            if (link == null || !link.linked()) return;
        }

        JsonObject body = new JsonObject();
        body.addProperty("uuid", sender.getUniqueId().toString());
        body.addProperty("username", charName);
        body.addProperty("message", message);
        body.addProperty("world", sender.getWorld().getName());
        plugin.backend().postAsync("/api/plugin/chat", body, false);
    }

    private String resolveSenderName(Player player) {
        var session = plugin.characterManager().getSession(player.getUniqueId());
        if (session != null && session.activeCharacter() != null && session.activeCharacter().has("fullName")) {
            String full = session.activeCharacter().get("fullName").getAsString();
            if (!full.isBlank()) return full;
        }
        return player.getName();
    }

    private Player resolveOnlinePlayer(String query) {
        Player exact = Bukkit.getPlayerExact(query);
        if (exact != null) return exact;
        String lower = query.toLowerCase(Locale.ROOT);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(lower)) {
                return p;
            }
            var session = plugin.characterManager().getSession(p.getUniqueId());
            if (session != null && session.activeCharacter() != null && session.activeCharacter().has("fullName")) {
                String full = session.activeCharacter().get("fullName").getAsString().toLowerCase(Locale.ROOT);
                if (full.equals(lower) || full.startsWith(lower)) {
                    return p;
                }
            }
        }
        return null;
    }

    public static JsonObject buildChatPayload(
            String channel,
            String senderUuid,
            String senderUsername,
            String senderDisplay,
            String message,
            String target
    ) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", UUID.randomUUID().toString());
        obj.addProperty("timestampMs", System.currentTimeMillis());
        obj.addProperty("channel", channel);
        obj.addProperty("senderUuid", senderUuid);
        obj.addProperty("senderUsername", senderUsername);
        obj.addProperty("senderDisplay", senderDisplay);
        obj.addProperty("message", message);
        if (target != null) obj.addProperty("target", target);
        return obj;
    }
}
