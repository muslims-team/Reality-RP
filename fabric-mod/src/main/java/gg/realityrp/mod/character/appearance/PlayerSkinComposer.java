package gg.realityrp.mod.character.appearance;

import com.mojang.blaze3d.platform.NativeImage;
import gg.realityrp.mod.RealityRPClientMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Composites Minecraft 64x64 player skins in real time from base skin tone, facial features,
 * modest boxer/underwear base outfit, and modular clothing PNG templates tinted to each color variant.
 */
public final class PlayerSkinComposer {

    private static final int MAX_SKIN_CACHE = 48;
    private static final Identifier BASE_UNDERWEAR_TEX = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID, "textures/clothing/base_underwear.png");

    private final Map<String, NativeImage> templateCache = new ConcurrentHashMap<>();
    private final Map<String, Identifier> composedCache = new LinkedHashMap<>(32, 0.75f, true);
    private final Map<String, DynamicTexture> texturesByKey = new ConcurrentHashMap<>();
    private final Map<String, Identifier> previewThumbnailCache = new ConcurrentHashMap<>();
    private long nextSeq = 1L;

    public Identifier getOrComposeSkin(CharacterAppearance appearance) {
        String key = appearance.cacheKey();
        Identifier existing = composedCache.get(key);
        if (existing != null) {
            return existing;
        }

        NativeImage skin = new NativeImage(64, 64, true);
        paintBaseSkin(skin, appearance);
        paintClothingLayer(skin, BASE_UNDERWEAR_TEX, null, false);

        // Layer order: Shoes -> Pants/Shorts -> T-Shirt -> Hoodie -> Jacket -> Accessories
        paintSelected(skin, appearance.getClothing(ClothingCategory.SHOES), ClothingCategory.SHOES);
        paintSelected(skin, appearance.getClothing(ClothingCategory.PANTS), ClothingCategory.PANTS);
        paintSelected(skin, appearance.getClothing(ClothingCategory.SHORTS), ClothingCategory.SHORTS);
        paintSelected(skin, appearance.getClothing(ClothingCategory.TSHIRTS), ClothingCategory.TSHIRTS);
        paintSelected(skin, appearance.getClothing(ClothingCategory.HOODIES), ClothingCategory.HOODIES);
        paintSelected(skin, appearance.getClothing(ClothingCategory.JACKETS), ClothingCategory.JACKETS);
        paintSelected(skin, appearance.getClothing(ClothingCategory.ACCESSORIES), ClothingCategory.ACCESSORIES);

        String pathName = "dynamic/char_skin_" + (nextSeq++);
        Identifier texId = Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, pathName);
        DynamicTexture dyn = new DynamicTexture(() -> pathName, skin);
        Minecraft.getInstance().getTextureManager().register(texId, dyn);

        if (composedCache.size() >= MAX_SKIN_CACHE) {
            String oldestKey = composedCache.keySet().iterator().next();
            Identifier oldId = composedCache.remove(oldestKey);
            DynamicTexture oldTex = texturesByKey.remove(oldestKey);
            if (oldId != null) Minecraft.getInstance().getTextureManager().release(oldId);
            if (oldTex != null) oldTex.close();
        }
        composedCache.put(key, texId);
        texturesByKey.put(key, dyn);
        return texId;
    }

    /**
     * Produces a crisp 24x24 preview icon texture for a specific garment & color variant in the editor grid.
     */
    public Identifier getGarmentThumbnail(ClothingDefinition def, ClothingColor color) {
        if (def.isNone() || def.textureAssetName() == null) {
            return null;
        }
        String key = def.id() + ":" + color.id();
        Identifier cached = previewThumbnailCache.get(key);
        if (cached != null) return cached;

        NativeImage template = loadTemplate(Identifier.fromNamespaceAndPath(
                RealityRPClientMod.MOD_ID, "textures/clothing/" + def.textureAssetName() + ".png"));
        if (template == null) return null;

        NativeImage thumb = new NativeImage(24, 24, true);
        int tintRgb = color.fabricRgb();
        switch (def.category()) {
            case TSHIRTS, HOODIES, JACKETS -> {
                // Composite torso + both sleeves in front view onto 24x24
                copyTintedBox(template, thumb, def.outerLayer() && def.category() == ClothingCategory.JACKETS ? 20 : 20,
                        def.outerLayer() && def.category() == ClothingCategory.JACKETS ? 36 : 20, 8, 12, 8, 5, tintRgb);
                copyTintedBox(template, thumb, def.outerLayer() && def.category() == ClothingCategory.JACKETS ? 44 : 44,
                        def.outerLayer() && def.category() == ClothingCategory.JACKETS ? 36 : 20, 4, 12, 4, 5, tintRgb);
                copyTintedBox(template, thumb, def.outerLayer() && def.category() == ClothingCategory.JACKETS ? 52 : 36,
                        52, 4, 12, 16, 5, tintRgb);
            }
            case PANTS, SHORTS -> {
                copyTintedBox(template, thumb, 4, 20, 4, 10, 7, 5, tintRgb);
                copyTintedBox(template, thumb, 20, 52, 4, 10, 12, 5, tintRgb);
            }
            case SHOES -> {
                copyTintedBox(template, thumb, 4, 28, 4, 4, 6, 12, tintRgb);
                copyTintedBox(template, thumb, 20, 60, 4, 4, 13, 12, tintRgb);
            }
            case ACCESSORIES -> {
                if ("baseball_cap".equals(def.id()) || "aviator_shades".equals(def.id())) {
                    copyTintedBox(template, thumb, 40, 8, 8, 8, 8, 8, tintRgb);
                } else if ("wristwatch".equals(def.id())) {
                    copyTintedBox(template, thumb, 52, 58, 4, 5, 10, 9, tintRgb);
                } else {
                    copyTintedBox(template, thumb, 20, 36, 8, 6, 8, 9, tintRgb);
                }
            }
        }

        String path = "dynamic/garment_thumb_" + def.id() + "_" + color.id();
        Identifier id = Identifier.fromNamespaceAndPath(RealityRPClientMod.MOD_ID, path);
        DynamicTexture dyn = new DynamicTexture(() -> path, thumb);
        Minecraft.getInstance().getTextureManager().register(id, dyn);
        previewThumbnailCache.put(key, id);
        return id;
    }

    private void paintSelected(NativeImage dst, CharacterAppearance.SelectedClothing selected, ClothingCategory cat) {
        if (selected == null || "none".equals(selected.id())) return;
        ClothingDefinition def = ClothingCatalog.find(cat, selected.id());
        if (def.isNone() || def.textureAssetName() == null) return;
        Identifier asset = Identifier.fromNamespaceAndPath(
                RealityRPClientMod.MOD_ID, "textures/clothing/" + def.textureAssetName() + ".png");
        paintClothingLayer(dst, asset, selected.color(), true);
    }

    private void paintClothingLayer(NativeImage dst, Identifier templateId, ClothingColor tintColor, boolean tintGrayscale) {
        NativeImage src = loadTemplate(templateId);
        if (src == null) return;

        int tintRgb = tintColor != null ? tintColor.fabricRgb() : 0xFFFFFF;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int argb = src.getPixel(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) continue;

                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;

                if (tintGrayscale && r == g && g == b) {
                    float shade = r / 255.0f;
                    r = Math.min(255, Math.round(((tintRgb >>> 16) & 0xFF) * shade));
                    g = Math.min(255, Math.round(((tintRgb >>> 8) & 0xFF) * shade));
                    b = Math.min(255, Math.round((tintRgb & 0xFF) * shade));
                }

                int out = (a << 24) | (r << 16) | (g << 8) | b;
                dst.setPixel(x, y, alphaBlend(dst.getPixel(x, y), out));
            }
        }
    }

    private void copyTintedBox(NativeImage src, NativeImage dst, int sx, int sy, int w, int h, int dx, int dy, int tintRgb) {
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                int argb = src.getPixel(sx + xx, sy + yy);
                int a = (argb >>> 24) & 0xFF;
                if (a == 0) continue;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                if (r == g && g == b) {
                    float shade = r / 255.0f;
                    r = Math.min(255, Math.round(((tintRgb >>> 16) & 0xFF) * shade));
                    g = Math.min(255, Math.round(((tintRgb >>> 8) & 0xFF) * shade));
                    b = Math.min(255, Math.round((tintRgb & 0xFF) * shade));
                }
                dst.setPixel(dx + xx, dy + yy, (a << 24) | (r << 16) | (g << 8) | b);
            }
        }
    }

    private NativeImage loadTemplate(Identifier id) {
        return templateCache.computeIfAbsent(id.toString(), k -> {
            try {
                Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(id);
                if (res.isEmpty()) return null;
                try (InputStream is = res.get().open()) {
                    return NativeImage.read(is);
                }
            } catch (Exception e) {
                RealityRPClientMod.LOGGER.warn("Failed reading clothing template {}: {}", id, e.getMessage());
                return null;
            }
        });
    }

    private static void paintBaseSkin(NativeImage img, CharacterAppearance app) {
        int baseRgb = skinRgb(app.skinTone());
        int shadowRgb = darken(baseRgb, 0.88f);
        int highlightRgb = brighten(baseRgb, 1.05f);

        // Head inner (top, bottom, right, front, left, back)
        fillBox(img, 8, 0, 8, 8, highlightRgb);
        fillBox(img, 16, 0, 8, 8, shadowRgb);
        fillBox(img, 0, 8, 32, 8, baseRgb);

        // Torso inner
        fillBox(img, 20, 16, 8, 4, highlightRgb);
        fillBox(img, 28, 16, 8, 4, shadowRgb);
        fillBox(img, 16, 20, 24, 12, baseRgb);
        // Subtle muscle/torso shading
        fillBox(img, 16, 20, 4, 12, shadowRgb);
        fillBox(img, 28, 20, 4, 12, shadowRgb);

        // Right arm & Left arm
        fillBox(img, 44, 16, 4, 4, highlightRgb);
        fillBox(img, 48, 16, 4, 4, shadowRgb);
        fillBox(img, 40, 20, 16, 12, baseRgb);
        fillBox(img, 36, 48, 4, 4, highlightRgb);
        fillBox(img, 40, 48, 4, 4, shadowRgb);
        fillBox(img, 32, 52, 16, 12, baseRgb);

        // Right leg & Left leg
        fillBox(img, 4, 16, 4, 4, highlightRgb);
        fillBox(img, 8, 16, 4, 4, shadowRgb);
        fillBox(img, 0, 20, 16, 12, baseRgb);
        fillBox(img, 20, 48, 4, 4, highlightRgb);
        fillBox(img, 24, 48, 4, 4, shadowRgb);
        fillBox(img, 16, 52, 16, 12, baseRgb);

        // Facial features on front face (8..15, 8..15)
        int eyeRgb = eyeRgb(app.eyeColor());
        // Sclera & iris
        setOpaque(img, 9, 12, 0xFFF8FAFC);
        setOpaque(img, 10, 12, eyeRgb);
        setOpaque(img, 13, 12, eyeRgb);
        setOpaque(img, 14, 12, 0xFFF8FAFC);
        // Subtle eyebrows & mouth
        int hairRgb = hairRgb(app.hairColor());
        int browRgb = darken(hairRgb, 0.85f);
        setOpaque(img, 9, 11, browRgb);
        setOpaque(img, 10, 11, browRgb);
        setOpaque(img, 13, 11, browRgb);
        setOpaque(img, 14, 11, browRgb);
        setOpaque(img, 11, 14, darken(baseRgb, 0.78f));
        setOpaque(img, 12, 14, darken(baseRgb, 0.78f));

        // Hair styles (inner + subtle 3D hair locks on hat layer? keep hat layer clean for caps/shades; paint rich inner hair + back/side hair!)
        paintHair(img, app.hairStyle(), hairRgb);
    }

    private static void paintHair(NativeImage img, String style, int hairRgb) {
        int hairDark = darken(hairRgb, 0.84f);
        // Crown & back & sides
        fillBox(img, 8, 0, 8, 8, hairRgb);
        fillBox(img, 24, 8, 8, 6, hairDark); // back
        fillBox(img, 0, 8, 8, 3, hairDark); // right
        fillBox(img, 16, 8, 8, 3, hairDark); // left
        fillBox(img, 8, 8, 8, 2, hairRgb); // forehead hairline

        switch (style) {
            case "short_fade" -> {
                setOpaque(img, 8, 10, hairDark);
                setOpaque(img, 15, 10, hairDark);
                setOpaque(img, 11, 10, hairRgb);
                setOpaque(img, 12, 10, hairRgb);
            }
            case "messy_crop" -> {
                fillBox(img, 8, 10, 8, 1, hairRgb);
                setOpaque(img, 9, 10, hairDark);
                setOpaque(img, 12, 10, hairDark);
                setOpaque(img, 14, 10, hairDark);
            }
            case "side_part" -> {
                fillBox(img, 8, 9, 5, 2, hairRgb);
                setOpaque(img, 13, 9, hairDark);
            }
            case "long_wavy" -> {
                fillBox(img, 0, 11, 4, 5, hairDark);
                fillBox(img, 20, 11, 4, 5, hairDark);
                fillBox(img, 24, 14, 8, 2, hairDark);
                fillBox(img, 20, 32, 8, 4, hairDark); // drapes onto upper back outer layer
            }
            case "bob_cut" -> {
                fillBox(img, 0, 10, 5, 5, hairDark);
                fillBox(img, 19, 10, 5, 5, hairDark);
                fillBox(img, 24, 14, 8, 2, hairRgb);
            }
            case "ponytail" -> {
                fillBox(img, 26, 13, 4, 3, hairRgb);
                fillBox(img, 34, 36, 4, 5, hairDark);
            }
            case "buzz_cut" -> {
                fillBox(img, 8, 8, 8, 1, hairDark);
                fillBox(img, 0, 8, 8, 2, hairDark);
                fillBox(img, 16, 8, 8, 2, hairDark);
            }
            default -> {}
        }
    }

    private static void fillBox(NativeImage img, int x, int y, int w, int h, int rgb) {
        int argb = 0xFF000000 | (rgb & 0xFFFFFF);
        for (int yy = y; yy < y + h; yy++) {
            for (int xx = x; xx < x + w; xx++) {
                img.setPixel(xx, yy, argb);
            }
        }
    }

    private static void setOpaque(NativeImage img, int x, int y, int rgb) {
        img.setPixel(x, y, 0xFF000000 | (rgb & 0xFFFFFF));
    }

    private static int alphaBlend(int dst, int src) {
        float sa = ((src >>> 24) & 0xFF) / 255.0f;
        if (sa >= 0.999f) return src;
        if (sa <= 0.001f) return dst;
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

    private static int skinRgb(String tone) {
        return switch (tone) {
            case "pale" -> 0xFFE8C8B8;
            case "fair" -> 0xFFF0C2A0;
            case "medium" -> 0xFFD9A074;
            case "olive" -> 0xFFC68F5E;
            case "tan" -> 0xFFB07549;
            case "brown" -> 0xFF845132;
            case "dark" -> 0xFF563420;
            default -> 0xFFD9A074;
        };
    }

    private static int hairRgb(String color) {
        return switch (color) {
            case "black" -> 0xFF1A1B20;
            case "dark_brown" -> 0xFF3E271A;
            case "chestnut" -> 0xFF6B3E26;
            case "blonde" -> 0xFFD8B262;
            case "auburn" -> 0xFF8C3B24;
            case "gray" -> 0xFF8A919C;
            case "white" -> 0xFFE8ECF2;
            default -> 0xFF3E271A;
        };
    }

    private static int eyeRgb(String color) {
        return switch (color) {
            case "brown" -> 0xFF4F311D;
            case "blue" -> 0xFF2B6CB0;
            case "green" -> 0xFF2F855A;
            case "hazel" -> 0xFF7B6B2E;
            case "gray" -> 0xFF64748B;
            case "amber" -> 0xFFB7791F;
            default -> 0xFF4F311D;
        };
    }

    private static int darken(int rgb, float factor) {
        int r = Math.max(0, Math.round(((rgb >>> 16) & 0xFF) * factor));
        int g = Math.max(0, Math.round(((rgb >>> 8) & 0xFF) * factor));
        int b = Math.max(0, Math.round((rgb & 0xFF) * factor));
        return (r << 16) | (g << 8) | b;
    }

    private static int brighten(int rgb, float factor) {
        int r = Math.min(255, Math.round(((rgb >>> 16) & 0xFF) * factor));
        int g = Math.min(255, Math.round(((rgb >>> 8) & 0xFF) * factor));
        int b = Math.min(255, Math.round((rgb & 0xFF) * factor));
        return (r << 16) | (g << 8) | b;
    }
}
