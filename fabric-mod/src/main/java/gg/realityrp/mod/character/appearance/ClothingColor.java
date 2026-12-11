package gg.realityrp.mod.character.appearance;

import java.util.Locale;

public enum ClothingColor {
    BLACK("black", "Black", 0xFF23262E, 0xFF181A20),
    RED("red", "Red", 0xFFC82D3B, 0xFFDC2626),
    BLUE("blue", "Blue", 0xFF2A62C9, 0xFF2563EB),
    WHITE("white", "White", 0xFFF1F5F9, 0xFFE2E8F0),
    GRAY("gray", "Gray", 0xFF7B8494, 0xFF64748B),
    NAVY("navy", "Navy", 0xFF1E3256, 0xFF1E3A8A),
    KHAKI("khaki", "Khaki", 0xFFB8A37E, 0xFFC2B280),
    BROWN("brown", "Brown", 0xFF6E4730, 0xFF78350F),
    GOLD("gold", "Gold", 0xFFE2B33C, 0xFFF59E0B),
    SILVER("silver", "Silver", 0xFFC2CBD6, 0xFF94A3B8);

    private final String id;
    private final String displayName;
    private final int fabricRgb;
    private final int swatchArgb;

    ClothingColor(String id, String displayName, int fabricRgb, int swatchArgb) {
        this.id = id;
        this.displayName = displayName;
        this.fabricRgb = fabricRgb;
        this.swatchArgb = swatchArgb;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public int fabricRgb() { return fabricRgb; }
    public int swatchArgb() { return swatchArgb; }

    public static ClothingColor fromId(String id) {
        if (id == null) return BLACK;
        String norm = id.trim().toLowerCase(Locale.ROOT);
        for (ClothingColor c : values()) {
            if (c.id.equals(norm)) return c;
        }
        return BLACK;
    }
}
