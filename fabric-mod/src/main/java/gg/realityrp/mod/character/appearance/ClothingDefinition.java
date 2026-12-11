package gg.realityrp.mod.character.appearance;

import java.util.List;

public record ClothingDefinition(
        String id,
        ClothingCategory category,
        String displayName,
        String subtitle,
        String textureAssetName,
        List<ClothingColor> supportedColors,
        boolean outerLayer
) {
    public boolean isNone() {
        return "none".equals(id);
    }

    public ClothingColor defaultColor() {
        return supportedColors.isEmpty() ? ClothingColor.BLACK : supportedColors.getFirst();
    }

    public boolean supportsColor(ClothingColor color) {
        return supportedColors.contains(color);
    }
}
