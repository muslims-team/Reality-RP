package gg.realityrp.mod.hud;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.RealitySettings;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class NotificationManager {

    public enum ToastKind {
        INFO(RealityTheme.CYAN_ACCENT),
        SUCCESS(RealityTheme.GREEN),
        WARNING(RealityTheme.AMBER),
        ALERT(RealityTheme.RED),
        PHONE(RealityTheme.BLUE_BRIGHT);

        public final int accent;

        ToastKind(int accent) {
            this.accent = accent;
        }
    }

    private static final class Toast {
        final String title;
        final String body;
        final ToastKind kind;
        final long createdAtMs;
        final long expiresAtMs;

        Toast(String title, String body, ToastKind kind, long durationMs) {
            this.title = title;
            this.body = body;
            this.kind = kind;
            this.createdAtMs = System.currentTimeMillis();
            this.expiresAtMs = this.createdAtMs + durationMs;
        }
    }

    private final List<Toast> toasts = new ArrayList<>();

    public synchronized void push(String title, String body, ToastKind kind, long durationMs) {
        RealitySettings settings = RealityRPClientMod.settings();
        if (settings != null && !settings.showNotifications()) {
            return;
        }
        toasts.add(0, new Toast(title, body, kind, Math.max(1800L, durationMs)));
        while (toasts.size() > 4) {
            toasts.remove(toasts.size() - 1);
        }
        if (settings != null) {
            RealityTheme.playNotificationChime(settings.masterVolume(), settings.notificationSounds());
        }
    }

    public synchronized void clear() {
        toasts.clear();
    }

    public synchronized void render(GuiGraphicsExtractor g, Font font, int screenW, int screenH) {
        if (toasts.isEmpty()) return;
        RealitySettings settings = RealityRPClientMod.settings();
        if (settings != null && !settings.showNotifications()) return;

        long now = System.currentTimeMillis();
        Iterator<Toast> it = toasts.iterator();
        while (it.hasNext()) {
            if (now >= it.next().expiresAtMs) {
                it.remove();
            }
        }
        if (toasts.isEmpty()) return;

        float opacity = settings != null ? settings.uiOpacity() : 0.90f;
        int w = 186;
        int h = 34;
        int xBase = screenW - w - 14;
        int y = 14;

        for (Toast t : toasts) {
            long age = now - t.createdAtMs;
            long rem = t.expiresAtMs - now;
            float fade = 1.0f;
            if (age < 180L) fade = age / 180.0f;
            else if (rem < 260L) fade = Math.max(0.0f, rem / 260.0f);

            int slideX = Math.round((1.0f - fade) * 18.0f);
            int x = xBase + slideX;
            RealityTheme.drawPanel(g, x, y, w, h, opacity * fade, RealityTheme.BORDER_SUBTLE, t.kind.accent);
            g.fill(x + 2, y + 4, x + 4, y + h - 4, RealityTheme.withAlpha(t.kind.accent, fade));
            RealityTheme.drawBellIcon(g, x + 13, y + h / 2, RealityTheme.withAlpha(t.kind.accent, fade));

            String titleClip = font.plainSubstrByWidth(t.title, w - 30);
            String bodyClip = font.plainSubstrByWidth(t.body, w - 30);
            int alpha = Math.max(8, Math.round(255 * fade));
            g.text(font, titleClip, x + 23, y + 7, (alpha << 24) | 0xF8FAFC);
            g.text(font, bodyClip, x + 23, y + 19, (alpha << 24) | 0x94A3B8);

            y += h + 6;
        }
    }
}
