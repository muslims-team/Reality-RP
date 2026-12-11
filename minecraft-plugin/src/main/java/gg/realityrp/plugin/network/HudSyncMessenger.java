package gg.realityrp.plugin.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.economy.EconomyManager.PlayerBalance;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class HudSyncMessenger implements PluginMessageListener {

    public static final int PROTOCOL_VERSION = 1;
    public static final String CHANNEL_HUD_SYNC = "realityrp:hud_sync";
    public static final String CHANNEL_CLIENT_HELLO = "realityrp:client_hello";
    public static final String CHANNEL_CHARACTER_STATE = "realityrp:character_state";
    public static final String CHANNEL_CHARACTER_RESULT = "realityrp:character_result";
    public static final String CHANNEL_CHARACTER_ENTERED = "realityrp:character_entered";
    public static final String CHANNEL_APPEARANCE_SYNC = "realityrp:appearance_sync";
    public static final String CHANNEL_CHARACTER_CREATE = "realityrp:character_create";
    public static final String CHANNEL_CHARACTER_SELECT = "realityrp:character_select";

    public static final String CHANNEL_OPEN_PHONE = "realityrp:open_phone";
    public static final String CHANNEL_OPEN_IDENTITY = "realityrp:open_identity";
    public static final String CHANNEL_PHONE_SYNC = "realityrp:phone_sync";
    public static final String CHANNEL_PHONE_MESSAGES = "realityrp:phone_messages";
    public static final String CHANNEL_PHONE_EVENT = "realityrp:phone_event";
    public static final String CHANNEL_CALL_EVENT = "realityrp:call_event";
    public static final String CHANNEL_CHAT_MESSAGE = "realityrp:chat_message";
    public static final String CHANNEL_SETTINGS_SYNC = "realityrp:settings_sync";
    public static final String CHANNEL_UPDATES_SYNC = "realityrp:updates_sync";

    public static final String CHANNEL_PHONE_ACTION = "realityrp:phone_action";
    public static final String CHANNEL_CHAT_SEND = "realityrp:chat_send";
    public static final String CHANNEL_SETTINGS_SAVE = "realityrp:settings_save";
    public static final String CHANNEL_VOICE_FRAME = "realityrp:voice_frame";

    private final RealityRPPlugin plugin;
    private final Map<UUID, Integer> modClients = new ConcurrentHashMap<>();

    public HudSyncMessenger(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        var messenger = Bukkit.getMessenger();
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_HUD_SYNC);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_CHARACTER_STATE);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_CHARACTER_RESULT);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_CHARACTER_ENTERED);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_APPEARANCE_SYNC);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_OPEN_PHONE);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_OPEN_IDENTITY);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_PHONE_SYNC);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_PHONE_MESSAGES);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_PHONE_EVENT);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_CALL_EVENT);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_CHAT_MESSAGE);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_SETTINGS_SYNC);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_UPDATES_SYNC);
        messenger.registerOutgoingPluginChannel(plugin, CHANNEL_VOICE_FRAME);

        messenger.registerIncomingPluginChannel(plugin, CHANNEL_CLIENT_HELLO, this);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL_CHARACTER_CREATE, this);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL_CHARACTER_SELECT, this);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL_PHONE_ACTION, this);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL_CHAT_SEND, this);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL_SETTINGS_SAVE, this);
        messenger.registerIncomingPluginChannel(plugin, CHANNEL_VOICE_FRAME, this);
    }

    public int protocolVersion() {
        return PROTOCOL_VERSION;
    }

    public void unregister() {
        var messenger = Bukkit.getMessenger();
        messenger.unregisterOutgoingPluginChannel(plugin);
        messenger.unregisterIncomingPluginChannel(plugin);
        modClients.clear();
    }

    public boolean hasModClient(UUID uuid) {
        return modClients.containsKey(uuid);
    }

    public void handleDisconnect(UUID uuid) {
        modClients.remove(uuid);
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (CHANNEL_VOICE_FRAME.equals(channel)) {
            plugin.phoneManager().handleVoiceFrame(player, message);
            return;
        }
        if (CHANNEL_CHARACTER_CREATE.equals(channel) || CHANNEL_CHARACTER_SELECT.equals(channel)) {
            JsonObject obj = parseJsonObject(message);
            if (obj == null) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (CHANNEL_CHARACTER_CREATE.equals(channel)) {
                    plugin.characterManager().handleCreateCharacterPacket(player, obj);
                } else {
                    plugin.characterManager().handleSelectCharacterPacket(player, obj);
                }
            });
            return;
        }
        if (CHANNEL_PHONE_ACTION.equals(channel) || CHANNEL_CHAT_SEND.equals(channel) || CHANNEL_SETTINGS_SAVE.equals(channel)) {
            JsonObject obj = parseJsonObject(message);
            if (obj == null) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (CHANNEL_PHONE_ACTION.equals(channel)) {
                    plugin.phoneManager().handlePhoneAction(player, obj);
                } else if (CHANNEL_CHAT_SEND.equals(channel)) {
                    plugin.rpChatManager().handleChatSend(player, obj);
                } else {
                    plugin.characterManager().savePlayerSettingsAsync(player, obj);
                }
            });
            return;
        }
        if (!CHANNEL_CLIENT_HELLO.equals(channel)) return;

        int clientProtocol = -1;
        String modVersion = "unknown";
        JsonObject obj = parseJsonObject(message);
        if (obj != null) {
            if (obj.has("protocol")) clientProtocol = obj.get("protocol").getAsInt();
            if (obj.has("modVersion") && !obj.get("modVersion").isJsonNull()) {
                modVersion = obj.get("modVersion").getAsString();
            }
        }

        if (clientProtocol != PROTOCOL_VERSION) {
            plugin.getLogger().warning("Player " + player.getName() + " connected with incompatible RealityRP mod protocol v"
                    + clientProtocol + " (mod " + modVersion + ", server expects v" + PROTOCOL_VERSION + ").");
            if (plugin.pluginConfig().warnIncompatibleVersion()) {
                player.sendMessage(Component.text(
                        "Your RealityRP mod (v" + modVersion + ") uses protocol v" + clientProtocol
                                + ", but this server expects protocol v" + PROTOCOL_VERSION + ". Please update your mod.",
                        NamedTextColor.YELLOW
                ));
            }
            return;
        }

        modClients.put(player.getUniqueId(), clientProtocol);
        sendFullSync(player);
        plugin.characterManager().onClientHello(player);
    }

    private JsonObject parseJsonObject(byte[] message) {
        try {
            String json = new String(message, StandardCharsets.UTF_8);
            JsonElement el = JsonParser.parseString(json);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    public void sendFullSync(Player player) {
        if (player == null || !player.isOnline()) return;

        // Only deliver if the player has registered or greeted with compatible protocol
        if (!modClients.containsKey(player.getUniqueId())
                && !player.getListeningPluginChannels().contains(CHANNEL_HUD_SYNC)) {
            return;
        }

        PlayerBalance bal = plugin.economy().getCachedBalance(player.getUniqueId());
        long walletCents = bal != null ? bal.walletCents() : 0L;
        long bankCents = bal != null ? bal.bankCents() : 0L;

        AttributeInstance maxAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = maxAttr != null && maxAttr.getValue() > 0 ? maxAttr.getValue() : 20.0;
        double health = Math.max(0.0, Math.min(maxHealth, player.getHealth()));
        double healthPercent = Math.round((health / maxHealth) * 1000.0) / 10.0;

        int foodLevel = Math.max(0, Math.min(20, player.getFoodLevel()));
        double hungerPercent = Math.round((foodLevel / 20.0) * 1000.0) / 10.0;
        double thirstPercent = Math.round(plugin.thirstManager().getThirstPercent(player) * 10.0) / 10.0;

        JsonObject payload = new JsonObject();
        payload.addProperty("protocol", PROTOCOL_VERSION);
        payload.addProperty("walletCents", walletCents);
        payload.addProperty("bankCents", bankCents);
        payload.addProperty("currencySymbol", plugin.pluginConfig().currencySymbol());
        payload.addProperty("health", health);
        payload.addProperty("maxHealth", maxHealth);
        payload.addProperty("healthPercent", healthPercent);
        payload.addProperty("foodLevel", foodLevel);
        payload.addProperty("hungerPercent", hungerPercent);
        payload.addProperty("thirstPercent", thirstPercent);
        payload.addProperty("synced", bal != null && bal.loaded());

        byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
        player.sendPluginMessage(plugin, CHANNEL_HUD_SYNC, bytes);
    }

    public void sendOpenPhone(Player player) {
        if (player == null || !player.isOnline()) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("protocol", PROTOCOL_VERSION);
        player.sendPluginMessage(plugin, CHANNEL_OPEN_PHONE, payload.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void sendOpenIdentity(Player player, JsonObject cardPayload) {
        if (player == null || !player.isOnline() || cardPayload == null) return;
        JsonObject payload = cardPayload.deepCopy();
        payload.addProperty("protocol", PROTOCOL_VERSION);
        player.sendPluginMessage(plugin, CHANNEL_OPEN_IDENTITY, payload.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void sendPhoneSync(Player player, JsonObject snapshot) {
        sendJson(player, CHANNEL_PHONE_SYNC, snapshot);
    }

    public void sendPhoneMessages(Player player, JsonObject messagesPayload) {
        sendJson(player, CHANNEL_PHONE_MESSAGES, messagesPayload);
    }

    public void sendPhoneEvent(Player player, JsonObject eventPayload) {
        sendJson(player, CHANNEL_PHONE_EVENT, eventPayload);
    }

    public void sendCallEvent(Player player, JsonObject callPayload) {
        sendJson(player, CHANNEL_CALL_EVENT, callPayload);
    }

    public void sendChatMessage(Player player, JsonObject chatPayload) {
        sendJson(player, CHANNEL_CHAT_MESSAGE, chatPayload);
    }

    public void sendSettingsSync(Player player, JsonObject settingsPayload) {
        sendJson(player, CHANNEL_SETTINGS_SYNC, settingsPayload);
    }

    public void sendUpdatesSync(Player player, JsonObject updatesPayload) {
        sendJson(player, CHANNEL_UPDATES_SYNC, updatesPayload);
    }

    public void sendVoiceFrame(Player player, byte[] audioBytes) {
        if (player == null || !player.isOnline() || audioBytes == null || audioBytes.length == 0) return;
        player.sendPluginMessage(plugin, CHANNEL_VOICE_FRAME, audioBytes);
    }

    private void sendJson(Player player, String channel, JsonObject payload) {
        if (player == null || !player.isOnline() || payload == null) return;
        player.sendPluginMessage(plugin, channel, payload.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void sendCharacterState(Player player, JsonObject selectionPayload) {
        if (player == null || !player.isOnline() || selectionPayload == null) return;
        JsonObject payload = selectionPayload.deepCopy();
        payload.addProperty("protocol", PROTOCOL_VERSION);
        player.sendPluginMessage(plugin, CHANNEL_CHARACTER_STATE, payload.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void sendCharacterResult(Player player, boolean ok, String action, String message, JsonObject character) {
        if (player == null || !player.isOnline()) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("protocol", PROTOCOL_VERSION);
        payload.addProperty("ok", ok);
        payload.addProperty("action", action);
        if (message != null) payload.addProperty("message", message);
        if (character != null) payload.add("character", character);
        player.sendPluginMessage(plugin, CHANNEL_CHARACTER_RESULT, payload.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void sendCharacterEntered(Player player, JsonObject character) {
        if (player == null || !player.isOnline() || character == null) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("protocol", PROTOCOL_VERSION);
        payload.add("character", character);
        player.sendPluginMessage(plugin, CHANNEL_CHARACTER_ENTERED, payload.toString().getBytes(StandardCharsets.UTF_8));
    }

    public void sendAppearanceSync(Player recipient, JsonObject syncPayload) {
        if (recipient == null || !recipient.isOnline() || syncPayload == null) return;
        recipient.sendPluginMessage(plugin, CHANNEL_APPEARANCE_SYNC, syncPayload.toString().getBytes(StandardCharsets.UTF_8));
    }
}
