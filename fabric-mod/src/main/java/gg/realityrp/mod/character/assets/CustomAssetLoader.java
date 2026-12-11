package gg.realityrp.mod.character.assets;

import com.mojang.blaze3d.platform.NativeImage;
import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.ModConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Loads owner-supplied PNG/JPG background and server logo images from the configured path
 * without ever generating replacement artwork. Supports cover-scaling & cropping for any resolution.
 */
public final class CustomAssetLoader {

    private static final Identifier BG_TEX_ID = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "dynamic/character_screen_bg");
    private static final Identifier LOGO_TEX_ID = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "dynamic/character_screen_logo");

    private static final class CachedImage {
        DynamicTexture texture;
        int width;
        int height;
        long lastModified = -1L;
        Path lastResolvedPath;
        boolean attemptedLoad = false;
    }

    private final ModConfig config;
    private final CachedImage bgCache = new CachedImage();
    private final CachedImage logoCache = new CachedImage();

    public CustomAssetLoader(ModConfig config) {
        this.config = config;
    }

    public void renderCoverBackground(GuiGraphicsExtractor graphics, int screenW, int screenH) {
        ensureLoaded(config.characterScreenBackground(), BG_TEX_ID, bgCache);

        if (bgCache.texture != null && bgCache.width > 0 && bgCache.height > 0) {
            float imgAspect = (float) bgCache.width / (float) bgCache.height;
            float scrAspect = (float) screenW / (float) Math.max(1, screenH);

            float srcW;
            float srcH;
            float u;
            float v;
            if (scrAspect > imgAspect) {
                // Screen is wider than image -> crop top/bottom
                srcW = bgCache.width;
                srcH = bgCache.width / scrAspect;
                u = 0.0f;
                v = (bgCache.height - srcH) * 0.5f;
            } else {
                // Screen is taller than image -> crop left/right
                srcH = bgCache.height;
                srcW = bgCache.height * scrAspect;
                u = (bgCache.width - srcW) * 0.5f;
                v = 0.0f;
            }

            graphics.blit(
                    RenderPipelines.GUI_TEXTURED,
                    BG_TEX_ID,
                    0, 0,
                    u, v,
                    screenW, screenH,
                    Math.max(1, Math.round(srcW)), Math.max(1, Math.round(srcH)),
                    bgCache.width, bgCache.height
            );
        } else {
            // Sleek dark cinematic fallback gradient when owner hasn't placed an image yet
            graphics.fillGradient(0, 0, screenW, screenH, 0xFF0A0F1A, 0xFF05070D);
            graphics.fillGradient(0, 0, screenW, screenH / 2, 0x261E3A5F, 0x00000000);
        }

        // Adjustable dark overlay + subtle top/bottom cinematic framing
        float opacity = config.characterScreenOverlayOpacity();
        int alpha = Math.max(0, Math.min(242, Math.round(opacity * 255.0f)));
        graphics.fill(0, 0, screenW, screenH, (alpha << 24) | 0x050811);
        graphics.fillGradient(0, 0, screenW, Math.min(72, screenH / 3), 0x8803050A, 0x0003050A);
        graphics.fillGradient(0, Math.max(0, screenH - 72), screenW, screenH, 0x0003050A, 0x9903050A);
    }

    public boolean renderServerLogo(GuiGraphicsExtractor graphics, int centerX, int topY, int maxWidth, int maxHeight) {
        ensureLoaded(config.characterScreenLogo(), LOGO_TEX_ID, logoCache);
        if (logoCache.texture == null || logoCache.width <= 0 || logoCache.height <= 0) {
            return false;
        }
        float scale = Math.min((float) maxWidth / logoCache.width, (float) maxHeight / logoCache.height);
        scale = Math.min(1.0f, scale);
        int drawW = Math.max(1, Math.round(logoCache.width * scale));
        int drawH = Math.max(1, Math.round(logoCache.height * scale));
        int x = centerX - drawW / 2;
        int y = topY + (maxHeight - drawH) / 2;

        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                LOGO_TEX_ID,
                x, y,
                0.0f, 0.0f,
                drawW, drawH,
                logoCache.width, logoCache.height,
                logoCache.width, logoCache.height
        );
        return true;
    }

    private void ensureLoaded(String configuredPath, Identifier texId, CachedImage cache) {
        Path resolved = resolveImageFile(configuredPath);
        if (resolved == null) {
            if (cache.texture != null) {
                releaseTexture(texId, cache);
            }
            cache.attemptedLoad = true;
            return;
        }

        try {
            long modTime = Files.getLastModifiedTime(resolved).toMillis();
            if (cache.texture != null && resolved.equals(cache.lastResolvedPath) && modTime == cache.lastModified) {
                return;
            }
            BufferedImage bi = ImageIO.read(resolved.toFile());
            if (bi == null) {
                if (!cache.attemptedLoad) {
                    RealityRPClientMod.LOGGER.warn("Could not decode image file: {}", resolved);
                }
                cache.attemptedLoad = true;
                return;
            }

            int w = bi.getWidth();
            int h = bi.getHeight();
            NativeImage nativeImg = new NativeImage(w, h, true);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    nativeImg.setPixel(x, y, bi.getRGB(x, y));
                }
            }

            releaseTexture(texId, cache);
            DynamicTexture dyn = new DynamicTexture(() -> texId.getPath(), nativeImg);
            Minecraft.getInstance().getTextureManager().register(texId, dyn);
            cache.texture = dyn;
            cache.width = w;
            cache.height = h;
            cache.lastModified = modTime;
            cache.lastResolvedPath = resolved;
            cache.attemptedLoad = true;
        } catch (Exception e) {
            if (!cache.attemptedLoad) {
                RealityRPClientMod.LOGGER.warn("Failed loading custom character screen asset {}: {}", resolved, e.getMessage());
            }
            cache.attemptedLoad = true;
        }
    }

    private static void releaseTexture(Identifier texId, CachedImage cache) {
        if (cache.texture != null) {
            Minecraft.getInstance().getTextureManager().release(texId);
            cache.texture.close();
            cache.texture = null;
        }
    }

    private static Path resolveImageFile(String configured) {
        Path gameDir = FabricLoader.getInstance().getGameDir();
        Path primary = Path.of(configured);
        if (!primary.isAbsolute()) {
            primary = gameDir.resolve(primary);
        }
        if (Files.isRegularFile(primary)) {
            return primary;
        }

        // Also check .png / .jpg / .jpeg siblings for convenience
        String fileName = primary.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String stem = dot > 0 ? fileName.substring(0, dot) : fileName;
        Path parent = primary.getParent();
        if (parent != null) {
            for (String ext : List.of(".png", ".jpg", ".jpeg")) {
                Path candidate = parent.resolve(stem + ext);
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }
}
