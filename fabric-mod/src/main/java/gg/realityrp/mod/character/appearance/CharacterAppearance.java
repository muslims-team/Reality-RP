package gg.realityrp.mod.character.appearance;

import com.google.gson.JsonObject;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class CharacterAppearance {

    public record SelectedClothing(String id, ClothingColor color) {
        public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", id);
            obj.addProperty("color", color.id());
            return obj;
        }
    }

    public static final List<String> MODEL_TYPES = List.of("classic", "slim");
    public static final List<String> SKIN_TONES = List.of("pale", "fair", "medium", "olive", "tan", "brown", "dark");
    public static final List<String> HAIR_STYLES = List.of("short_fade", "messy_crop", "side_part", "long_wavy", "bob_cut", "ponytail", "buzz_cut");
    public static final List<String> HAIR_COLORS = List.of("black", "dark_brown", "chestnut", "blonde", "auburn", "gray", "white");
    public static final List<String> EYE_COLORS = List.of("brown", "blue", "green", "hazel", "gray", "amber");

    private String modelType = "classic";
    private String skinTone = "medium";
    private String hairStyle = "short_fade";
    private String hairColor = "dark_brown";
    private String eyeColor = "brown";
    private final EnumMap<ClothingCategory, SelectedClothing> clothing = new EnumMap<>(ClothingCategory.class);

    public CharacterAppearance() {
        for (ClothingCategory cat : ClothingCategory.values()) {
            ClothingDefinition def = ClothingCatalog.itemsFor(cat).getFirst(); // "none" -> starts in modest underwear base!
            clothing.put(cat, new SelectedClothing(def.id(), def.defaultColor()));
        }
    }

    public CharacterAppearance copy() {
        CharacterAppearance c = new CharacterAppearance();
        c.modelType = this.modelType;
        c.skinTone = this.skinTone;
        c.hairStyle = this.hairStyle;
        c.hairColor = this.hairColor;
        c.eyeColor = this.eyeColor;
        for (Map.Entry<ClothingCategory, SelectedClothing> entry : this.clothing.entrySet()) {
            c.clothing.put(entry.getKey(), entry.getValue());
        }
        return c;
    }

    public String modelType() { return modelType; }
    public void setModelType(String modelType) { this.modelType = "slim".equalsIgnoreCase(modelType) ? "slim" : "classic"; }
    public boolean isSlim() { return "slim".equalsIgnoreCase(modelType); }

    public String skinTone() { return skinTone; }
    public void setSkinTone(String skinTone) { this.skinTone = normalizeOption(skinTone, SKIN_TONES, "medium"); }

    public String hairStyle() { return hairStyle; }
    public void setHairStyle(String hairStyle) { this.hairStyle = normalizeOption(hairStyle, HAIR_STYLES, "short_fade"); }

    public String hairColor() { return hairColor; }
    public void setHairColor(String hairColor) { this.hairColor = normalizeOption(hairColor, HAIR_COLORS, "dark_brown"); }

    public String eyeColor() { return eyeColor; }
    public void setEyeColor(String eyeColor) { this.eyeColor = normalizeOption(eyeColor, EYE_COLORS, "brown"); }

    public SelectedClothing getClothing(ClothingCategory category) {
        return clothing.getOrDefault(category, new SelectedClothing("none", ClothingColor.BLACK));
    }

    public void setClothing(ClothingCategory category, String itemId, ClothingColor color) {
        ClothingDefinition def = ClothingCatalog.find(category, itemId);
        ClothingColor resolvedColor = (color != null && def.supportsColor(color)) ? color : def.defaultColor();
        clothing.put(category, new SelectedClothing(def.id(), resolvedColor));

        // Keep pants & shorts mutually exclusive in the editor for a natural outfit
        if (!def.isNone()) {
            if (category == ClothingCategory.PANTS) {
                clothing.put(ClothingCategory.SHORTS, new SelectedClothing("none", ClothingColor.BLACK));
            } else if (category == ClothingCategory.SHORTS) {
                clothing.put(ClothingCategory.PANTS, new SelectedClothing("none", ClothingColor.BLACK));
            }
        }
    }

    public void setClothingColor(ClothingCategory category, ClothingColor color) {
        SelectedClothing current = getClothing(category);
        setClothing(category, current.id(), color);
    }

    public void randomize(Random rng) {
        this.modelType = MODEL_TYPES.get(rng.nextInt(MODEL_TYPES.size()));
        this.skinTone = SKIN_TONES.get(rng.nextInt(SKIN_TONES.size()));
        this.hairStyle = HAIR_STYLES.get(rng.nextInt(HAIR_STYLES.size()));
        this.hairColor = HAIR_COLORS.get(rng.nextInt(HAIR_COLORS.size()));
        this.eyeColor = EYE_COLORS.get(rng.nextInt(EYE_COLORS.size()));

        // Pick a coherent outfit (always select a T-shirt + pants/shorts + shoes, optional hoodie/jacket/accessory)
        pickRandomItem(ClothingCategory.TSHIRTS, rng, false);
        if (rng.nextBoolean()) {
            pickRandomItem(ClothingCategory.HOODIES, rng, true);
        } else {
            setClothing(ClothingCategory.HOODIES, "none", ClothingColor.BLACK);
        }
        if (rng.nextInt(3) == 0) {
            pickRandomItem(ClothingCategory.JACKETS, rng, true);
        } else {
            setClothing(ClothingCategory.JACKETS, "none", ClothingColor.BLACK);
        }
        if (rng.nextInt(4) == 0) {
            pickRandomItem(ClothingCategory.SHORTS, rng, false);
        } else {
            pickRandomItem(ClothingCategory.PANTS, rng, false);
        }
        pickRandomItem(ClothingCategory.SHOES, rng, false);
        if (rng.nextBoolean()) {
            pickRandomItem(ClothingCategory.ACCESSORIES, rng, true);
        } else {
            setClothing(ClothingCategory.ACCESSORIES, "none", ClothingColor.BLACK);
        }
    }

    private void pickRandomItem(ClothingCategory cat, Random rng, boolean allowNone) {
        List<ClothingDefinition> all = ClothingCatalog.itemsFor(cat);
        List<ClothingDefinition> pool = allowNone ? all : all.stream().filter(d -> !d.isNone()).toList();
        if (pool.isEmpty()) pool = all;
        ClothingDefinition picked = pool.get(rng.nextInt(pool.size()));
        ClothingColor color = picked.supportedColors().get(rng.nextInt(picked.supportedColors().size()));
        setClothing(cat, picked.id(), color);
    }

    public JsonObject appearanceToJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("modelType", modelType);
        obj.addProperty("skinTone", skinTone);
        obj.addProperty("hairStyle", hairStyle);
        obj.addProperty("hairColor", hairColor);
        obj.addProperty("eyeColor", eyeColor);
        return obj;
    }

    public JsonObject clothingToJson() {
        JsonObject obj = new JsonObject();
        for (ClothingCategory cat : ClothingCategory.values()) {
            obj.add(cat.jsonKey(), getClothing(cat).toJson());
        }
        return obj;
    }

    public static CharacterAppearance fromJson(JsonObject appearanceObj, JsonObject clothingObj) {
        CharacterAppearance app = new CharacterAppearance();
        if (appearanceObj != null) {
            app.setModelType(getStr(appearanceObj, "modelType", "classic"));
            app.setSkinTone(getStr(appearanceObj, "skinTone", "medium"));
            app.setHairStyle(getStr(appearanceObj, "hairStyle", "short_fade"));
            app.setHairColor(getStr(appearanceObj, "hairColor", "dark_brown"));
            app.setEyeColor(getStr(appearanceObj, "eyeColor", "brown"));
        }
        if (clothingObj != null) {
            for (ClothingCategory cat : ClothingCategory.values()) {
                if (clothingObj.has(cat.jsonKey()) && clothingObj.get(cat.jsonKey()).isJsonObject()) {
                    JsonObject itemObj = clothingObj.getAsJsonObject(cat.jsonKey());
                    String id = getStr(itemObj, "id", "none");
                    ClothingColor color = ClothingColor.fromId(getStr(itemObj, "color", "black"));
                    ClothingDefinition def = ClothingCatalog.find(cat, id);
                    ClothingColor resolved = def.supportsColor(color) ? color : def.defaultColor();
                    app.clothing.put(cat, new SelectedClothing(def.id(), resolved));
                }
            }
        }
        return app;
    }

    public String cacheKey() {
        StringBuilder sb = new StringBuilder();
        sb.append(modelType).append('|').append(skinTone).append('|').append(hairStyle)
                .append('|').append(hairColor).append('|').append(eyeColor);
        for (ClothingCategory cat : ClothingCategory.values()) {
            SelectedClothing sc = getClothing(cat);
            sb.append('|').append(cat.jsonKey()).append('=').append(sc.id()).append(':').append(sc.color().id());
        }
        return sb.toString();
    }

    public static String prettyLabel(String snakeCase) {
        if (snakeCase == null || snakeCase.isBlank()) return "";
        String[] parts = snakeCase.split("_");
        StringBuilder out = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return out.toString();
    }

    private static String normalizeOption(String raw, List<String> allowed, String fallback) {
        if (raw == null) return fallback;
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return allowed.contains(norm) ? norm : fallback;
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }
}
