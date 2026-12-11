package gg.realityrp.mod.phone;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.hud.NotificationManager.ToastKind;
import gg.realityrp.mod.network.RealityRPNetworking;
import gg.realityrp.mod.ui.SmartphoneScreen;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PhoneClientManager {

    public record ContactEntry(String id, String contactName, String phoneNumber, String targetCharacterId, String citizenName) {}

    public record MemberEntry(String characterId, String role, String fullName, String phoneNumber, boolean online) {}

    public record PhoneMessage(String id, String conversationId, String senderCharacterId, String senderName, String senderPhoneNumber, String body, String createdAt) {}

    public record ConversationSummary(
            String id,
            String kind,
            String channelApp,
            String title,
            String myRole,
            String updatedAt,
            int unreadCount,
            PhoneMessage lastMessage,
            List<MemberEntry> members
    ) {}

    public record CallHistoryEntry(
            String id,
            String direction,
            String otherCharacterId,
            String otherName,
            String otherNumber,
            String status,
            String startedAt,
            int durationSeconds
    ) {}

    public record DirectoryEntry(String characterId, String fullName, String phoneNumber, boolean online) {}

    public record ActiveCallState(
            String callId,
            String state, // RINGING | ACTIVE | ENDED
            String direction, // outgoing | incoming
            String peerName,
            String peerNumber,
            long answeredAtMs,
            String reason
    ) {
        public boolean isRinging() { return "RINGING".equals(state); }
        public boolean isActive() { return "ACTIVE".equals(state); }
    }

    private final PhoneVoiceEngine voiceEngine = new PhoneVoiceEngine();

    private volatile String ownCharacterId = "";
    private volatile String ownPhoneNumber = "";
    private volatile String ownFullName = "";
    private volatile List<ContactEntry> contacts = List.of();
    private volatile List<ConversationSummary> conversations = List.of();
    private volatile List<CallHistoryEntry> calls = List.of();
    private volatile List<DirectoryEntry> directory = List.of();
    private final Map<String, List<PhoneMessage>> messagesByConv = new ConcurrentHashMap<>();

    private volatile ActiveCallState activeCall;
    private volatile String statusBanner;
    private volatile boolean statusIsError = false;

    public PhoneVoiceEngine voiceEngine() { return voiceEngine; }
    public String ownCharacterId() { return ownCharacterId; }
    public String ownPhoneNumber() { return ownPhoneNumber; }
    public String ownFullName() { return ownFullName; }
    public List<ContactEntry> contacts() { return contacts; }
    public List<ConversationSummary> conversations() { return conversations; }
    public List<CallHistoryEntry> calls() { return calls; }
    public List<DirectoryEntry> directory() { return directory; }
    public ActiveCallState activeCall() { return activeCall; }
    public String statusBanner() { return statusBanner; }
    public boolean statusIsError() { return statusIsError; }

    public void clearStatusBanner() {
        this.statusBanner = null;
        this.statusIsError = false;
    }

    public List<PhoneMessage> messagesFor(String conversationId) {
        return messagesByConv.getOrDefault(conversationId, List.of());
    }

    public String resolveDisplayName(String phoneNumber, String fallback) {
        if (phoneNumber != null && !phoneNumber.isBlank()) {
            for (ContactEntry c : contacts) {
                if (phoneNumber.equals(c.phoneNumber())) {
                    return c.contactName();
                }
            }
        }
        return (fallback != null && !fallback.isBlank()) ? fallback : (phoneNumber != null ? phoneNumber : "Unknown");
    }

    public String conversationTitle(ConversationSummary conv) {
        if ("group".equals(conv.kind())) {
            return (conv.title() != null && !conv.title().isBlank()) ? conv.title() : "Group Chat";
        }
        for (MemberEntry m : conv.members()) {
            if (!m.characterId().equals(ownCharacterId)) {
                return resolveDisplayName(m.phoneNumber(), m.fullName());
            }
        }
        return "Direct Message";
    }

    public int totalUnreadMessages() {
        int total = 0;
        for (ConversationSummary c : conversations) total += Math.max(0, c.unreadCount());
        return total;
    }

    public int missedCallsCount() {
        int total = 0;
        for (CallHistoryEntry c : calls) {
            if ("incoming".equals(c.direction()) && "missed".equalsIgnoreCase(c.status())) total++;
        }
        return total;
    }

    public void onDisconnect() {
        voiceEngine.stopCallAudio();
        activeCall = null;
        contacts = List.of();
        conversations = List.of();
        calls = List.of();
        directory = List.of();
        messagesByConv.clear();
        statusBanner = null;
    }

    public void onPhoneSync(JsonObject obj) {
        if (obj == null) return;
        this.ownCharacterId = str(obj, "characterId", ownCharacterId);
        this.ownPhoneNumber = str(obj, "phoneNumber", ownPhoneNumber);
        this.ownFullName = str(obj, "fullName", ownFullName);

        if (obj.has("contacts") && obj.get("contacts").isJsonArray()) {
            List<ContactEntry> list = new ArrayList<>();
            for (JsonElement el : obj.getAsJsonArray("contacts")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                list.add(new ContactEntry(str(o, "id", ""), str(o, "contactName", ""),
                        str(o, "phoneNumber", ""), str(o, "targetCharacterId", ""), str(o, "citizenName", "")));
            }
            this.contacts = List.copyOf(list);
        }

        if (obj.has("conversations") && obj.get("conversations").isJsonArray()) {
            List<ConversationSummary> list = new ArrayList<>();
            for (JsonElement el : obj.getAsJsonArray("conversations")) {
                if (!el.isJsonObject()) continue;
                list.add(parseConversation(el.getAsJsonObject()));
            }
            this.conversations = List.copyOf(list);
        }

        if (obj.has("calls") && obj.get("calls").isJsonArray()) {
            List<CallHistoryEntry> list = new ArrayList<>();
            for (JsonElement el : obj.getAsJsonArray("calls")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                list.add(new CallHistoryEntry(
                        str(o, "id", ""),
                        str(o, "direction", "outgoing"),
                        str(o, "otherCharacterId", ""),
                        str(o, "otherName", ""),
                        str(o, "otherNumber", ""),
                        str(o, "status", "ended"),
                        str(o, "startedAt", ""),
                        o.has("durationSeconds") ? o.get("durationSeconds").getAsInt() : 0
                ));
            }
            this.calls = List.copyOf(list);
        }

        if (obj.has("directory") && obj.get("directory").isJsonArray()) {
            List<DirectoryEntry> list = new ArrayList<>();
            for (JsonElement el : obj.getAsJsonArray("directory")) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                list.add(new DirectoryEntry(str(o, "characterId", ""), str(o, "fullName", ""),
                        str(o, "phoneNumber", ""), o.has("online") && o.get("online").getAsBoolean()));
            }
            this.directory = List.copyOf(list);
        }

        refreshOpenPhoneUi();
    }

    public void onPhoneMessages(JsonObject obj) {
        if (obj == null) return;
        String convId = str(obj, "conversationId", "");
        if (convId.isBlank() && obj.has("conversation") && obj.get("conversation").isJsonObject()) {
            ConversationSummary conv = parseConversation(obj.getAsJsonObject("conversation"));
            convId = conv.id();
        }
        if (!convId.isBlank() && obj.has("messages") && obj.get("messages").isJsonArray()) {
            List<PhoneMessage> list = new ArrayList<>();
            for (JsonElement el : obj.getAsJsonArray("messages")) {
                if (!el.isJsonObject()) continue;
                list.add(parseMessage(el.getAsJsonObject()));
            }
            messagesByConv.put(convId, List.copyOf(list));
            if (Minecraft.getInstance().screen instanceof SmartphoneScreen screen) {
                screen.onConversationMessagesLoaded(convId);
            }
        }
    }

    public void onPhoneEvent(JsonObject obj) {
        if (obj == null) return;
        String action = str(obj, "action", "");
        if ("message_new".equals(action) && obj.has("message") && obj.get("message").isJsonObject()) {
            PhoneMessage msg = parseMessage(obj.getAsJsonObject("message"));
            List<PhoneMessage> existing = new ArrayList<>(messagesByConv.getOrDefault(msg.conversationId(), List.of()));
            boolean dup = existing.stream().anyMatch(m -> m.id().equals(msg.id()));
            if (!dup) {
                existing.add(msg);
                messagesByConv.put(msg.conversationId(), List.copyOf(existing));
            }
            boolean fromSelf = msg.senderCharacterId().equals(ownCharacterId);
            boolean dnd = RealityRPClientMod.settings() != null && RealityRPClientMod.settings().phoneDoNotDisturb();
            if (!fromSelf && !dnd && RealityRPClientMod.notifications() != null) {
                String fromName = resolveDisplayName(msg.senderPhoneNumber(), msg.senderName());
                RealityRPClientMod.notifications().push("Message from " + fromName, msg.body(), ToastKind.PHONE, 4200L);
            }
            refreshOpenPhoneUi();
            return;
        }

        boolean ok = !obj.has("ok") || obj.get("ok").getAsBoolean();
        String message = str(obj, "message", "");
        if (!message.isBlank()) {
            this.statusBanner = message;
            this.statusIsError = !ok;
            if (!ok && activeCall != null && "call_dial".equals(action)) {
                activeCall = null;
            }
            refreshOpenPhoneUi();
        }
    }

    public void onCallEvent(JsonObject obj) {
        if (obj == null) return;
        String callId = str(obj, "callId", "");
        String state = str(obj, "state", "ENDED");
        String direction = str(obj, "direction", "outgoing");
        String peerName = str(obj, "peerName", "Unknown");
        String peerNumber = str(obj, "peerNumber", "");
        long answeredAtMs = obj.has("answeredAtMs") ? obj.get("answeredAtMs").getAsLong() : 0L;
        String reason = str(obj, "reason", "");

        if ("ENDED".equals(state)) {
            voiceEngine.stopCallAudio();
            this.activeCall = null;
            if (!reason.isBlank()) {
                this.statusBanner = reason;
                this.statusIsError = false;
            }
            refreshOpenPhoneUi();
            return;
        }

        this.activeCall = new ActiveCallState(callId, state, direction, peerName, peerNumber, answeredAtMs, reason);
        if ("RINGING".equals(state) && "incoming".equals(direction)) {
            boolean dnd = RealityRPClientMod.settings() != null && RealityRPClientMod.settings().phoneDoNotDisturb();
            String resolved = resolveDisplayName(peerNumber, peerName);
            if (!dnd && RealityRPClientMod.notifications() != null) {
                RealityRPClientMod.notifications().push("Incoming Call", resolved + " (" + peerNumber + ")", ToastKind.PHONE, 6500L);
            }
        } else if ("ACTIVE".equals(state)) {
            voiceEngine.startCallAudio();
        }

        if (Minecraft.getInstance().screen instanceof SmartphoneScreen screen) {
            screen.onCallStateUpdated();
        }
    }

    public void onVoiceFrameReceived(byte[] audioBytes) {
        voiceEngine.enqueueIncomingAudio(audioBytes);
    }

    public void sendAction(String action, JsonObject extra) {
        JsonObject payload = extra != null ? extra.deepCopy() : new JsonObject();
        payload.addProperty("action", action);
        RealityRPNetworking.sendPhoneAction(payload);
    }

    private void refreshOpenPhoneUi() {
        if (Minecraft.getInstance().screen instanceof SmartphoneScreen screen) {
            screen.onPhoneStateUpdated();
        }
    }

    private ConversationSummary parseConversation(JsonObject o) {
        List<MemberEntry> members = new ArrayList<>();
        if (o.has("members") && o.get("members").isJsonArray()) {
            for (JsonElement mel : o.getAsJsonArray("members")) {
                if (!mel.isJsonObject()) continue;
                JsonObject m = mel.getAsJsonObject();
                members.add(new MemberEntry(
                        str(m, "characterId", ""),
                        str(m, "role", "member"),
                        str(m, "fullName", ""),
                        str(m, "phoneNumber", ""),
                        m.has("online") && m.get("online").getAsBoolean()
                ));
            }
        }
        PhoneMessage last = o.has("lastMessage") && o.get("lastMessage").isJsonObject()
                ? parseMessage(o.getAsJsonObject("lastMessage"))
                : null;
        return new ConversationSummary(
                str(o, "id", ""),
                str(o, "kind", "dm"),
                str(o, "channelApp", "messages"),
                str(o, "title", ""),
                str(o, "myRole", "member"),
                str(o, "updatedAt", ""),
                o.has("unreadCount") ? o.get("unreadCount").getAsInt() : 0,
                last,
                List.copyOf(members)
        );
    }

    private PhoneMessage parseMessage(JsonObject o) {
        return new PhoneMessage(
                str(o, "id", ""),
                str(o, "conversationId", ""),
                str(o, "senderCharacterId", ""),
                str(o, "senderName", ""),
                str(o, "senderPhoneNumber", ""),
                str(o, "body", ""),
                str(o, "createdAt", "")
        );
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj != null && obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }
}
