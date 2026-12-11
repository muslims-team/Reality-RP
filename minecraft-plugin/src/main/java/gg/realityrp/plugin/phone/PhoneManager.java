package gg.realityrp.plugin.phone;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.realityrp.plugin.RealityRPPlugin;
import gg.realityrp.plugin.chat.RpChatManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PhoneManager {

    public enum CallState {
        RINGING,
        ACTIVE
    }

    public static final class ActiveCallSession {
        public final String callId;
        public final UUID callerUuid;
        public final UUID receiverUuid;
        public final String callerName;
        public final String receiverName;
        public final String callerNumber;
        public final String receiverNumber;
        public volatile CallState state;
        public final long createdAtMs;
        public volatile long answeredAtMs;

        public ActiveCallSession(
                String callId,
                UUID callerUuid,
                UUID receiverUuid,
                String callerName,
                String receiverName,
                String callerNumber,
                String receiverNumber
        ) {
            this.callId = callId;
            this.callerUuid = callerUuid;
            this.receiverUuid = receiverUuid;
            this.callerName = callerName;
            this.receiverName = receiverName;
            this.callerNumber = callerNumber;
            this.receiverNumber = receiverNumber;
            this.state = CallState.RINGING;
            this.createdAtMs = System.currentTimeMillis();
        }

        public boolean involves(UUID uuid) {
            return callerUuid.equals(uuid) || receiverUuid.equals(uuid);
        }

        public UUID partnerOf(UUID uuid) {
            return callerUuid.equals(uuid) ? receiverUuid : callerUuid;
        }
    }

    private static final long RING_TIMEOUT_MS = 30_000L;

    private final RealityRPPlugin plugin;
    private final Map<String, ActiveCallSession> activeCallsById = new ConcurrentHashMap<>();
    private final Map<UUID, String> activeCallByPlayer = new ConcurrentHashMap<>();
    private BukkitTask ringTimeoutTask;

    public PhoneManager(RealityRPPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        this.ringTimeoutTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkRingTimeouts, 40L, 40L);
    }

    public void stop() {
        if (ringTimeoutTask != null) {
            ringTimeoutTask.cancel();
            ringTimeoutTask = null;
        }
        activeCallsById.clear();
        activeCallByPlayer.clear();
    }

    public void onPlayerQuit(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        String callId = activeCallByPlayer.get(uuid);
        if (callId != null) {
            ActiveCallSession session = activeCallsById.get(callId);
            if (session != null) {
                endCallInternal(session, uuid, "ended", "Participant disconnected");
            }
        }
    }

    public void syncSnapshotAsync(Player player) {
        if (player == null || !player.isOnline()) return;
        String charId = plugin.characterManager().getActiveCharacterId(player.getUniqueId());
        if (charId == null || charId.isBlank() || !plugin.pluginConfig().isConfigured()) return;

        plugin.backend().getAsync("/api/plugin/phone/" + player.getUniqueId() + "/" + charId + "/snapshot")
                .thenAccept(res -> {
                    if (!res.isOk()) return;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            plugin.hudSync().sendPhoneSync(player, res.body());
                        }
                    });
                });
    }

    public void handlePhoneAction(Player player, JsonObject payload) {
        if (player == null || !player.isOnline() || payload == null) return;
        if (!plugin.characterManager().isInWorld(player.getUniqueId())) {
            sendActionError(player, "phone", "Enter the RP world first.");
            return;
        }
        String charId = plugin.characterManager().getActiveCharacterId(player.getUniqueId());
        if (charId == null || charId.isBlank()) {
            sendActionError(player, "phone", "No active character.");
            return;
        }

        String action = str(payload, "action", "");
        switch (action) {
            case "refresh" -> syncSnapshotAsync(player);
            case "contact_upsert" -> handleContactUpsert(player, charId, payload);
            case "contact_delete" -> handleContactDelete(player, charId, payload);
            case "dm_start" -> handleDmStart(player, charId, payload);
            case "group_create" -> handleGroupCreate(player, charId, payload);
            case "group_add" -> handleGroupMemberChange(player, charId, "/api/plugin/phone/conversations/group/add-member", payload);
            case "group_remove" -> handleGroupMemberChange(player, charId, "/api/plugin/phone/conversations/group/remove-member", payload);
            case "group_leave" -> handleGroupMemberChange(player, charId, "/api/plugin/phone/conversations/group/leave", payload);
            case "messages_fetch" -> handleMessagesFetch(player, charId, payload);
            case "message_send" -> handleMessageSend(player, charId, payload);
            case "call_dial" -> handleCallDial(player, charId, payload);
            case "call_accept" -> handleCallAccept(player, payload);
            case "call_decline" -> handleCallDeclineOrEnd(player, payload, true);
            case "call_end" -> handleCallDeclineOrEnd(player, payload, false);
            default -> sendActionError(player, action, "Unsupported phone action.");
        }
    }

    public void handleVoiceFrame(Player sender, byte[] audioBytes) {
        if (sender == null || audioBytes == null || audioBytes.length == 0 || audioBytes.length > 4096) return;
        String callId = activeCallByPlayer.get(sender.getUniqueId());
        if (callId == null) return;
        ActiveCallSession call = activeCallsById.get(callId);
        if (call == null || call.state != CallState.ACTIVE || !call.involves(sender.getUniqueId())) return;

        UUID partnerUuid = call.partnerOf(sender.getUniqueId());
        Player partner = Bukkit.getPlayer(partnerUuid);
        if (partner != null && partner.isOnline() && plugin.hudSync().hasModClient(partnerUuid)) {
            plugin.hudSync().sendVoiceFrame(partner, audioBytes);
        }
    }

    private void handleContactUpsert(Player player, String charId, JsonObject in) {
        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", player.getUniqueId().toString());
        body.addProperty("characterId", charId);
        body.addProperty("contactName", str(in, "contactName", ""));
        body.addProperty("phoneNumber", str(in, "phoneNumber", ""));

        plugin.backend().postAsync("/api/plugin/phone/contacts", body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!res.isOk()) {
                        sendActionError(player, "contact_upsert", res.errorMessage());
                        return;
                    }
                    syncSnapshotAsync(player);
                    sendActionOk(player, "contact_upsert", "Contact saved.");
                }));
    }

    private void handleContactDelete(Player player, String charId, JsonObject in) {
        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", player.getUniqueId().toString());
        body.addProperty("characterId", charId);
        body.addProperty("contactId", str(in, "contactId", ""));

        plugin.backend().postAsync("/api/plugin/phone/contacts/delete", body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!res.isOk()) {
                        sendActionError(player, "contact_delete", res.errorMessage());
                        return;
                    }
                    syncSnapshotAsync(player);
                    sendActionOk(player, "contact_delete", "Contact deleted.");
                }));
    }

    private void handleDmStart(Player player, String charId, JsonObject in) {
        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", player.getUniqueId().toString());
        body.addProperty("characterId", charId);
        if (in.has("targetPhoneNumber") && !in.get("targetPhoneNumber").isJsonNull()) {
            body.addProperty("targetPhoneNumber", in.get("targetPhoneNumber").getAsString());
        }
        if (in.has("targetCharacterId") && !in.get("targetCharacterId").isJsonNull()) {
            body.addProperty("targetCharacterId", in.get("targetCharacterId").getAsString());
        }
        body.addProperty("channelApp", str(in, "channelApp", "messages"));

        plugin.backend().postAsync("/api/plugin/phone/conversations/dm", body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!res.isOk()) {
                        sendActionError(player, "dm_start", res.errorMessage());
                        return;
                    }
                    syncSnapshotAsync(player);
                    JsonObject msgRes = new JsonObject();
                    if (res.body().has("conversation") && res.body().get("conversation").isJsonObject()) {
                        msgRes.add("conversation", res.body().getAsJsonObject("conversation"));
                        if (res.body().getAsJsonObject("conversation").has("id")) {
                            msgRes.addProperty("conversationId", res.body().getAsJsonObject("conversation").get("id").getAsString());
                        }
                    }
                    if (res.body().has("messages")) {
                        msgRes.add("messages", res.body().get("messages"));
                    }
                    plugin.hudSync().sendPhoneMessages(player, msgRes);
                }));
    }

    private void handleGroupCreate(Player player, String charId, JsonObject in) {
        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", player.getUniqueId().toString());
        body.addProperty("characterId", charId);
        body.addProperty("title", str(in, "title", ""));
        body.addProperty("channelApp", str(in, "channelApp", "messages"));
        if (in.has("memberPhoneNumbers") && in.get("memberPhoneNumbers").isJsonArray()) {
            body.add("memberPhoneNumbers", in.getAsJsonArray("memberPhoneNumbers"));
        }
        if (in.has("memberCharacterIds") && in.get("memberCharacterIds").isJsonArray()) {
            body.add("memberCharacterIds", in.getAsJsonArray("memberCharacterIds"));
        }

        plugin.backend().postAsync("/api/plugin/phone/conversations/group", body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!res.isOk()) {
                        sendActionError(player, "group_create", res.errorMessage());
                        return;
                    }
                    syncRecipients(res.body());
                    sendActionOk(player, "group_create", "Group created.");
                }));
    }

    private void handleGroupMemberChange(Player player, String charId, String endpoint, JsonObject in) {
        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", player.getUniqueId().toString());
        body.addProperty("characterId", charId);
        body.addProperty("conversationId", str(in, "conversationId", ""));
        if (in.has("targetPhoneNumber") && !in.get("targetPhoneNumber").isJsonNull()) {
            body.addProperty("targetPhoneNumber", in.get("targetPhoneNumber").getAsString());
        }
        if (in.has("targetCharacterId") && !in.get("targetCharacterId").isJsonNull()) {
            body.addProperty("targetCharacterId", in.get("targetCharacterId").getAsString());
        }

        plugin.backend().postAsync(endpoint, body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    if (!res.isOk()) {
                        sendActionError(player, "group_update", res.errorMessage());
                        return;
                    }
                    syncSnapshotAsync(player);
                    syncRecipients(res.body());
                    sendActionOk(player, "group_update", "Group updated.");
                }));
    }

    private void handleMessagesFetch(Player player, String charId, JsonObject in) {
        String convId = str(in, "conversationId", "");
        if (convId.isBlank()) return;
        plugin.backend().getAsync("/api/plugin/phone/" + player.getUniqueId() + "/" + charId + "/conversations/" + convId + "/messages")
                .thenAccept(res -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline() || !res.isOk()) return;
                    plugin.hudSync().sendPhoneMessages(player, res.body());
                    syncSnapshotAsync(player);
                }));
    }

    private void handleMessageSend(Player player, String charId, JsonObject in) {
        String convId = str(in, "conversationId", "");
        String msgBody = str(in, "body", "");
        boolean echoToChat = in.has("echoToChat") && in.get("echoToChat").getAsBoolean();

        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", player.getUniqueId().toString());
        body.addProperty("characterId", charId);
        body.addProperty("conversationId", convId);
        body.addProperty("body", msgBody);

        plugin.backend().postAsync("/api/plugin/phone/messages/send", body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!res.isOk()) {
                        if (player.isOnline()) sendActionError(player, "message_send", res.errorMessage());
                        return;
                    }
                    JsonObject msg = res.body().has("message") && res.body().get("message").isJsonObject()
                            ? res.body().getAsJsonObject("message")
                            : null;
                    if (res.body().has("recipientUuids") && res.body().get("recipientUuids").isJsonArray()) {
                        JsonArray arr = res.body().getAsJsonArray("recipientUuids");
                        for (JsonElement el : arr) {
                            try {
                                UUID targetUuid = UUID.fromString(el.getAsString());
                                Player target = Bukkit.getPlayer(targetUuid);
                                if (target != null && target.isOnline()) {
                                    if (msg != null) {
                                        JsonObject push = new JsonObject();
                                        push.addProperty("action", "message_new");
                                        push.add("message", msg);
                                        plugin.hudSync().sendPhoneEvent(target, push);
                                        if (echoToChat || !targetUuid.equals(player.getUniqueId())) {
                                            String senderName = str(msg, "senderName", player.getName());
                                            JsonObject chatObj = RpChatManager.buildChatPayload(
                                                    "group",
                                                    player.getUniqueId().toString(),
                                                    player.getName(),
                                                    senderName,
                                                    msgBody,
                                                    convId
                                            );
                                            if (echoToChat && plugin.hudSync().hasModClient(targetUuid)) {
                                                plugin.hudSync().sendChatMessage(target, chatObj);
                                            }
                                        }
                                    }
                                    syncSnapshotAsync(target);
                                }
                            } catch (IllegalArgumentException ignored) {
                            }
                        }
                    }
                }));
    }

    private void handleCallDial(Player caller, String callerCharId, JsonObject in) {
        UUID callerUuid = caller.getUniqueId();
        if (activeCallByPlayer.containsKey(callerUuid)) {
            sendActionError(caller, "call_dial", "You are already on another call.");
            return;
        }
        String targetNumber = str(in, "targetPhoneNumber", "");
        if (targetNumber.isBlank()) {
            sendActionError(caller, "call_dial", "Enter a valid phone number.");
            return;
        }

        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", callerUuid.toString());
        body.addProperty("characterId", callerCharId);
        body.addProperty("targetPhoneNumber", targetNumber);

        plugin.backend().postAsync("/api/plugin/phone/calls/start", body, false).thenAccept(res ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!caller.isOnline()) return;
                    if (!res.isOk()) {
                        sendActionError(caller, "call_dial", res.errorMessage());
                        return;
                    }
                    String callId = str(res.body(), "callId", "");
                    JsonObject callerObj = res.body().getAsJsonObject("caller");
                    JsonObject receiverObj = res.body().getAsJsonObject("receiver");
                    UUID receiverUuid;
                    try {
                        receiverUuid = UUID.fromString(receiverObj.get("playerUuid").getAsString());
                    } catch (Exception e) {
                        updateBackendCallStatus(callId, callerUuid, "missed", 0);
                        sendActionError(caller, "call_dial", "Recipient is unreachable.");
                        return;
                    }

                    Player receiver = Bukkit.getPlayer(receiverUuid);
                    if (receiver == null || !receiver.isOnline() || !plugin.characterManager().isInWorld(receiverUuid)) {
                        updateBackendCallStatus(callId, callerUuid, "missed", 0);
                        sendActionError(caller, "call_dial", "Subscriber is currently offline / unreachable.");
                        syncSnapshotAsync(caller);
                        return;
                    }
                    if (activeCallByPlayer.containsKey(receiverUuid)) {
                        updateBackendCallStatus(callId, callerUuid, "declined", 0);
                        sendActionError(caller, "call_dial", "Line busy — recipient is on another call.");
                        syncSnapshotAsync(caller);
                        return;
                    }
                    if (activeCallByPlayer.containsKey(callerUuid)) {
                        updateBackendCallStatus(callId, callerUuid, "ended", 0);
                        return;
                    }

                    ActiveCallSession session = new ActiveCallSession(
                            callId,
                            callerUuid,
                            receiverUuid,
                            str(callerObj, "fullName", caller.getName()),
                            str(receiverObj, "fullName", receiver.getName()),
                            str(callerObj, "phoneNumber", ""),
                            str(receiverObj, "phoneNumber", targetNumber)
                    );
                    activeCallsById.put(callId, session);
                    activeCallByPlayer.put(callerUuid, callId);
                    activeCallByPlayer.put(receiverUuid, callId);

                    sendCallStatePacket(caller, session, "RINGING", "outgoing", null);
                    sendCallStatePacket(receiver, session, "RINGING", "incoming", null);
                }));
    }

    private void handleCallAccept(Player receiver, JsonObject in) {
        UUID uuid = receiver.getUniqueId();
        String callId = activeCallByPlayer.get(uuid);
        if (callId == null) {
            sendActionError(receiver, "call_accept", "No incoming call to accept.");
            return;
        }
        ActiveCallSession session = activeCallsById.get(callId);
        if (session == null || !session.receiverUuid.equals(uuid) || session.state != CallState.RINGING) {
            sendActionError(receiver, "call_accept", "Call is no longer ringing.");
            return;
        }

        session.state = CallState.ACTIVE;
        session.answeredAtMs = System.currentTimeMillis();
        updateBackendCallStatus(session.callId, uuid, "active", 0);

        Player caller = Bukkit.getPlayer(session.callerUuid);
        if (caller != null && caller.isOnline()) {
            sendCallStatePacket(caller, session, "ACTIVE", "outgoing", null);
        }
        sendCallStatePacket(receiver, session, "ACTIVE", "incoming", null);
    }

    private void handleCallDeclineOrEnd(Player actor, JsonObject in, boolean isDecline) {
        UUID uuid = actor.getUniqueId();
        String callId = activeCallByPlayer.get(uuid);
        if (callId == null) return;
        ActiveCallSession session = activeCallsById.get(callId);
        if (session == null || !session.involves(uuid)) return;

        String status = (isDecline && session.state == CallState.RINGING) ? "declined" : "ended";
        String reason = "declined".equals(status) ? "Call declined" : "Call ended";
        endCallInternal(session, uuid, status, reason);
    }

    private void checkRingTimeouts() {
        long now = System.currentTimeMillis();
        for (ActiveCallSession session : activeCallsById.values()) {
            if (session.state == CallState.RINGING && (now - session.createdAtMs) >= RING_TIMEOUT_MS) {
                endCallInternal(session, session.callerUuid, "missed", "No answer");
            }
        }
    }

    private void endCallInternal(ActiveCallSession session, UUID actorUuid, String backendStatus, String reason) {
        if (activeCallsById.remove(session.callId) == null) return;
        activeCallByPlayer.remove(session.callerUuid, session.callId);
        activeCallByPlayer.remove(session.receiverUuid, session.callId);

        int durationSec = 0;
        if (session.state == CallState.ACTIVE && session.answeredAtMs > 0L) {
            durationSec = (int) Math.max(0L, (System.currentTimeMillis() - session.answeredAtMs) / 1000L);
        }

        updateBackendCallStatus(session.callId, actorUuid, backendStatus, durationSec);

        Player caller = Bukkit.getPlayer(session.callerUuid);
        Player receiver = Bukkit.getPlayer(session.receiverUuid);
        if (caller != null && caller.isOnline()) {
            sendCallStatePacket(caller, session, "ENDED", "outgoing", reason);
            syncSnapshotAsync(caller);
        }
        if (receiver != null && receiver.isOnline()) {
            sendCallStatePacket(receiver, session, "ENDED", "incoming", reason);
            syncSnapshotAsync(receiver);
        }
    }

    private void updateBackendCallStatus(String callId, UUID actorUuid, String status, int durationSeconds) {
        if (callId == null || callId.isBlank() || !plugin.pluginConfig().isConfigured()) return;
        JsonObject body = new JsonObject();
        body.addProperty("callId", callId);
        body.addProperty("actorUuid", actorUuid.toString());
        body.addProperty("status", status);
        body.addProperty("durationSeconds", durationSeconds);
        plugin.backend().postAsync("/api/plugin/phone/calls/status", body, false);
    }

    private void sendCallStatePacket(Player recipient, ActiveCallSession session, String state, String direction, String reason) {
        JsonObject obj = new JsonObject();
        obj.addProperty("callId", session.callId);
        obj.addProperty("state", state);
        obj.addProperty("direction", direction);
        boolean isCaller = recipient.getUniqueId().equals(session.callerUuid);
        obj.addProperty("peerName", isCaller ? session.receiverName : session.callerName);
        obj.addProperty("peerNumber", isCaller ? session.receiverNumber : session.callerNumber);
        obj.addProperty("answeredAtMs", session.answeredAtMs);
        if (reason != null) obj.addProperty("reason", reason);
        plugin.hudSync().sendCallEvent(recipient, obj);
    }

    private void syncRecipients(JsonObject body) {
        if (body == null || !body.has("recipientUuids") || !body.get("recipientUuids").isJsonArray()) return;
        for (JsonElement el : body.getAsJsonArray("recipientUuids")) {
            try {
                Player target = Bukkit.getPlayer(UUID.fromString(el.getAsString()));
                if (target != null && target.isOnline()) {
                    syncSnapshotAsync(target);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void sendActionOk(Player player, String action, String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("ok", true);
        obj.addProperty("action", action);
        obj.addProperty("message", message);
        plugin.hudSync().sendPhoneEvent(player, obj);
    }

    private void sendActionError(Player player, String action, String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("ok", false);
        obj.addProperty("action", action);
        obj.addProperty("message", message != null ? message : "Action failed.");
        plugin.hudSync().sendPhoneEvent(player, obj);
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }
}
