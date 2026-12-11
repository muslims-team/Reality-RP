package gg.realityrp.mod.ui.theme;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

public final class RealityTheme {

    private RealityTheme() {}

    // Core RealityRP Blue / Navy Design Tokens
    public static final int BG_DEEP = 0xEE060D19;
    public static final int BG_NAVY = 0xEE0A1528;
    public static final int BG_SURFACE = 0xE20F1F3A;
    public static final int BG_ELEVATED = 0xEE14294B;

    public static final int BORDER_SUBTLE = 0xFF1D3557;
    public static final int BORDER_BLUE = 0xFF2563EB;
    public static final int BORDER_CYAN = 0xFF38BDF8;

    public static final int BLUE_PRIMARY = 0xFF2563EB;
    public static final int BLUE_BRIGHT = 0xFF3B82F6;
    public static final int CYAN_ACCENT = 0xFF38BDF8;
    public static final int ICE_BLUE = 0xFF7DD3FC;

    public static final int GREEN = 0xFF34D399;
    public static final int AMBER = 0xFFFBBF24;
    public static final int RED = 0xFFF43F5E;
    public static final int PURPLE = 0xFFA78BFA;

    public static final int TEXT_PRIMARY = 0xFFF8FAFC;
    public static final int TEXT_SECONDARY = 0xFFCBD5E1;
    public static final int TEXT_MUTED = 0xFF64748B;

    public static int withAlpha(int rgbOrArgb, float alpha01) {
        float clamped = Math.max(0.0f, Math.min(1.0f, alpha01));
        int baseAlpha = (rgbOrArgb >>> 24) & 0xFF;
        if (baseAlpha == 0) baseAlpha = 255;
        int outAlpha = Math.max(4, Math.min(255, Math.round(baseAlpha * clamped)));
        return (outAlpha << 24) | (rgbOrArgb & 0xFFFFFF);
    }

    public static int lerpColor(int c1, int c2, float t) {
        float k = Math.max(0.0f, Math.min(1.0f, t));
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        return (Math.round(a1 + (a2 - a1) * k) << 24)
                | (Math.round(r1 + (r2 - r1) * k) << 16)
                | (Math.round(g1 + (g2 - g1) * k) << 8)
                | Math.round(b1 + (b2 - b1) * k);
    }

    public static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, float opacity, int borderCol, int topAccentCol) {
        int bgTop = withAlpha(BG_NAVY, opacity);
        int bgBot = withAlpha(BG_DEEP, opacity);
        g.fillGradient(x, y, x + w, y + h, bgTop, bgBot);
        g.outline(x, y, w, h, withAlpha(borderCol, Math.min(1.0f, opacity + 0.12f)));
        if (topAccentCol != 0) {
            g.fill(x + 1, y + 1, x + w - 1, y + 2, withAlpha(topAccentCol, Math.min(1.0f, opacity + 0.1f)));
        }
    }

    public static void drawPlayerPortrait(GuiGraphicsExtractor g, Identifier skinTex, int x, int y, int size) {
        if (skinTex == null) return;
        // Base face (u=8, v=8, 8x8 on 64x64 texture)
        g.blit(RenderPipelines.GUI_TEXTURED, skinTex, x, y, 8.0f, 8.0f, size, size, 8, 8, 64, 64);
        // Hair/hat/accessories overlay (u=40, v=8, 8x8 on 64x64 texture)
        g.blit(RenderPipelines.GUI_TEXTURED, skinTex, x, y, 40.0f, 8.0f, size, size, 8, 8, 64, 64);
    }

    public static void drawGearIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 3, cy - 3, cx + 3, cy + 3, col);
        g.fill(cx - 1, cy - 5, cx + 1, cy + 5, col);
        g.fill(cx - 5, cy - 1, cx + 5, cy + 1, col);
        g.fill(cx - 1, cy - 1, cx + 1, cy + 1, BG_DEEP);
    }

    public static void drawBellIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 1, cy - 5, cx + 1, cy - 4, col);
        g.fill(cx - 3, cy - 4, cx + 3, cy + 1, col);
        g.fill(cx - 4, cy + 1, cx + 4, cy + 3, col);
        g.fill(cx - 1, cy + 3, cx + 1, cy + 5, col);
    }

    public static void drawPhoneIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 3, cy - 5, cx + 3, cy + 5, col);
        g.fill(cx - 2, cy - 3, cx + 2, cy + 3, BG_DEEP);
        g.fill(cx - 1, cy + 3, cx + 1, cy + 4, col);
    }

    public static void drawChatIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 5, cy - 4, cx + 5, cy + 2, col);
        g.fill(cx - 3, cy + 2, cx - 1, cy + 4, col);
        g.fill(cx - 3, cy - 2, cx + 3, cy - 1, BG_DEEP);
        g.fill(cx - 3, cy, cx + 1, cy + 1, BG_DEEP);
    }

    public static void drawContactsIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 2, cy - 4, cx + 2, cy - 1, col);
        g.fill(cx - 4, cy, cx + 4, cy + 4, col);
    }

    public static void drawDiscordRpIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 5, cy - 3, cx + 5, cy + 3, col);
        g.fill(cx - 3, cy - 1, cx - 1, cy + 1, BG_DEEP);
        g.fill(cx + 1, cy - 1, cx + 3, cy + 1, BG_DEEP);
        g.fill(cx - 3, cy + 3, cx - 1, cy + 4, col);
        g.fill(cx + 1, cy + 3, cx + 3, cy + 4, col);
    }

    public static void drawMicIcon(GuiGraphicsExtractor g, int cx, int cy, int col, boolean muted) {
        g.fill(cx - 2, cy - 4, cx + 2, cy + 1, col);
        g.fill(cx - 3, cy, cx + 3, cy + 2, col);
        g.fill(cx - 1, cy + 2, cx + 1, cy + 4, col);
        g.fill(cx - 2, cy + 4, cx + 2, cy + 5, col);
        if (muted) {
            for (int i = -4; i <= 4; i++) {
                g.fill(cx + i, cy + i, cx + i + 1, cy + i + 1, RED);
            }
        }
    }

    public static void drawPinIcon(GuiGraphicsExtractor g, int cx, int cy, int col) {
        g.fill(cx - 2, cy - 4, cx + 2, cy, col);
        g.fill(cx - 1, cy, cx + 1, cy + 4, col);
        g.fill(cx, cy - 3, cx + 1, cy - 2, BG_DEEP);
    }

    public static void drawBadge(GuiGraphicsExtractor g, Font font, int x, int y, String text, int bg, int border, int textCol) {
        int w = font.width(text) + 10;
        g.fill(x, y, x + w, y + 13, bg);
        g.outline(x, y, w, 13, border);
        g.text(font, text, x + 5, y + 3, textCol);
    }

    public static void playUiClick(float masterVolume, boolean uiSoundsEnabled) {
        if (!uiSoundsEnabled || masterVolume <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, Math.min(1.0f, masterVolume * 0.45f)));
    }

    public static void playNotificationChime(float masterVolume, boolean notifySoundsEnabled) {
        if (!notifySoundsEnabled || masterVolume <= 0.01f) return;
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.15f, Math.min(1.0f, masterVolume * 0.45f)));
    }
}
