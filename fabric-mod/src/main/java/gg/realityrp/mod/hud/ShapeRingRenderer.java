package gg.realityrp.mod.hud;

import com.mojang.blaze3d.platform.NativeImage;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.HudConfig.GaugeStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public final class ShapeRingRenderer {

    private static final int TEX_SIZE = 88;
    private static final float CENTER = (TEX_SIZE - 1) / 2.0f;
    private static final float OUTER_R = 40.5f;
    private static final float INNER_R = 32.5f;
    private static final float MID_R = (OUTER_R + INNER_R) * 0.5f;
    private static final float HALF_THICK = (OUTER_R - INNER_R) * 0.5f;

    // Regular pointy-top hexagon apothem ratio sqrt(3)/2
    private static final float COS_30 = 0.8660254f;

    private final Identifier textureId;
    private DynamicTexture texture;
    private float lastRenderedPct = -999.0f;
    private int lastColor = 0;
    private GaugeStyle lastStyle = null;
    private boolean lastBg = true;

    public ShapeRingRenderer(String pathName) {
        this.textureId = Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, "dynamic/" + pathName);
    }

    public Identifier ensureUpdated(GaugeStyle style, float percent, int activeRgb, boolean showBg) {
        GaugeStyle effective = style == GaugeStyle.HEXAGON ? GaugeStyle.HEXAGON : GaugeStyle.CIRCLE;
        float clamped = Math.max(0.0f, Math.min(100.0f, percent));

        if (texture != null
                && effective == lastStyle
                && showBg == lastBg
                && Math.abs(clamped - lastRenderedPct) < 0.25f
                && activeRgb == lastColor) {
            return textureId;
        }

        if (texture == null) {
            NativeImage img = new NativeImage(TEX_SIZE, TEX_SIZE, true);
            texture = new DynamicTexture(() -> textureId.getPath(), img);
            Minecraft.getInstance().getTextureManager().register(textureId, texture);
        }

        NativeImage pixels = texture.getPixels();
        if (pixels != null) {
            if (effective == GaugeStyle.HEXAGON) {
                drawHexagonRing(pixels, clamped, activeRgb, showBg);
            } else {
                drawCircleRing(pixels, clamped, activeRgb, showBg);
            }
            texture.upload();
            lastRenderedPct = clamped;
            lastColor = activeRgb;
            lastStyle = effective;
            lastBg = showBg;
        }
        return textureId;
    }

    private static void drawCircleRing(NativeImage img, float percent, int activeRgb, boolean showBg) {
        int bgInnerRgb = 0x0B101B;
        int trackRgb = 0x2A364B;
        float sweepAngle = (float) ((percent / 100.0) * Math.PI * 2.0);

        for (int y = 0; y < TEX_SIZE; y++) {
            for (int x = 0; x < TEX_SIZE; x++) {
                float dx = x - CENTER;
                float dy = y - CENTER;
                float dist = (float) Math.hypot(dx, dy);

                int outArgb = 0;
                if (showBg && dist < INNER_R + 0.5f) {
                    float discCov = clamp01((INNER_R + 0.5f) - dist);
                    int discAlpha = Math.round(discCov * 175);
                    outArgb = (discAlpha << 24) | bgInnerRgb;
                }

                float ringDist = Math.abs(dist - MID_R);
                float trackCov = clamp01((HALF_THICK + 0.8f) - ringDist);

                if (trackCov > 0.0f) {
                    int trackAlpha = Math.round(trackCov * 185);
                    outArgb = blendArgb(outArgb, (trackAlpha << 24) | trackRgb);

                    if (percent > 0.01f) {
                        double angle = Math.atan2(dx, -dy);
                        if (angle < 0.0) angle += Math.PI * 2.0;

                        float arcCov;
                        if (percent >= 99.9f || angle <= sweepAngle) {
                            arcCov = trackCov;
                        } else {
                            float startCapX = CENTER;
                            float startCapY = CENTER - MID_R;
                            float endCapX = CENTER + MID_R * (float) Math.sin(sweepAngle);
                            float endCapY = CENTER - MID_R * (float) Math.cos(sweepAngle);
                            float dStart = (float) Math.hypot(x - startCapX, y - startCapY);
                            float dEnd = (float) Math.hypot(x - endCapX, y - endCapY);
                            arcCov = Math.max(
                                    clamp01((HALF_THICK + 0.8f) - dStart),
                                    clamp01((HALF_THICK + 0.8f) - dEnd)
                            );
                        }

                        if (arcCov > 0.0f) {
                            int arcAlpha = Math.round(arcCov * 255);
                            outArgb = blendArgb(outArgb, (arcAlpha << 24) | (activeRgb & 0xFFFFFF));
                        }
                    }
                }

                img.setPixel(x, y, outArgb);
            }
        }
    }

    private static void drawHexagonRing(NativeImage img, float percent, int activeRgb, boolean showBg) {
        int bgInnerRgb = 0x0B101B;
        int trackRgb = 0x2A364B;
        float sweepAngle = (float) ((percent / 100.0) * Math.PI * 2.0);

        float outerApothem = OUTER_R * COS_30;
        float innerApothem = INNER_R * COS_30;
        float midApothem = (outerApothem + innerApothem) * 0.5f;
        float halfHexThick = (outerApothem - innerApothem) * 0.5f;

        for (int y = 0; y < TEX_SIZE; y++) {
            for (int x = 0; x < TEX_SIZE; x++) {
                float dx = x - CENTER;
                float dy = y - CENTER;
                float rx = Math.abs(dx);
                float ry = Math.abs(dy);

                // Pointy-top 6-sided regular hexagon SDF
                float hexDist = Math.max(rx, rx * 0.5f + ry * COS_30);

                int outArgb = 0;
                if (showBg && hexDist < innerApothem + 0.5f) {
                    float fillCov = clamp01((innerApothem + 0.5f) - hexDist);
                    int fillAlpha = Math.round(fillCov * 178);
                    outArgb = (fillAlpha << 24) | bgInnerRgb;
                }

                float borderDist = Math.abs(hexDist - midApothem);
                float trackCov = clamp01((halfHexThick + 0.85f) - borderDist);

                if (trackCov > 0.0f) {
                    int trackAlpha = Math.round(trackCov * 190);
                    outArgb = blendArgb(outArgb, (trackAlpha << 24) | trackRgb);

                    if (percent > 0.01f) {
                        double angle = Math.atan2(dx, -dy);
                        if (angle < 0.0) angle += Math.PI * 2.0;

                        if (percent >= 99.9f || angle <= sweepAngle) {
                            int arcAlpha = Math.round(trackCov * 255);
                            outArgb = blendArgb(outArgb, (arcAlpha << 24) | (activeRgb & 0xFFFFFF));
                        } else {
                            // Soft edge anti-alias at sweep boundary along the hex ring
                            float radial = Math.max(1.0f, (float) Math.hypot(dx, dy));
                            double angDiff = angle - sweepAngle;
                            if (angDiff > Math.PI) angDiff -= Math.PI * 2.0;
                            float arcDist = Math.abs((float) angDiff) * radial;
                            if (arcDist < 1.3f) {
                                float edgeCov = trackCov * clamp01(1.3f - arcDist);
                                int arcAlpha = Math.round(edgeCov * 255);
                                outArgb = blendArgb(outArgb, (arcAlpha << 24) | (activeRgb & 0xFFFFFF));
                            }
                        }
                    }
                }

                img.setPixel(x, y, outArgb);
            }
        }
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static int blendArgb(int dst, int src) {
        float sa = ((src >>> 24) & 0xFF) / 255.0f;
        float da = ((dst >>> 24) & 0xFF) / 255.0f;
        float outA = sa + da * (1.0f - sa);
        if (outA <= 0.001f) return 0;

        int sr = (src >>> 16) & 0xFF, sg = (src >>> 8) & 0xFF, sb = src & 0xFF;
        int dr = (dst >>> 16) & 0xFF, dg = (dst >>> 8) & 0xFF, db = dst & 0xFF;

        int r = Math.round((sr * sa + dr * da * (1.0f - sa)) / outA);
        int g = Math.round((sg * sa + dg * da * (1.0f - sa)) / outA);
        int b = Math.round((sb * sa + db * da * (1.0f - sa)) / outA);
        return (Math.round(outA * 255.0f) << 24) | (r << 16) | (g << 8) | b;
    }
}
