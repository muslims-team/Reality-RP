package gg.realityrp.mod.character.appearance;

public enum ClothingCategory {
    TSHIRTS("tshirt", "T-Shirts", "Base upper-body shirts"),
    HOODIES("hoodie", "Hoodies", "Pullover & zip-up hoodies"),
    JACKETS("jacket", "Jackets", "Outerwear & layered coats"),
    PANTS("pants", "Pants", "Full-length trousers & jeans"),
    SHORTS("shorts", "Shorts", "Casual & athletic shorts"),
    SHOES("shoes", "Shoes", "Sneakers, boots & runners"),
    ACCESSORIES("accessories", "Accessories", "Caps, shades, watches & chains");

    private final String jsonKey;
    private final String displayName;
    private final String description;

    ClothingCategory(String jsonKey, String displayName, String description) {
        this.jsonKey = jsonKey;
        this.displayName = displayName;
        this.description = description;
    }

    public String jsonKey() { return jsonKey; }
    public String displayName() { return displayName; }
    public String description() { return description; }
}
