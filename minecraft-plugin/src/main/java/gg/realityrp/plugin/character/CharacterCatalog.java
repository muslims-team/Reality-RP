package gg.realityrp.plugin.character;

import com.google.gson.JsonObject;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class CharacterCatalog {

    public static final int CENTER_SLOT_INDEX = 1;
    public static final int MIN_AGE = 18;
    public static final int MAX_AGE = 99;

    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-zÀ-ÖØ-öø-ÿ][A-Za-zÀ-ÖØ-öø-ÿ'-]{1,23}$");

    public static final List<String> NATIONALITIES = List.of(
            "Afghan", "Albanian", "Algerian", "American", "Argentine", "Australian", "Austrian",
            "Bangladeshi", "Belgian", "Bolivian", "Bosnian", "Brazilian", "British", "Bulgarian",
            "Cambodian", "Canadian", "Chilean", "Chinese", "Colombian", "Costa Rican", "Croatian",
            "Cuban", "Czech", "Danish", "Dominican", "Dutch", "Ecuadorian", "Egyptian", "Emirati",
            "Estonian", "Ethiopian", "Filipino", "Finnish", "French", "Georgian", "German", "Ghanaian",
            "Greek", "Guatemalan", "Honduran", "Hungarian", "Icelandic", "Indian", "Indonesian",
            "Iranian", "Iraqi", "Irish", "Israeli", "Italian", "Jamaican", "Japanese", "Jordanian",
            "Kazakh", "Kenyan", "Kuwaiti", "Latvian", "Lebanese", "Lithuanian", "Malaysian", "Mexican",
            "Moroccan", "Nepalese", "New Zealander", "Nigerian", "Norwegian", "Pakistani", "Panamanian",
            "Peruvian", "Polish", "Portuguese", "Puerto Rican", "Qatari", "Romanian", "Russian",
            "Saudi", "Scottish", "Serbian", "Singaporean", "Slovak", "Slovenian", "South African",
            "South Korean", "Spanish", "Sri Lankan", "Swedish", "Swiss", "Syrian", "Taiwanese",
            "Thai", "Tunisian", "Turkish", "Ukrainian", "Uruguayan", "Venezuelan", "Vietnamese", "Welsh"
    );

    private static final Map<String, String> NATIONALITY_CANONICAL = buildNationalityMap();

    private static final Map<Integer, Integer> DAYS_IN_MONTH = Map.ofEntries(
            Map.entry(1, 31),
            Map.entry(2, 29),
            Map.entry(3, 31),
            Map.entry(4, 30),
            Map.entry(5, 31),
            Map.entry(6, 30),
            Map.entry(7, 31),
            Map.entry(8, 31),
            Map.entry(9, 30),
            Map.entry(10, 31),
            Map.entry(11, 30),
            Map.entry(12, 31)
    );

    private static final Set<String> SKIN_TONES = Set.of("pale", "fair", "medium", "olive", "tan", "brown", "dark");
    private static final Set<String> HAIR_STYLES = Set.of("short_fade", "messy_crop", "side_part", "long_wavy", "bob_cut", "ponytail", "buzz_cut");
    private static final Set<String> HAIR_COLORS = Set.of("black", "dark_brown", "chestnut", "blonde", "auburn", "gray", "white");
    private static final Set<String> EYE_COLORS = Set.of("brown", "blue", "green", "hazel", "gray", "amber");

    private static final Map<String, Map<String, Set<String>>> CLOTHING_RULES = Map.of(
            "tshirt", Map.of(
                    "none", Set.of("black", "red", "blue", "white", "gray"),
                    "classic_tee", Set.of("black", "red", "blue", "white", "gray"),
                    "vneck_stripe", Set.of("black", "red", "blue", "white", "gray"),
                    "pocket_crew", Set.of("black", "red", "blue", "white", "gray")
            ),
            "hoodie", Map.of(
                    "none", Set.of("black", "red", "blue", "white", "gray"),
                    "pullover_hoodie", Set.of("black", "red", "blue", "white", "gray"),
                    "zip_hoodie", Set.of("black", "red", "blue", "white", "gray")
            ),
            "jacket", Map.of(
                    "none", Set.of("black", "red", "blue", "white", "gray", "brown", "navy"),
                    "bomber_jacket", Set.of("black", "red", "blue", "white", "gray", "navy"),
                    "denim_jacket", Set.of("blue", "black", "gray", "navy", "white"),
                    "leather_jacket", Set.of("black", "brown", "red", "gray")
            ),
            "pants", Map.of(
                    "none", Set.of("black", "blue", "gray", "navy", "khaki", "white"),
                    "slim_jeans", Set.of("blue", "black", "gray", "navy", "white"),
                    "cargo_pants", Set.of("black", "gray", "khaki", "navy"),
                    "chinos", Set.of("khaki", "black", "navy", "gray", "white")
            ),
            "shorts", Map.of(
                    "none", Set.of("black", "red", "blue", "white", "gray", "khaki"),
                    "athletic_shorts", Set.of("black", "red", "blue", "white", "gray"),
                    "chino_shorts", Set.of("khaki", "black", "navy", "gray", "white")
            ),
            "shoes", Map.of(
                    "none", Set.of("black", "red", "blue", "white", "gray", "brown"),
                    "street_sneakers", Set.of("white", "black", "red", "blue", "gray"),
                    "combat_boots", Set.of("black", "brown", "gray"),
                    "running_shoes", Set.of("blue", "red", "black", "white", "gray")
            ),
            "accessories", Map.of(
                    "none", Set.of("black", "red", "blue", "white", "gray", "gold", "silver"),
                    "baseball_cap", Set.of("black", "red", "blue", "white", "gray"),
                    "aviator_shades", Set.of("black", "gold", "silver", "blue"),
                    "wristwatch", Set.of("silver", "gold", "black", "gray"),
                    "gold_chain", Set.of("gold", "silver")
            )
    );

    public record ValidationResult(boolean valid, String errorMessage, JsonObject normalizedPayload) {}

    private CharacterCatalog() {}

    private static Map<String, String> buildNationalityMap() {
        var map = new java.util.HashMap<String, String>();
        for (String nat : NATIONALITIES) {
            map.put(nat.toLowerCase(Locale.ROOT), nat);
        }
        return Map.copyOf(map);
    }

    public static ValidationResult validateCreateRequest(JsonObject raw) {
        if (raw == null) {
            return new ValidationResult(false, "Missing character creation payload.", null);
        }

        int slotIndex = raw.has("slotIndex") && raw.get("slotIndex").isJsonPrimitive()
                ? raw.get("slotIndex").getAsInt()
                : -1;
        if (slotIndex != CENTER_SLOT_INDEX) {
            return new ValidationResult(false, "This character slot is permanently locked.", null);
        }

        String firstName = validateName(getString(raw, "firstName"), "First name");
        if (firstName == null) {
            return new ValidationResult(false, "First name must be 2-24 letters (hyphens/apostrophes allowed).", null);
        }

        String lastName = validateName(getString(raw, "lastName"), "Last name");
        if (lastName == null) {
            return new ValidationResult(false, "Last name must be 2-24 letters (hyphens/apostrophes allowed).", null);
        }

        if (!raw.has("age") || !raw.get("age").isJsonPrimitive()) {
            return new ValidationResult(false, "Age is required.", null);
        }
        int age;
        try {
            age = raw.get("age").getAsInt();
        } catch (Exception e) {
            return new ValidationResult(false, "Age must be a whole number.", null);
        }
        if (age < MIN_AGE || age > MAX_AGE) {
            return new ValidationResult(false, "Age must be between " + MIN_AGE + " and " + MAX_AGE + ".", null);
        }

        String genderRaw = getString(raw, "gender");
        String gender = genderRaw == null ? "" : genderRaw.trim().toLowerCase(Locale.ROOT);
        if (!"male".equals(gender) && !"female".equals(gender)) {
            return new ValidationResult(false, "Gender must be Male or Female.", null);
        }

        String natRaw = getString(raw, "nationality");
        String nationality = natRaw == null ? null : NATIONALITY_CANONICAL.get(natRaw.trim().toLowerCase(Locale.ROOT));
        if (nationality == null) {
            return new ValidationResult(false, "Please select a valid nationality.", null);
        }

        int birthMonth;
        int birthDay;
        try {
            birthMonth = raw.get("birthMonth").getAsInt();
            birthDay = raw.get("birthDay").getAsInt();
        } catch (Exception e) {
            return new ValidationResult(false, "Birth month and day are required.", null);
        }
        Integer maxDay = DAYS_IN_MONTH.get(birthMonth);
        if (maxDay == null || birthDay < 1 || birthDay > maxDay) {
            return new ValidationResult(false, "Invalid birth month or day.", null);
        }

        JsonObject appearanceIn = raw.has("appearance") && raw.get("appearance").isJsonObject()
                ? raw.getAsJsonObject("appearance")
                : new JsonObject();
        JsonObject appearanceOut = validateAppearance(appearanceIn);
        if (appearanceOut == null) {
            return new ValidationResult(false, "Invalid appearance configuration.", null);
        }

        JsonObject clothingIn = raw.has("clothing") && raw.get("clothing").isJsonObject()
                ? raw.getAsJsonObject("clothing")
                : new JsonObject();
        JsonObject clothingOut = validateClothing(clothingIn);
        if (clothingOut == null) {
            return new ValidationResult(false, "Invalid clothing or color selection.", null);
        }

        JsonObject out = new JsonObject();
        out.addProperty("slotIndex", CENTER_SLOT_INDEX);
        out.addProperty("firstName", firstName);
        out.addProperty("lastName", lastName);
        out.addProperty("age", age);
        out.addProperty("gender", gender);
        out.addProperty("nationality", nationality);
        out.addProperty("birthMonth", birthMonth);
        out.addProperty("birthDay", birthDay);
        out.add("appearance", appearanceOut);
        out.add("clothing", clothingOut);
        return new ValidationResult(true, null, out);
    }

    private static JsonObject validateAppearance(JsonObject in) {
        String modelType = getStringOrDefault(in, "modelType", "classic").toLowerCase(Locale.ROOT);
        if (!"classic".equals(modelType) && !"slim".equals(modelType)) {
            return null;
        }
        String skinTone = getStringOrDefault(in, "skinTone", "medium").toLowerCase(Locale.ROOT);
        String hairStyle = getStringOrDefault(in, "hairStyle", "short_fade").toLowerCase(Locale.ROOT);
        String hairColor = getStringOrDefault(in, "hairColor", "dark_brown").toLowerCase(Locale.ROOT);
        String eyeColor = getStringOrDefault(in, "eyeColor", "brown").toLowerCase(Locale.ROOT);

        if (!SKIN_TONES.contains(skinTone)
                || !HAIR_STYLES.contains(hairStyle)
                || !HAIR_COLORS.contains(hairColor)
                || !EYE_COLORS.contains(eyeColor)) {
            return null;
        }

        JsonObject out = new JsonObject();
        out.addProperty("modelType", modelType);
        out.addProperty("skinTone", skinTone);
        out.addProperty("hairStyle", hairStyle);
        out.addProperty("hairColor", hairColor);
        out.addProperty("eyeColor", eyeColor);
        return out;
    }

    private static JsonObject validateClothing(JsonObject in) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, Map<String, Set<String>>> catEntry : CLOTHING_RULES.entrySet()) {
            String cat = catEntry.getKey();
            Map<String, Set<String>> allowedItems = catEntry.getValue();

            JsonObject itemIn = in.has(cat) && in.get(cat).isJsonObject()
                    ? in.getAsJsonObject(cat)
                    : null;

            String itemId = itemIn != null ? getStringOrDefault(itemIn, "id", "none").toLowerCase(Locale.ROOT) : "none";
            Set<String> allowedColors = allowedItems.get(itemId);
            if (allowedColors == null) {
                return null;
            }
            String defaultColor = allowedColors.contains("black") ? "black" : allowedColors.iterator().next();
            String color = itemIn != null ? getStringOrDefault(itemIn, "color", defaultColor).toLowerCase(Locale.ROOT) : defaultColor;
            if (!allowedColors.contains(color)) {
                return null;
            }

            JsonObject itemOut = new JsonObject();
            itemOut.addProperty("id", itemId);
            itemOut.addProperty("color", color);
            out.add(cat, itemOut);
        }
        return out;
    }

    private static String validateName(String raw, String field) {
        if (raw == null) return null;
        String clean = raw.trim().replaceAll("\\s+", " ");
        if (clean.length() < 2 || clean.length() > 24 || !NAME_PATTERN.matcher(clean).matches()) {
            return null;
        }
        return Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return null;
        return obj.get(key).getAsString();
    }

    private static String getStringOrDefault(JsonObject obj, String key, String def) {
        String val = getString(obj, key);
        return (val == null || val.isBlank()) ? def : val.trim();
    }
}
