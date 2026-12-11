package gg.realityrp.mod.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.CharacterClientManager;
import gg.realityrp.mod.character.CharacterModels.CharacterProfile;
import gg.realityrp.mod.character.ServerUpdatesStore;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.hud.HudChatTracker;
import gg.realityrp.mod.hud.HudState;
import gg.realityrp.mod.hud.RealityRPHudRenderer;
import gg.realityrp.mod.phone.PhoneClientManager;
import gg.realityrp.mod.ui.IdentityCardScreen;
import gg.realityrp.mod.ui.SmartphoneScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

public final class RealityRPNetworking {

    public static final int PROTOCOL_VERSION = 1;

    public record RawJsonPayload(Type<RawJsonPayload> payloadType, String json) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return payloadType;
        }
    }

    public record RawBytesPayload(Type<RawBytesPayload> payloadType, byte[] data) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return payloadType;
        }
    }

    // S2C JSON Channels
    public static final CustomPacketPayload.Type<RawJsonPayload> HUD_SYNC_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "hud_sync"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHARACTER_STATE_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "character_state"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHARACTER_RESULT_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "character_result"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHARACTER_ENTERED_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "character_entered"));
    public static final CustomPacketPayload.Type<RawJsonPayload> APPEARANCE_SYNC_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "appearance_sync"));
    public static final CustomPacketPayload.Type<RawJsonPayload> OPEN_PHONE_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "open_phone"));
    public static final CustomPacketPayload.Type<RawJsonPayload> OPEN_IDENTITY_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "open_identity"));
    public static final CustomPacketPayload.Type<RawJsonPayload> PHONE_SYNC_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "phone_sync"));
    public static final CustomPacketPayload.Type<RawJsonPayload> PHONE_MESSAGES_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "phone_messages"));
    public static final CustomPacketPayload.Type<RawJsonPayload> PHONE_EVENT_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "phone_event"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CALL_EVENT_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "call_event"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHAT_MESSAGE_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "chat_message"));
    public static final CustomPacketPayload.Type<RawJsonPayload> SETTINGS_SYNC_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "settings_sync"));
    public static final CustomPacketPayload.Type<RawJsonPayload> UPDATES_SYNC_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "updates_sync"));

    // C2S JSON Channels
    public static final CustomPacketPayload.Type<RawJsonPayload> CLIENT_HELLO_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "client_hello"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHARACTER_CREATE_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "character_create"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHARACTER_SELECT_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "character_select"));
    public static final CustomPacketPayload.Type<RawJsonPayload> PHONE_ACTION_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "phone_action"));
    public static final CustomPacketPayload.Type<RawJsonPayload> CHAT_SEND_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "chat_send"));
    public static final CustomPacketPayload.Type<RawJsonPayload> SETTINGS_SAVE_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "settings_save"));

    // Bidirectional Binary Voice Frame Channel
    public static final CustomPacketPayload.Type<RawBytesPayload> VOICE_FRAME_TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "voice_frame"));

    private static StreamCodec<RegistryFriendlyByteBuf, RawJsonPayload> rawCodec(CustomPacketPayload.Type<RawJsonPayload> type) {
        return StreamCodec.of(
                (RegistryFriendlyByteBuf buf, RawJsonPayload payload) ->
                        buf.writeBytes(payload.json().getBytes(StandardCharsets.UTF_8)),
                (RegistryFriendlyByteBuf buf) -> {
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return new RawJsonPayload(type, new String(bytes, StandardCharsets.UTF_8));
                }
        );
    }

    private static StreamCodec<RegistryFriendlyByteBuf, RawBytesPayload> bytesCodec(CustomPacketPayload.Type<RawBytesPayload> type) {
        return StreamCodec.of(
                (RegistryFriendlyByteBuf buf, RawBytesPayload payload) -> buf.writeBytes(payload.data()),
                (RegistryFriendlyByteBuf buf) -> {
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return new RawBytesPayload(type, bytes);
                }
        );
    }

    private RealityRPNetworking() {}

    public static void register(
            HudState hudState,
            HudConfig hudConfig,
            RealityRPHudRenderer hudRenderer,
            CharacterClientManager charManager,
            PhoneClientManager phoneManager,
            RealitySettings settings,
            ServerUpdatesStore updatesStore
    ) {
        // Register S2C
        PayloadTypeRegistry.clientboundPlay().register(HUD_SYNC_TYPE, rawCodec(HUD_SYNC_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(CHARACTER_STATE_TYPE, rawCodec(CHARACTER_STATE_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(CHARACTER_RESULT_TYPE, rawCodec(CHARACTER_RESULT_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(CHARACTER_ENTERED_TYPE, rawCodec(CHARACTER_ENTERED_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(APPEARANCE_SYNC_TYPE, rawCodec(APPEARANCE_SYNC_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(OPEN_PHONE_TYPE, rawCodec(OPEN_PHONE_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(OPEN_IDENTITY_TYPE, rawCodec(OPEN_IDENTITY_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(PHONE_SYNC_TYPE, rawCodec(PHONE_SYNC_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(PHONE_MESSAGES_TYPE, rawCodec(PHONE_MESSAGES_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(PHONE_EVENT_TYPE, rawCodec(PHONE_EVENT_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(CALL_EVENT_TYPE, rawCodec(CALL_EVENT_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(CHAT_MESSAGE_TYPE, rawCodec(CHAT_MESSAGE_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(SETTINGS_SYNC_TYPE, rawCodec(SETTINGS_SYNC_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(UPDATES_SYNC_TYPE, rawCodec(UPDATES_SYNC_TYPE));
        PayloadTypeRegistry.clientboundPlay().register(VOICE_FRAME_TYPE, bytesCodec(VOICE_FRAME_TYPE));

        // Register C2S
        PayloadTypeRegistry.serverboundPlay().register(CLIENT_HELLO_TYPE, rawCodec(CLIENT_HELLO_TYPE));
        PayloadTypeRegistry.serverboundPlay().register(CHARACTER_CREATE_TYPE, rawCodec(CHARACTER_CREATE_TYPE));
        PayloadTypeRegistry.serverboundPlay().register(CHARACTER_SELECT_TYPE, rawCodec(CHARACTER_SELECT_TYPE));
        PayloadTypeRegistry.serverboundPlay().register(PHONE_ACTION_TYPE, rawCodec(PHONE_ACTION_TYPE));
        PayloadTypeRegistry.serverboundPlay().register(CHAT_SEND_TYPE, rawCodec(CHAT_SEND_TYPE));
        PayloadTypeRegistry.serverboundPlay().register(SETTINGS_SAVE_TYPE, rawCodec(SETTINGS_SAVE_TYPE));
        PayloadTypeRegistry.serverboundPlay().register(VOICE_FRAME_TYPE, bytesCodec(VOICE_FRAME_TYPE));

        ClientPlayNetworking.registerGlobalReceiver(HUD_SYNC_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    try {
                        JsonObject obj = parseJson(payload.json());
                        if (obj == null) return;
                        int proto = obj.has("protocol") ? obj.get("protocol").getAsInt() : 0;
                        if (proto != PROTOCOL_VERSION) {
                            RealityRPClientMod.LOGGER.warn("Protocol version mismatch from server: {} (mod supports {})", proto, PROTOCOL_VERSION);
                            return;
                        }
                        long walletCents = obj.has("walletCents") ? obj.get("walletCents").getAsLong() : 0L;
                        long bankCents = obj.has("bankCents") ? obj.get("bankCents").getAsLong() : 0L;
                        String symbol = str(obj, "currencySymbol", "$");
                        float healthPct = obj.has("healthPercent") ? obj.get("healthPercent").getAsFloat() : 100.0f;
                        float hungerPct = obj.has("hungerPercent") ? obj.get("hungerPercent").getAsFloat() : 100.0f;
                        float thirstPct = obj.has("thirstPercent") ? obj.get("thirstPercent").getAsFloat() : 100.0f;
                        hudState.applyServerSync(walletCents, bankCents, symbol, healthPct, hungerPct, thirstPct);
                    } catch (Exception e) {
                        RealityRPClientMod.LOGGER.warn("Failed parsing HUD sync payload: {}", e.getMessage());
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(CHARACTER_STATE_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null) charManager.onCharacterStateReceived(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(CHARACTER_RESULT_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null) charManager.onCharacterResultReceived(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(CHARACTER_ENTERED_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null) charManager.onCharacterEnteredReceived(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(APPEARANCE_SYNC_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null) charManager.onAppearanceSyncReceived(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(OPEN_PHONE_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Minecraft.getInstance().setScreen(new SmartphoneScreen());
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(OPEN_IDENTITY_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    CharacterProfile profile = null;
                    if (obj != null) {
                        JsonObject src = obj.has("character") && obj.get("character").isJsonObject()
                                ? obj.getAsJsonObject("character") : obj;
                        profile = CharacterProfile.fromJson(src);
                    }
                    if (profile == null || profile.firstName().isBlank()) {
                        profile = charManager.activeCharacter();
                    }
                    if (profile != null) {
                        Minecraft.getInstance().setScreen(new IdentityCardScreen(profile));
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(PHONE_SYNC_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null && phoneManager != null) phoneManager.onPhoneSync(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(PHONE_MESSAGES_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null && phoneManager != null) phoneManager.onPhoneMessages(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(PHONE_EVENT_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null && phoneManager != null) phoneManager.onPhoneEvent(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(CALL_EVENT_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null && phoneManager != null) phoneManager.onCallEvent(obj);
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(CHAT_MESSAGE_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj == null) return;
                    HudChatTracker.addStructuredMessage(
                            str(obj, "id", ""),
                            str(obj, "channel", "global"),
                            str(obj, "senderDisplay", str(obj, "senderUsername", "")),
                            str(obj, "message", ""),
                            obj.has("timestampMs") ? obj.get("timestampMs").getAsLong() : System.currentTimeMillis()
                    );
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(SETTINGS_SYNC_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null && settings != null) {
                        settings.applyFromServerPayload(obj, hudConfig);
                    }
                })
        );

        ClientPlayNetworking.registerGlobalReceiver(UPDATES_SYNC_TYPE, (payload, context) ->
                context.client().execute(() -> {
                    JsonObject obj = parseJson(payload.json());
                    if (obj != null && updatesStore != null) {
                        updatesStore.applyServerSync(obj);
                    }
                })
        );

        // Handle incoming voice frames directly on netty/receiver or client safely via queue
        ClientPlayNetworking.registerGlobalReceiver(VOICE_FRAME_TYPE, (payload, context) -> {
            if (phoneManager != null && payload.data() != null) {
                phoneManager.onVoiceFrameReceived(payload.data());
            }
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            charManager.onServerJoin();
            JsonObject hello = new JsonObject();
            hello.addProperty("protocol", PROTOCOL_VERSION);
            hello.addProperty("modVersion", "1.0.0");
            if (ClientPlayNetworking.canSend(CLIENT_HELLO_TYPE)) {
                sender.sendPacket(new RawJsonPayload(CLIENT_HELLO_TYPE, hello.toString()));
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            hudState.resetServerSync();
            charManager.onServerDisconnect();
            if (phoneManager != null) {
                phoneManager.onDisconnect();
            }
        });
    }

    public static void sendCharacterCreate(JsonObject payload) {
        if (ClientPlayNetworking.canSend(CHARACTER_CREATE_TYPE)) {
            ClientPlayNetworking.send(new RawJsonPayload(CHARACTER_CREATE_TYPE, payload.toString()));
        }
    }

    public static void sendCharacterSelect(JsonObject payload) {
        if (ClientPlayNetworking.canSend(CHARACTER_SELECT_TYPE)) {
            ClientPlayNetworking.send(new RawJsonPayload(CHARACTER_SELECT_TYPE, payload.toString()));
        }
    }

    public static void sendPhoneAction(JsonObject payload) {
        if (ClientPlayNetworking.canSend(PHONE_ACTION_TYPE) && payload != null) {
            ClientPlayNetworking.send(new RawJsonPayload(PHONE_ACTION_TYPE, payload.toString()));
        }
    }

    public static void sendChatSend(String channel, String message, String target) {
        if (!ClientPlayNetworking.canSend(CHAT_SEND_TYPE)) return;
        JsonObject payload = new JsonObject();
        payload.addProperty("channel", channel == null ? "global" : channel);
        payload.addProperty("message", message == null ? "" : message);
        if (target != null && !target.isBlank()) {
            payload.addProperty("target", target.trim());
        }
        ClientPlayNetworking.send(new RawJsonPayload(CHAT_SEND_TYPE, payload.toString()));
    }

    public static void sendSettingsSave(JsonObject payload) {
        if (ClientPlayNetworking.canSend(SETTINGS_SAVE_TYPE) && payload != null) {
            ClientPlayNetworking.send(new RawJsonPayload(SETTINGS_SAVE_TYPE, payload.toString()));
        }
    }

    public static void sendVoiceFrame(byte[] audioBytes) {
        if (audioBytes != null && audioBytes.length > 0 && ClientPlayNetworking.canSend(VOICE_FRAME_TYPE)) {
            ClientPlayNetworking.send(new RawBytesPayload(VOICE_FRAME_TYPE, audioBytes));
        }
    }

    private static JsonObject parseJson(String raw) {
        try {
            JsonElement el = JsonParser.parseString(raw);
            return el.isJsonObject() ? el.getAsJsonObject() : null;
        } catch (Exception e) {
            RealityRPClientMod.LOGGER.warn("Failed parsing RealityRP JSON payload: {}", e.getMessage());
            return null;
        }
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }
}
