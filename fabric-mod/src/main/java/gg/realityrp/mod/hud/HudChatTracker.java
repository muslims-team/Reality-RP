package gg.realityrp.mod.hud;

import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class HudChatTracker {

    public enum ChatChannel {
        GLOBAL("global", "GLOBAL", 0xFF38BDF8),
        LOCAL("local", "LOCAL", 0xFF60A5FA),
        PM("pm", "PM", 0xFFA78BFA),
        GROUP("group", "GROUP", 0xFF34D399),
        DISCORD("discord", "DISCORD", 0xFF818CF8),
        SYSTEM("system", "SYSTEM", 0xFFFBBF24);

        public final String id;
        public final String tag;
        public final int color;

        ChatChannel(String id, String tag, int color) {
            this.id = id;
            this.tag = tag;
            this.color = color;
        }

        public static ChatChannel fromId(String id) {
            if (id == null) return SYSTEM;
            String norm = id.trim().toLowerCase(Locale.ROOT);
            for (ChatChannel c : values()) {
                if (c.id.equals(norm)) return c;
            }
            return SYSTEM;
        }
    }

    public record ChatEntry(
            String id,
            ChatChannel channel,
            String senderDisplay,
            String message,
            Component rawText,
            long receivedAtMs,
            String timeLabel
    ) {}

    public static final long MESSAGE_VISIBLE_MS = 6_000L;
    private static final int MAX_STORED_MESSAGES = 120;
    private static final int MAX_SENT_HISTORY = 40;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private static final List<ChatEntry> MESSAGES = new ArrayList<>();
    private static final List<String> SENT_HISTORY = new ArrayList<>();

    private HudChatTracker() {}

    public static synchronized void addStructuredMessage(
            String id,
            String channelId,
            String senderDisplay,
            String message,
            long timestampMs
    ) {
        if (message == null || message.isBlank()) return;
        if (id != null && !id.isBlank()) {
            for (int i = MESSAGES.size() - 1; i >= Math.max(0, MESSAGES.size() - 15); i--) {
                if (id.equals(MESSAGES.get(i).id())) {
                    return;
                }
            }
        }
        ChatChannel ch = ChatChannel.fromId(channelId);
        String sender = (senderDisplay == null || senderDisplay.isBlank()) ? ch.tag : senderDisplay;
        String formatted = "[" + ch.tag + "] " + (ch == ChatChannel.SYSTEM ? message : (sender + ": " + message));
        long ts = timestampMs > 0 ? timestampMs : System.currentTimeMillis();
        MESSAGES.add(new ChatEntry(id, ch, sender, message, Component.literal(formatted), ts, formatTime(ts)));
        trim();
    }

    public static synchronized void addMessage(Component text) {
        if (text == null) return;
        String plain = text.getString();
        if (plain == null || plain.isBlank()) return;
        long now = System.currentTimeMillis();
        if (!MESSAGES.isEmpty()) {
            ChatEntry last = MESSAGES.get(MESSAGES.size() - 1);
            if (Math.abs(now - last.receivedAtMs()) < 300L && last.message().equals(plain.trim())) {
                return;
            }
        }
        MESSAGES.add(new ChatEntry(null, ChatChannel.SYSTEM, "System", plain, text, now, formatTime(now)));
        trim();
    }

    public static synchronized void addSentHistory(String line) {
        if (line == null || line.isBlank()) return;
        if (!SENT_HISTORY.isEmpty() && SENT_HISTORY.get(SENT_HISTORY.size() - 1).equals(line)) {
            return;
        }
        SENT_HISTORY.add(line);
        while (SENT_HISTORY.size() > MAX_SENT_HISTORY) {
            SENT_HISTORY.remove(0);
        }
    }

    public static synchronized List<String> sentHistory() {
        return List.copyOf(SENT_HISTORY);
    }

    public static synchronized void clear() {
        MESSAGES.clear();
    }

    public static synchronized List<ChatEntry> snapshotVisible(boolean autoHide, int maxEntries) {
        long now = System.currentTimeMillis();
        List<ChatEntry> result = new ArrayList<>();
        for (int i = MESSAGES.size() - 1; i >= 0 && result.size() < maxEntries; i--) {
            ChatEntry entry = MESSAGES.get(i);
            if (!autoHide || (now - entry.receivedAtMs()) <= MESSAGE_VISIBLE_MS) {
                result.add(0, entry);
            }
        }
        return result;
    }

    public static synchronized List<ChatEntry> snapshotAll(ChatChannel filterOrNull) {
        if (filterOrNull == null) {
            return List.copyOf(MESSAGES);
        }
        List<ChatEntry> filtered = new ArrayList<>();
        for (ChatEntry e : MESSAGES) {
            if (e.channel() == filterOrNull) {
                filtered.add(e);
            }
        }
        return filtered;
    }

    public static synchronized boolean hasActiveMessages(boolean autoHide) {
        if (MESSAGES.isEmpty()) return false;
        if (!autoHide) return true;
        long now = System.currentTimeMillis();
        for (int i = MESSAGES.size() - 1; i >= 0; i--) {
            if ((now - MESSAGES.get(i).receivedAtMs()) <= MESSAGE_VISIBLE_MS) {
                return true;
            }
        }
        return false;
    }

    private static void trim() {
        while (MESSAGES.size() > MAX_STORED_MESSAGES) {
            MESSAGES.remove(0);
        }
    }

    private static String formatTime(long ms) {
        LocalTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime();
        return TIME_FMT.format(t);
    }
}
