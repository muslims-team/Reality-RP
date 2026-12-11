package gg.realityrp.mod.character;

import com.google.gson.JsonObject;
import gg.realityrp.mod.character.CharacterModels.CharacterCreationDraft;
import gg.realityrp.mod.character.CharacterModels.CharacterProfile;
import gg.realityrp.mod.character.CharacterModels.SelectionState;
import gg.realityrp.mod.character.appearance.CharacterAppearance;
import gg.realityrp.mod.character.appearance.PlayerSkinComposer;
import gg.realityrp.mod.character.assets.CustomAssetLoader;
import gg.realityrp.mod.character.ui.CharacterScreenBase;
import gg.realityrp.mod.character.ui.CharacterSelectionScreen;
import gg.realityrp.mod.config.ModConfig;
import gg.realityrp.mod.network.RealityRPNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CharacterClientManager {

    private final CustomAssetLoader assetLoader;
    private final PlayerSkinComposer skinComposer;
    private final Map<UUID, CharacterAppearance> syncedAppearances = new ConcurrentHashMap<>();

    private volatile SelectionState selectionState;
    private volatile CharacterProfile activeCharacter;
    private volatile boolean enteredWorld = false;
    private volatile boolean awaitingServerState = false;
    private volatile boolean requestInFlight = false;
    private volatile String feedbackMessage;
    private volatile boolean feedbackIsError = false;

    public CharacterClientManager(ModConfig config) {
        this.assetLoader = new CustomAssetLoader(config);
        this.skinComposer = new PlayerSkinComposer();
    }

    public CustomAssetLoader assetLoader() { return assetLoader; }
    public PlayerSkinComposer skinComposer() { return skinComposer; }
    public SelectionState selectionState() { return selectionState; }
    public CharacterProfile activeCharacter() { return activeCharacter; }
    public boolean hasEnteredWorld() { return enteredWorld; }
    public boolean isRequestInFlight() { return requestInFlight; }
    public String feedbackMessage() { return feedbackMessage; }
    public boolean feedbackIsError() { return feedbackIsError; }

    public void clearFeedback() {
        this.feedbackMessage = null;
        this.feedbackIsError = false;
    }

    public void onServerJoin() {
        this.enteredWorld = false;
        this.awaitingServerState = true;
        this.requestInFlight = false;
        this.activeCharacter = null;
        this.selectionState = null;
        clearFeedback();
    }

    public void onServerDisconnect() {
        this.enteredWorld = false;
        this.awaitingServerState = false;
        this.requestInFlight = false;
        this.activeCharacter = null;
        this.selectionState = null;
        this.syncedAppearances.clear();
        clearFeedback();
    }

    public void onCharacterStateReceived(JsonObject payload) {
        this.awaitingServerState = false;
        this.requestInFlight = false;
        this.selectionState = SelectionState.fromJson(payload);

        Minecraft mc = Minecraft.getInstance();
        if (!enteredWorld && !(mc.screen instanceof CharacterScreenBase)) {
            mc.setScreen(new CharacterSelectionScreen(this));
        } else if (mc.screen instanceof CharacterSelectionScreen sel) {
            sel.onStateRefreshed();
        }
    }

    public void onCharacterResultReceived(JsonObject payload) {
        this.requestInFlight = false;
        boolean ok = payload.has("ok") && payload.get("ok").getAsBoolean();
        String action = payload.has("action") && !payload.get("action").isJsonNull()
                ? payload.get("action").getAsString()
                : "";
        String msg = payload.has("message") && !payload.get("message").isJsonNull()
                ? payload.get("message").getAsString()
                : (ok ? "Success" : "Request failed");

        this.feedbackMessage = msg;
        this.feedbackIsError = !ok;

        Minecraft mc = Minecraft.getInstance();
        if ("create".equals(action) && ok) {
            if (payload.has("character") && payload.get("character").isJsonObject()) {
                CharacterProfile created = CharacterProfile.fromJson(payload.getAsJsonObject("character"));
                if (created != null) {
                    this.selectionState = new SelectionState(
                            created.playerUuid(),
                            true,
                            java.util.List.of(
                                    new CharacterModels.CharacterSlot(0, true, "LOCKED", null),
                                    new CharacterModels.CharacterSlot(1, false, "READY", created),
                                    new CharacterModels.CharacterSlot(2, true, "LOCKED", null)
                            )
                    );
                }
            }
            mc.setScreen(new CharacterSelectionScreen(this));
        } else if (mc.screen instanceof CharacterScreenBase base) {
            base.onServerFeedback(ok, action, msg);
        }
    }

    public void onCharacterEnteredReceived(JsonObject payload) {
        this.requestInFlight = false;
        this.awaitingServerState = false;
        this.enteredWorld = true;
        if (payload.has("character") && payload.get("character").isJsonObject()) {
            CharacterProfile profile = CharacterProfile.fromJson(payload.getAsJsonObject("character"));
            this.activeCharacter = profile;
            if (profile != null && profile.appearance() != null) {
                try {
                    UUID uuid = UUID.fromString(profile.playerUuid());
                    syncedAppearances.put(uuid, profile.appearance());
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CharacterScreenBase) {
            mc.setScreen(null);
        }
    }

    public void onAppearanceSyncReceived(JsonObject payload) {
        if (!payload.has("playerUuid") || payload.get("playerUuid").isJsonNull()) return;
        try {
            UUID uuid = UUID.fromString(payload.get("playerUuid").getAsString());
            JsonObject appObj = payload.has("appearance") && payload.get("appearance").isJsonObject()
                    ? payload.getAsJsonObject("appearance") : null;
            JsonObject clothObj = payload.has("clothing") && payload.get("clothing").isJsonObject()
                    ? payload.getAsJsonObject("clothing") : null;
            CharacterAppearance app = CharacterAppearance.fromJson(appObj, clothObj);
            syncedAppearances.put(uuid, app);
        } catch (IllegalArgumentException ignored) {
        }
    }

    public void submitCharacterCreation(CharacterCreationDraft draft) {
        if (requestInFlight) return;
        this.requestInFlight = true;
        this.feedbackMessage = null;
        this.feedbackIsError = false;
        RealityRPNetworking.sendCharacterCreate(draft.toCreatePayload());
    }

    public void requestSelectCenterCharacter(String characterId) {
        if (requestInFlight || characterId == null || characterId.isBlank()) return;
        this.requestInFlight = true;
        this.feedbackMessage = null;
        this.feedbackIsError = false;
        JsonObject payload = new JsonObject();
        payload.addProperty("slotIndex", CharacterModels.CENTER_SLOT_INDEX);
        payload.addProperty("characterId", characterId);
        RealityRPNetworking.sendCharacterSelect(payload);
    }

    public void enforceGateIfNeeded() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (!enteredWorld && awaitingServerState == false && selectionState != null) {
            if (mc.screen == null) {
                mc.setScreen(new CharacterSelectionScreen(this));
            }
        }
    }

    public PlayerSkin resolvePlayerSkin(UUID playerUuid, PlayerSkin original) {
        CharacterAppearance app = syncedAppearances.get(playerUuid);
        if (app == null && activeCharacter != null) {
            try {
                if (UUID.fromString(activeCharacter.playerUuid()).equals(playerUuid)) {
                    app = activeCharacter.appearance();
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (app == null) {
            return original;
        }
        Identifier texId = skinComposer.getOrComposeSkin(app);
        PlayerModelType model = app.isSlim() ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        return new PlayerSkin(
                new ClientAsset.ResourceTexture(texId, texId),
                original != null ? original.cape() : null,
                original != null ? original.elytra() : null,
                model,
                true
        );
    }
}
