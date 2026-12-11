package gg.realityrp.mod.character.ui;

import gg.realityrp.mod.character.CharacterClientManager;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class CharacterScreenBase extends Screen {

    protected final CharacterClientManager manager;
    protected final long openedAtMs = System.currentTimeMillis();

    protected CharacterScreenBase(CharacterClientManager manager, Component title) {
        super(title);
        this.manager = manager;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        manager.assetLoader().renderCoverBackground(graphics, this.width, this.height);
    }

    protected void renderTopLogoHeader(GuiGraphicsExtractor graphics, int centerX, int topY, int maxW, int maxH, String subtitle) {
        boolean drewLogo = manager.assetLoader().renderServerLogo(graphics, centerX, topY, maxW, maxH);
        if (!drewLogo) {
            // Crisp typographic crest when no custom logo image has been placed yet
            String title = "REALITYRP";
            int tw = this.font.width(title);
            graphics.text(this.font, title, centerX - tw / 2, topY + 6, 0xFFF8FAFC, true);
            int lineW = Math.min(130, tw + 40);
            graphics.fill(centerX - lineW / 2, topY + 18, centerX + lineW / 2, topY + 19, 0xAA38BDF8);
            if (subtitle != null && !subtitle.isBlank()) {
                graphics.centeredText(this.font, subtitle, centerX, topY + 23, 0xFF94A3B8);
            }
        } else if (subtitle != null && !subtitle.isBlank()) {
            graphics.centeredText(this.font, subtitle, centerX, topY + maxH + 3, 0xFF94A3B8);
        }
    }

    protected void renderStepBar(GuiGraphicsExtractor graphics, int centerX, int y, int activeStep) {
        String[] labels = {"1. Identity", "2. Appearance", "3. Confirm"};
        int pillW = Math.min(104, Math.max(76, (this.width - 80) / 3));
        int gap = 8;
        int totalW = pillW * 3 + gap * 2;
        int startX = centerX - totalW / 2;

        for (int i = 0; i < 3; i++) {
            int step = i + 1;
            int px = startX + i * (pillW + gap);
            boolean active = step == activeStep;
            boolean completed = step < activeStep;
            int bg = active ? 0xDD1E3A5F : (completed ? 0xBB112B27 : 0xAA0D1320);
            int border = active ? 0xFF38BDF8 : (completed ? 0xFF34D399 : 0xFF283548);
            int textCol = active ? 0xFFFFFFFF : (completed ? 0xFF6EE7B7 : 0xFF94A3B8);

            graphics.fill(px, y, px + pillW, y + 18, bg);
            graphics.outline(px, y, pillW, 18, border);
            graphics.centeredText(this.font, labels[i], px + pillW / 2, y + 5, textCol);
        }
    }

    protected static void drawGlassCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int bg, int border, int topAccent) {
        graphics.fill(x, y, x + w, y + h, bg);
        graphics.outline(x, y, w, h, border);
        if (topAccent != 0) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + 3, topAccent);
        }
    }

    protected static int lerpColor(int c1, int c2, float t) {
        float k = Math.max(0.0f, Math.min(1.0f, t));
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * k);
        int r = Math.round(r1 + (r2 - r1) * k);
        int g = Math.round(g1 + (g2 - g1) * k);
        int b = Math.round(b1 + (b2 - b1) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public void onServerFeedback(boolean ok, String action, String message) {
        // Subclasses can override if needed
    }
}
