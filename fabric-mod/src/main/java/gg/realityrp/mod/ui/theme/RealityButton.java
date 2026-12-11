package gg.realityrp.mod.ui.theme;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.RealitySettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class RealityButton extends AbstractWidget {

    public enum Variant {
        PRIMARY,
        SECONDARY,
        DANGER,
        SUCCESS,
        GHOST
    }

    private final Runnable onPress;
    private Variant variant;
    private float hoverAnim = 0.0f;
    private float clickAnim = 0.0f;
    private long lastFrameNanos = System.nanoTime();

    public RealityButton(int x, int y, int width, int height, Component message, Variant variant, Runnable onPress) {
        super(x, y, width, height, message);
        this.variant = variant;
        this.onPress = onPress;
    }

    public static RealityButton primary(int x, int y, int w, int h, String label, Runnable onPress) {
        return new RealityButton(x, y, w, h, Component.literal(label), Variant.PRIMARY, onPress);
    }

    public static RealityButton secondary(int x, int y, int w, int h, String label, Runnable onPress) {
        return new RealityButton(x, y, w, h, Component.literal(label), Variant.SECONDARY, onPress);
    }

    public static RealityButton danger(int x, int y, int w, int h, String label, Runnable onPress) {
        return new RealityButton(x, y, w, h, Component.literal(label), Variant.DANGER, onPress);
    }

    public static RealityButton success(int x, int y, int w, int h, String label, Runnable onPress) {
        return new RealityButton(x, y, w, h, Component.literal(label), Variant.SUCCESS, onPress);
    }

    public static RealityButton ghost(int x, int y, int w, int h, String label, Runnable onPress) {
        return new RealityButton(x, y, w, h, Component.literal(label), Variant.GHOST, onPress);
    }

    public void setVariant(Variant variant) {
        this.variant = variant;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = now;

        boolean animations = RealityRPClientMod.settings() == null || RealityRPClientMod.settings().animationsEnabled();
        float targetHover = (this.active && this.isHovered()) ? 1.0f : 0.0f;
        if (animations) {
            hoverAnim += (targetHover - hoverAnim) * Math.min(1.0f, dt * 14.0f);
            clickAnim = Math.max(0.0f, clickAnim - dt * 5.0f);
        } else {
            hoverAnim = targetHover;
            clickAnim = 0.0f;
        }

        if (this.active && this.isHovered()) {
            graphics.requestCursor(CursorTypes.POINTING_HAND);
        }

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        int baseBg;
        int hoverBg;
        int baseBorder;
        int hoverBorder;
        int textCol;

        if (!this.active) {
            baseBg = 0xAA0A1220;
            hoverBg = 0xAA0A1220;
            baseBorder = 0xFF1A263A;
            hoverBorder = 0xFF1A263A;
            textCol = RealityTheme.TEXT_MUTED;
        } else {
            switch (variant) {
                case PRIMARY -> {
                    baseBg = 0xDD1A47A6;
                    hoverBg = 0xEE2563EB;
                    baseBorder = 0xFF3B82F6;
                    hoverBorder = 0xFF7DD3FC;
                    textCol = 0xFFFFFFFF;
                }
                case DANGER -> {
                    baseBg = 0xCC7F1D3A;
                    hoverBg = 0xEEBE123C;
                    baseBorder = 0xFFF43F5E;
                    hoverBorder = 0xFFFDA4AF;
                    textCol = 0xFFFFFFFF;
                }
                case SUCCESS -> {
                    baseBg = 0xCC0D5C43;
                    hoverBg = 0xEE059669;
                    baseBorder = 0xFF34D399;
                    hoverBorder = 0xFFA7F3D0;
                    textCol = 0xFFFFFFFF;
                }
                case GHOST -> {
                    baseBg = 0x660B1426;
                    hoverBg = 0xBB152847;
                    baseBorder = 0xFF1E3656;
                    hoverBorder = 0xFF38BDF8;
                    textCol = RealityTheme.lerpColor(RealityTheme.TEXT_SECONDARY, 0xFFFFFFFF, hoverAnim);
                }
                case SECONDARY -> {
                    baseBg = 0xD80D1B32;
                    hoverBg = 0xEC162E52;
                    baseBorder = 0xFF254572;
                    hoverBorder = 0xFF38BDF8;
                    textCol = RealityTheme.lerpColor(RealityTheme.TEXT_SECONDARY, 0xFFFFFFFF, hoverAnim);
                }
                default -> {
                    baseBg = 0xD80D1B32;
                    hoverBg = 0xEC162E52;
                    baseBorder = 0xFF254572;
                    hoverBorder = 0xFF38BDF8;
                    textCol = 0xFFFFFFFF;
                }
            }
        }

        int bg = RealityTheme.lerpColor(baseBg, hoverBg, hoverAnim);
        if (clickAnim > 0.01f) {
            bg = RealityTheme.lerpColor(bg, 0xFF60A5FA, clickAnim * 0.3f);
        }
        int border = RealityTheme.lerpColor(baseBorder, hoverBorder, hoverAnim);

        graphics.fill(x, y, x + w, y + h, bg);
        graphics.outline(x, y, w, h, border);
        if (this.active && variant == Variant.PRIMARY) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + 2, 0x667DD3FC);
        }

        Font font = Minecraft.getInstance().font;
        String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(12, w - 10));
        int ty = y + (h - font.lineHeight) / 2 + 1;
        graphics.centeredText(font, label, x + w / 2, ty, textCol);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!this.active || !this.visible) return;
        this.clickAnim = 1.0f;
        RealitySettings s = RealityRPClientMod.settings();
        if (s != null) {
            RealityTheme.playUiClick(s.masterVolume(), s.interfaceSounds());
        }
        if (onPress != null) {
            onPress.run();
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }
}
