package gg.realityrp.mod.character.appearance;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ClothingCatalog {

    private static final List<ClothingColor> FIVE_CORE_COLORS = List.of(
            ClothingColor.BLACK,
            ClothingColor.RED,
            ClothingColor.BLUE,
            ClothingColor.WHITE,
            ClothingColor.GRAY
    );

    private static final Map<ClothingCategory, List<ClothingDefinition>> ITEMS_BY_CATEGORY = new EnumMap<>(ClothingCategory.class);

    static {
        for (ClothingCategory cat : ClothingCategory.values()) {
            ITEMS_BY_CATEGORY.put(cat, new ArrayList<>());
        }

        // 1. T-Shirts: 3 distinct designs x 5 colors (Black, Red, Blue, White, Gray) = 15 variants
        register(new ClothingDefinition("none", ClothingCategory.TSHIRTS, "None", "Show base outfit", null, FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("classic_tee", ClothingCategory.TSHIRTS, "Classic Crew Tee", "Clean crew neck fit", "tshirt_classic_tee", FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("vneck_stripe", ClothingCategory.TSHIRTS, "V-Neck Stripe Tee", "Contrast trim & stripe", "tshirt_vneck_stripe", FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("pocket_crew", ClothingCategory.TSHIRTS, "Pocket Work Tee", "Stitched chest pocket", "tshirt_pocket_crew", FIVE_CORE_COLORS, false));

        // 2. Hoodies
        register(new ClothingDefinition("none", ClothingCategory.HOODIES, "None", "No hoodie", null, FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("pullover_hoodie", ClothingCategory.HOODIES, "Pullover Hoodie", "Kangaroo pocket & hood", "hoodie_pullover_hoodie", FIVE_CORE_COLORS, true));
        register(new ClothingDefinition("zip_hoodie", ClothingCategory.HOODIES, "Zip-Up Hoodie", "Metallic front zipper", "hoodie_zip_hoodie", FIVE_CORE_COLORS, true));

        // 3. Jackets
        register(new ClothingDefinition("none", ClothingCategory.JACKETS, "None", "No jacket", null, FIVE_CORE_COLORS, true));
        register(new ClothingDefinition("bomber_jacket", ClothingCategory.JACKETS, "Bomber Jacket", "Ribbed cuffs & zip", "jacket_bomber_jacket",
                List.of(ClothingColor.BLACK, ClothingColor.RED, ClothingColor.BLUE, ClothingColor.WHITE, ClothingColor.GRAY, ClothingColor.NAVY), true));
        register(new ClothingDefinition("denim_jacket", ClothingCategory.JACKETS, "Denim Jacket", "Classic buttoned denim", "jacket_denim_jacket",
                List.of(ClothingColor.BLUE, ClothingColor.BLACK, ClothingColor.GRAY, ClothingColor.NAVY, ClothingColor.WHITE), true));
        register(new ClothingDefinition("leather_jacket", ClothingCategory.JACKETS, "Leather Biker", "Asymmetric lapels", "jacket_leather_jacket",
                List.of(ClothingColor.BLACK, ClothingColor.BROWN, ClothingColor.RED, ClothingColor.GRAY), true));

        // 4. Pants
        register(new ClothingDefinition("none", ClothingCategory.PANTS, "None", "Base boxer shorts", null, FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("slim_jeans", ClothingCategory.PANTS, "Slim Jeans", "Tailored everyday denim", "pants_slim_jeans",
                List.of(ClothingColor.BLUE, ClothingColor.BLACK, ClothingColor.GRAY, ClothingColor.NAVY, ClothingColor.WHITE), false));
        register(new ClothingDefinition("cargo_pants", ClothingCategory.PANTS, "Cargo Pants", "3D utility side pockets", "pants_cargo_pants",
                List.of(ClothingColor.BLACK, ClothingColor.GRAY, ClothingColor.KHAKI, ClothingColor.NAVY), true));
        register(new ClothingDefinition("chinos", ClothingCategory.PANTS, "Smart Chinos", "Pressed straight cut", "pants_chinos",
                List.of(ClothingColor.KHAKI, ClothingColor.BLACK, ClothingColor.NAVY, ClothingColor.GRAY, ClothingColor.WHITE), false));

        // 5. Shorts
        register(new ClothingDefinition("none", ClothingCategory.SHORTS, "None", "No shorts", null, FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("athletic_shorts", ClothingCategory.SHORTS, "Athletic Shorts", "Sporty side stripe", "shorts_athletic_shorts", FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("chino_shorts", ClothingCategory.SHORTS, "Chino Shorts", "Hemmed summer cut", "shorts_chino_shorts",
                List.of(ClothingColor.KHAKI, ClothingColor.BLACK, ClothingColor.NAVY, ClothingColor.GRAY, ClothingColor.WHITE), false));

        // 6. Shoes
        register(new ClothingDefinition("none", ClothingCategory.SHOES, "Barefoot", "No footwear", null, FIVE_CORE_COLORS, false));
        register(new ClothingDefinition("street_sneakers", ClothingCategory.SHOES, "Street Sneakers", "Clean white rubber sole", "shoes_street_sneakers",
                List.of(ClothingColor.WHITE, ClothingColor.BLACK, ClothingColor.RED, ClothingColor.BLUE, ClothingColor.GRAY), true));
        register(new ClothingDefinition("combat_boots", ClothingCategory.SHOES, "Combat Boots", "Heavy lugged tread", "shoes_combat_boots",
                List.of(ClothingColor.BLACK, ClothingColor.BROWN, ClothingColor.GRAY), true));
        register(new ClothingDefinition("running_shoes", ClothingCategory.SHOES, "Running Shoes", "Sculpted sport sole", "shoes_running_shoes",
                List.of(ClothingColor.BLUE, ClothingColor.RED, ClothingColor.BLACK, ClothingColor.WHITE, ClothingColor.GRAY), true));

        // 7. Accessories
        register(new ClothingDefinition("none", ClothingCategory.ACCESSORIES, "None", "No accessory", null, FIVE_CORE_COLORS, true));
        register(new ClothingDefinition("baseball_cap", ClothingCategory.ACCESSORIES, "Baseball Cap", "Curved front brim", "acc_baseball_cap", FIVE_CORE_COLORS, true));
        register(new ClothingDefinition("aviator_shades", ClothingCategory.ACCESSORIES, "Aviator Shades", "Tinted metal frame", "acc_aviator_shades",
                List.of(ClothingColor.BLACK, ClothingColor.GOLD, ClothingColor.SILVER, ClothingColor.BLUE), true));
        register(new ClothingDefinition("wristwatch", ClothingCategory.ACCESSORIES, "Wristwatch", "Left wrist timepiece", "acc_wristwatch",
                List.of(ClothingColor.SILVER, ClothingColor.GOLD, ClothingColor.BLACK, ClothingColor.GRAY), true));
        register(new ClothingDefinition("gold_chain", ClothingCategory.ACCESSORIES, "Neck Chain", "Chest chain pendant", "acc_gold_chain",
                List.of(ClothingColor.GOLD, ClothingColor.SILVER), true));
    }

    private ClothingCatalog() {}

    public static void register(ClothingDefinition definition) {
        ITEMS_BY_CATEGORY.get(definition.category()).add(definition);
    }

    public static List<ClothingDefinition> itemsFor(ClothingCategory category) {
        return List.copyOf(ITEMS_BY_CATEGORY.get(category));
    }

    public static ClothingDefinition find(ClothingCategory category, String id) {
        if (id == null) return ITEMS_BY_CATEGORY.get(category).getFirst();
        String norm = id.trim().toLowerCase(Locale.ROOT);
        for (ClothingDefinition def : ITEMS_BY_CATEGORY.get(category)) {
            if (def.id().equals(norm)) return def;
        }
        return ITEMS_BY_CATEGORY.get(category).getFirst();
    }
}
