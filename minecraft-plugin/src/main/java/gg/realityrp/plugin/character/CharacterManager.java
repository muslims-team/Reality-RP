package gg.realityrp.plugin.character;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.character.CharacterCatalog.ValidationResult;
import gg.realityrp.plugin.http.BackendClient.ApiResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CharacterManager {

    public enum Phase {
        LOADING,
        AWAITING_CHARACTER,
        IN_WORLD
    }

    public static final class CharacterSession {
        private final UUID playerUuid;
        private volatile Phase phase = Phase.LOADING;
        private volatile JsonObject selectionPayload;
        private volatile JsonObject activeCharacter;
        private volatile String activeCharacterId;
        private volatile GameMode savedGameMode = GameMode.SURVIVAL;
        private volatile boolean pendingClientSync = false;

        public CharacterSession(UUID playerUuid) {
            this.playerUuid = playerUuid;
        }

        public UUID playerUuid() { return playerUuid; }
        public Phase phase() { return phase; }
        public JsonObject selectionPayload() { return selectionPayload; }
        public JsonObject activeCharacter() { return activeCharacter; }
        public String activeCharacterId() { return activeCharacterId; }
        public GameMode savedGameMode() { return savedGameMode; }
    }

    private final RealityRPPlugin plugin;
    private final Map<UUID, CharacterSession> sessions = new ConcurrentHashMap<>();
    private final Set<UUID> pendingCreateRequests = ConcurrentHashMap.newKeySet();
    private final Set<UUID> pendingSelectRequests = ConcurrentHashMap.newKeySet();

    public CharacterManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public CharacterSession getSession(UUID uuid) {
        return sessions.get(uuid);
    }

    public boolean isInWorld(UUID uuid) {
        if (!plugin.pluginConfig().characterCreationEnabled()) {
            return true;
        }
        CharacterSession s = sessions.get(uuid);
        return s != null && s.phase == Phase.IN_WORLD;
    }

    public String getActiveCharacterId(UUID uuid) {
        CharacterSession s = sessions.get(uuid);
        return s != null ? s.activeCharacterId : null;
    }

    public void onPlayerJoin(Player player) {
        UUID uuid = player.getUniqueId();
        CharacterSession session = new CharacterSession(uuid);
        session.savedGameMode = player.getGameMode() == GameMode.ADVENTURE ? GameMode.SURVIVAL : player.getGameMode();
        sessions.put(uuid, session);

        if (!plugin.pluginConfig().characterCreationEnabled()) {
            session.phase = Phase.IN_WORLD;
            plugin.economy().loadPlayerAsync(player);
            return;
        }

        applyPreRpGate(player);
        loadSelectionAsync(player, session);
    }

    public void onPlayerQuit(Player player) {
        UUID uuid = player.getUniqueId();
        pendingCreateRequests.remove(uuid);
        pendingSelectRequests.remove(uuid);
        CharacterSession removed = sessions.remove(uuid);
        if (removed != null && removed.phase == Phase.IN_WORLD && removed.activeCharacterId != null) {
            saveRpSnapshotAsync(player, removed.activeCharacterId);
        }
    }

    public void onClientHello(Player player) {
        UUID uuid = player.getUniqueId();
        CharacterSession session = sessions.get(uuid);
        if (session == null) return;

        // Send all currently active players' character appearances, updates, and persistent settings
        sendAllOnlineAppearancesTo(player);
        syncUpdatesAndSettingsAsync(player);

        if (session.phase == Phase.IN_WORLD && session.activeCharacter != null) {
            plugin.hudSync().sendCharacterEntered(player, session.activeCharacter);
            broadcastAppearance(player, session.activeCharacter);
            plugin.phoneManager().syncSnapshotAsync(player);
            return;
        }

        if (session.selectionPayload != null) {
            plugin.hudSync().sendCharacterState(player, session.selectionPayload);
        } else {
            session.pendingClientSync = true;
        }
    }

    private void applyPreRpGate(Player player) {
        player.setGameMode(GameMode.ADVENTURE);
        player.setInvisible(true);
        player.setInvulnerable(true);
        player.setAllowFlight(true);
        player.setFlying(true);

        // Hide gated player from in-world players and vice versa
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.getUniqueId().equals(player.getUniqueId())) continue;
            other.hidePlayer(plugin, player);
            CharacterSession otherSession = sessions.get(other.getUniqueId());
            if (otherSession == null || otherSession.phase != Phase.IN_WORLD) {
                player.hidePlayer(plugin, other);
            }
        }
    }

    private void releaseFromGate(Player player, CharacterSession session) {
        player.setFlying(false);
        player.setAllowFlight(session.savedGameMode == GameMode.CREATIVE || session.savedGameMode == GameMode.SPECTATOR);
        player.setInvulnerable(false);
        player.setInvisible(false);
        player.setGameMode(session.savedGameMode);

        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other.getUniqueId().equals(player.getUniqueId())) continue;
            CharacterSession otherSession = sessions.get(other.getUniqueId());
            if (otherSession != null && otherSession.phase == Phase.IN_WORLD) {
                other.showPlayer(plugin, player);
                player.showPlayer(plugin, other);
            }
        }
    }

    private void loadSelectionAsync(Player player, CharacterSession session) {
        UUID uuid = player.getUniqueId();
        if (!plugin.pluginConfig().isConfigured()) {
            player.sendMessage(Component.text("RealityRP backend is not configured. Cannot load character.", NamedTextColor.RED));
            return;
        }

        plugin.backend().getAsync("/api/plugin/characters/" + uuid).thenAccept(res -> {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!res.isOk()) {
                    plugin.getLogger().warning("Failed loading character state for " + player.getName() + ": " + res.errorMessage());
                    player.sendMessage(Component.text("Failed to load character data. Please reconnect.", NamedTextColor.RED));
                    return;
                }
                session.selectionPayload = enforceLockedSideSlots(res.body());
                session.phase = Phase.AWAITING_CHARACTER;
                if (plugin.hudSync().hasModClient(uuid) || session.pendingClientSync) {
                    session.pendingClientSync = false;
                    plugin.hudSync().sendCharacterState(player, session.selectionPayload);
                }
            });
        });
    }

    public void handleCreateCharacterPacket(Player player, JsonObject rawPayload) {
        UUID uuid = player.getUniqueId();
        if (!player.hasPermission("realityrp.character.create")) {
            plugin.hudSync().sendCharacterResult(player, false, "create", "You do not have permission to create a character.", null);
            return;
        }
        CharacterSession session = sessions.get(uuid);
        if (session == null || session.phase == Phase.IN_WORLD) {
            plugin.hudSync().sendCharacterResult(player, false, "create", "You are already in the RP world.", null);
            return;
        }
        if (hasCenterCharacter(session.selectionPayload)) {
            plugin.hudSync().sendCharacterResult(player, false, "create", "You already have a character on this account.", null);
            return;
        }
        if (!pendingCreateRequests.add(uuid)) {
            plugin.hudSync().sendCharacterResult(player, false, "create", "Character creation already in progress.", null);
            return;
        }

        ValidationResult validation = CharacterCatalog.validateCreateRequest(rawPayload);
        if (!validation.valid()) {
            pendingCreateRequests.remove(uuid);
            plugin.hudSync().sendCharacterResult(player, false, "create", validation.errorMessage(), null);
            return;
        }

        JsonObject backendBody = validation.normalizedPayload().deepCopy();
        backendBody.addProperty("playerUuid", uuid.toString());
        backendBody.addProperty("username", player.getName());
        backendBody.addProperty("startingWalletCents", plugin.pluginConfig().startingWalletCents());
        backendBody.addProperty("startingBankCents", plugin.pluginConfig().startingBankCents());

        plugin.backend().postAsync("/api/plugin/characters/create", backendBody, false).thenAccept(res -> {
            pendingCreateRequests.remove(uuid);
            if (!res.isOk()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        plugin.hudSync().sendCharacterResult(player, false, "create", res.errorMessage(), null);
                    }
                });
                return;
            }

            // Re-fetch authoritative 3-slot state from backend
            ApiResult stateRes = plugin.backend().getAsync("/api/plugin/characters/" + uuid).join();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                JsonObject createdChar = res.body().has("character") && res.body().get("character").isJsonObject()
                        ? res.body().getAsJsonObject("character")
                        : null;
                if (stateRes.isOk()) {
                    session.selectionPayload = enforceLockedSideSlots(stateRes.body());
                } else if (createdChar != null) {
                    session.selectionPayload = buildFallbackSelectionPayload(uuid.toString(), createdChar);
                }
                session.phase = Phase.AWAITING_CHARACTER;
                plugin.hudSync().sendCharacterState(player, session.selectionPayload);
                plugin.hudSync().sendCharacterResult(player, true, "create", "Character created successfully.", createdChar);
            });
        }).exceptionally(ex -> {
            pendingCreateRequests.remove(uuid);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    plugin.hudSync().sendCharacterResult(player, false, "create", "Character service unavailable.", null);
                }
            });
            return null;
        });
    }

    public void handleSelectCharacterPacket(Player player, JsonObject rawPayload) {
        UUID uuid = player.getUniqueId();
        if (!player.hasPermission("realityrp.character.select")) {
            plugin.hudSync().sendCharacterResult(player, false, "select", "You do not have permission to select a character.", null);
            return;
        }
        CharacterSession session = sessions.get(uuid);
        if (session == null) {
            plugin.hudSync().sendCharacterResult(player, false, "select", "Character session not initialized.", null);
            return;
        }
        if (session.phase == Phase.IN_WORLD) {
            return;
        }

        int slotIndex = rawPayload.has("slotIndex") && rawPayload.get("slotIndex").isJsonPrimitive()
                ? rawPayload.get("slotIndex").getAsInt()
                : -1;
        if (slotIndex != CharacterCatalog.CENTER_SLOT_INDEX) {
            plugin.hudSync().sendCharacterResult(player, false, "select", "This character slot is permanently locked.", null);
            return;
        }

        String characterId = rawPayload.has("characterId") && !rawPayload.get("characterId").isJsonNull()
                ? rawPayload.get("characterId").getAsString().trim()
                : "";
        if (characterId.isEmpty()) {
            plugin.hudSync().sendCharacterResult(player, false, "select", "Invalid character identifier.", null);
            return;
        }

        if (!pendingSelectRequests.add(uuid)) {
            return;
        }

        JsonObject backendBody = new JsonObject();
        backendBody.addProperty("playerUuid", uuid.toString());
        backendBody.addProperty("username", player.getName());
        backendBody.addProperty("characterId", characterId);
        backendBody.addProperty("slotIndex", CharacterCatalog.CENTER_SLOT_INDEX);

        plugin.backend().postAsync("/api/plugin/characters/select", backendBody, false).thenAccept(res -> {
            pendingSelectRequests.remove(uuid);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                if (!res.isOk() || !res.body().has("character") || !res.body().get("character").isJsonObject()) {
                    plugin.hudSync().sendCharacterResult(player, false, "select",
                            res.errorMessage() != null ? res.errorMessage() : "Unable to load character.", null);
                    return;
                }

                JsonObject character = res.body().getAsJsonObject("character");
                String verifiedOwner = character.has("playerUuid") ? character.get("playerUuid").getAsString() : "";
                if (!uuid.toString().equalsIgnoreCase(verifiedOwner)) {
                    plugin.hudSync().sendCharacterResult(player, false, "select", "Character ownership verification failed.", null);
                    return;
                }

                session.activeCharacter = character;
                session.activeCharacterId = character.get("characterId").getAsString();
                session.phase = Phase.IN_WORLD;

                releaseFromGate(player, session);
                plugin.itemManager().ensureCharacterItems(player, character);
                plugin.economy().loadCharacterAsync(player, session.activeCharacterId);
                plugin.hudSync().sendCharacterEntered(player, character);
                broadcastAppearance(player, character);
                plugin.phoneManager().syncSnapshotAsync(player);

                String fullName = character.has("fullName") ? character.get("fullName").getAsString() : player.getName();
                player.sendMessage(Component.text("Welcome to RealityRP, " + fullName + ".", NamedTextColor.GREEN));
            });
        }).exceptionally(ex -> {
            pendingSelectRequests.remove(uuid);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    plugin.hudSync().sendCharacterResult(player, false, "select", "Character service unavailable.", null);
                }
            });
            return null;
        });
    }

    public void savePlayerSettingsAsync(Player player, JsonObject settingsObj) {
        if (player == null || settingsObj == null || !plugin.pluginConfig().isConfigured()) return;
        JsonObject body = new JsonObject();
        body.addProperty("username", player.getName());
        body.add("settings", settingsObj);
        plugin.backend().postAsync("/api/plugin/settings/" + player.getUniqueId(), body, true);
    }

    private void syncUpdatesAndSettingsAsync(Player player) {
        if (!plugin.pluginConfig().isConfigured()) return;
        plugin.backend().getAsync("/api/plugin/updates").thenAccept(res -> {
            if (!res.isOk()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    plugin.hudSync().sendUpdatesSync(player, res.body());
                }
            });
        });
        plugin.backend().getAsync("/api/plugin/settings/" + player.getUniqueId()).thenAccept(res -> {
            if (!res.isOk()) return;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    plugin.hudSync().sendSettingsSync(player, res.body());
                }
            });
        });
    }

    private void broadcastAppearance(Player player, JsonObject character) {
        JsonObject syncPayload = new JsonObject();
        syncPayload.addProperty("protocol", plugin.hudSync().protocolVersion());
        syncPayload.addProperty("playerUuid", player.getUniqueId().toString());
        syncPayload.addProperty("characterId", character.get("characterId").getAsString());
        syncPayload.addProperty("fullName", character.has("fullName") ? character.get("fullName").getAsString() : player.getName());
        if (character.has("appearance")) syncPayload.add("appearance", character.get("appearance"));
        if (character.has("clothing")) syncPayload.add("clothing", character.get("clothing"));

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (plugin.hudSync().hasModClient(online.getUniqueId())) {
                plugin.hudSync().sendAppearanceSync(online, syncPayload);
            }
        }
    }

    private void sendAllOnlineAppearancesTo(Player recipient) {
        if (!plugin.hudSync().hasModClient(recipient.getUniqueId())) return;
        for (Player online : Bukkit.getOnlinePlayers()) {
            CharacterSession s = sessions.get(online.getUniqueId());
            if (s != null && s.phase == Phase.IN_WORLD && s.activeCharacter != null) {
                JsonObject syncPayload = new JsonObject();
                syncPayload.addProperty("protocol", plugin.hudSync().protocolVersion());
                syncPayload.addProperty("playerUuid", online.getUniqueId().toString());
                syncPayload.addProperty("characterId", s.activeCharacterId);
                syncPayload.addProperty("fullName", s.activeCharacter.has("fullName") ? s.activeCharacter.get("fullName").getAsString() : online.getName());
                if (s.activeCharacter.has("appearance")) syncPayload.add("appearance", s.activeCharacter.get("appearance"));
                if (s.activeCharacter.has("clothing")) syncPayload.add("clothing", s.activeCharacter.get("clothing"));
                plugin.hudSync().sendAppearanceSync(recipient, syncPayload);
            }
        }
    }

    private void saveRpSnapshotAsync(Player player, String characterId) {
        if (!plugin.pluginConfig().isConfigured()) return;
        JsonObject body = new JsonObject();
        body.addProperty("characterId", characterId);

        JsonObject invSnapshot = new JsonObject();
        invSnapshot.addProperty("lastWorld", player.getWorld().getName());
        invSnapshot.addProperty("x", Math.round(player.getLocation().getX() * 100.0) / 100.0);
        invSnapshot.addProperty("y", Math.round(player.getLocation().getY() * 100.0) / 100.0);
        invSnapshot.addProperty("z", Math.round(player.getLocation().getZ() * 100.0) / 100.0);
        invSnapshot.addProperty("health", player.getHealth());
        invSnapshot.addProperty("foodLevel", player.getFoodLevel());
        body.add("inventory", invSnapshot);

        plugin.backend().postAsync("/api/plugin/characters/" + player.getUniqueId() + "/rp-state", body, true);
    }

    private static boolean hasCenterCharacter(JsonObject selectionPayload) {
        if (selectionPayload == null || !selectionPayload.has("slots") || !selectionPayload.get("slots").isJsonArray()) {
            return false;
        }
        JsonArray slots = selectionPayload.getAsJsonArray("slots");
        for (var el : slots) {
            if (!el.isJsonObject()) continue;
            JsonObject slot = el.getAsJsonObject();
            int idx = slot.has("slotIndex") ? slot.get("slotIndex").getAsInt() : -1;
            if (idx == CharacterCatalog.CENTER_SLOT_INDEX && slot.has("character") && slot.get("character").isJsonObject()) {
                return true;
            }
        }
        return false;
    }

    private static JsonObject enforceLockedSideSlots(JsonObject raw) {
        JsonObject out = raw != null ? raw.deepCopy() : new JsonObject();
        JsonObject centerChar = null;
        if (out.has("slots") && out.get("slots").isJsonArray()) {
            for (var el : out.getAsJsonArray("slots")) {
                if (!el.isJsonObject()) continue;
                JsonObject s = el.getAsJsonObject();
                if (s.has("slotIndex") && s.get("slotIndex").getAsInt() == CharacterCatalog.CENTER_SLOT_INDEX
                        && s.has("character") && s.get("character").isJsonObject()) {
                    centerChar = s.getAsJsonObject("character");
                }
            }
        }
        String uuidStr = out.has("playerUuid") ? out.get("playerUuid").getAsString() : "";
        return buildFallbackSelectionPayload(uuidStr, centerChar);
    }

    private static JsonObject buildFallbackSelectionPayload(String playerUuid, JsonObject centerCharacter) {
        JsonObject out = new JsonObject();
        out.addProperty("playerUuid", playerUuid);
        out.addProperty("maxCharacters", 1);
        out.addProperty("hasCharacter", centerCharacter != null);

        JsonArray slots = new JsonArray();
        for (int i = 0; i < 3; i++) {
            JsonObject slot = new JsonObject();
            slot.addProperty("slotIndex", i);
            if (i == CharacterCatalog.CENTER_SLOT_INDEX) {
                slot.addProperty("locked", false);
                slot.addProperty("label", centerCharacter != null ? "READY" : "AVAILABLE");
                if (centerCharacter != null) {
                    slot.add("character", centerCharacter);
                } else {
                    slot.add("character", null);
                }
            } else {
                slot.addProperty("locked", true);
                slot.addProperty("label", "LOCKED");
                slot.add("character", null);
            }
            slots.add(slot);
        }
        out.add("slots", slots);
        return out;
    }
}
