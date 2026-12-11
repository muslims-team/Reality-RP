package gg.realityrp.mod.character.ui;

import gg.realityrp.mod.character.CharacterClientManager;
import gg.realityrp.mod.character.CharacterModels.CharacterCreationDraft;
import gg.realityrp.mod.character.appearance.CharacterAppearance;
import gg.realityrp.mod.character.appearance.CharacterAppearance.SelectedClothing;
import gg.realityrp.mod.character.appearance.CharacterPreviewRenderer;
import gg.realityrp.mod.character.appearance.ClothingCatalog;
import gg.realityrp.mod.character.appearance.ClothingCategory;
import gg.realityrp.mod.character.appearance.ClothingColor;
import gg.realityrp.mod.character.appearance.ClothingDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Random;

public final class CharacterAppearanceScreen extends CharacterScreenBase {

    private final CharacterCreationDraft draft;
    private final Random rng = new Random();

    private boolean bodyTabActive = false;
    private ClothingCategory activeCategory = ClothingCategory.TSHIRTS;

    private float previewYaw = -18.0f;
    private float previewPitch = 0.0f;
    private boolean autoSpin = false;
    private boolean draggingPreview = false;
    private double lastMouseX;
    private double lastMouseY;

    private int leftPanelX;
    private int leftPanelY;
    private int leftPanelW;
    private int leftPanelH;

    private int rightPanelX;
    private int rightPanelY;
    private int rightPanelW;
    private int rightPanelH;

    private int gridX;
    private int gridY;
    private int gridW;
    private int colorRowY;

    public CharacterAppearanceScreen(CharacterClientManager manager, CharacterCreationDraft draft) {
        super(manager, Component.literal("RealityRP — Appearance Editor"));
        this.draft = draft;
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();

        // Preview quick camera controls inside bottom of Left panel
        int camBtnY = leftPanelY + leftPanelH - 26;
        int camBtnGap = 4;
        int camBtnW = Math.max(36, (leftPanelW - 20 - camBtnGap * 3) / 4);
        int camStartX = leftPanelX + 10;
        addRenderableWidget(Button.builder(Component.literal("Front"), b -> { autoSpin = false; previewYaw = 0.0f; previewPitch = 0.0f; })
                .bounds(camStartX, camBtnY, camBtnW, 18).build());
        addRenderableWidget(Button.builder(Component.literal("3/4"), b -> { autoSpin = false; previewYaw = -22.0f; previewPitch = 0.0f; })
                .bounds(camStartX + (camBtnW + camBtnGap), camBtnY, camBtnW, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> { autoSpin = false; previewYaw = 180.0f; previewPitch = 0.0f; })
                .bounds(camStartX + (camBtnW + camBtnGap) * 2, camBtnY, camBtnW, 18).build());
        addRenderableWidget(Button.builder(Component.literal(autoSpin ? "Spin:ON" : "Spin"), b -> {
            autoSpin = !autoSpin;
            rebuildWidgets();
        }).bounds(camStartX + (camBtnW + camBtnGap) * 3, camBtnY, camBtnW, 18).build());

        // Right panel top category tabs: Body + 7 Clothing Categories (2 clean rows of 4)
        int tabGap = 4;
        int tabW = (rightPanelW - 20 - tabGap * 3) / 4;
        int tabStartX = rightPanelX + 10;
        int tabRow1Y = rightPanelY + 26;
        int tabRow2Y = tabRow1Y + 21;

        addRenderableWidget(Button.builder(Component.literal(tabLabel("Body", bodyTabActive)), b -> {
            bodyTabActive = true;
            rebuildWidgets();
        }).bounds(tabStartX, tabRow1Y, tabW, 18).build());

        ClothingCategory[] cats = ClothingCategory.values();
        for (int i = 0; i < cats.length; i++) {
            ClothingCategory cat = cats[i];
            int idx = i + 1;
            int col = idx % 4;
            int row = idx / 4;
            int bx = tabStartX + col * (tabW + tabGap);
            int by = row == 0 ? tabRow1Y : tabRow2Y;
            boolean active = !bodyTabActive && activeCategory == cat;
            addRenderableWidget(Button.builder(Component.literal(tabLabel(cat.displayName(), active)), b -> {
                bodyTabActive = false;
                activeCategory = cat;
                rebuildWidgets();
            }).bounds(bx, by, tabW, 18).build());
        }

        if (bodyTabActive) {
            buildBodyTraitButtons(rightPanelX + 12, tabRow2Y + 28, rightPanelW - 24);
        }

        // Bottom global action buttons: Back | Randomize | Continue
        int footerY = Math.max(leftPanelY + leftPanelH + 8, this.height - 30);
        int totalFooterW = Math.min(460, this.width - 32);
        int fStartX = (this.width - totalFooterW) / 2;
        int fGap = 10;
        int fBtnW = (totalFooterW - fGap * 2) / 3;

        addRenderableWidget(Button.builder(Component.literal("<- Back"), b ->
                Minecraft.getInstance().setScreen(new CharacterCreationIdentityScreen(manager, draft)))
                .bounds(fStartX, footerY, fBtnW, 22).build());

        addRenderableWidget(Button.builder(Component.literal("Randomize"), b -> {
            draft.appearance.randomize(rng);
            if (bodyTabActive) rebuildWidgets();
        }).bounds(fStartX + fBtnW + fGap, footerY, fBtnW, 22).build());

        addRenderableWidget(Button.builder(Component.literal("Continue ->"), b ->
                Minecraft.getInstance().setScreen(new CharacterConfirmationScreen(manager, draft)))
                .bounds(fStartX + (fBtnW + fGap) * 2, footerY, fBtnW, 22).build());
    }

    private void buildBodyTraitButtons(int x, int y, int w) {
        int stepW = 24;
        int rowH = 18;
        int gap = 6;
        int labelW = w - stepW * 2 - 8;

        addCycleRow(x, y, stepW, labelW, rowH,
                "Body Model: " + ("slim".equals(draft.appearance.modelType()) ? "Slim" : "Classic"),
                () -> draft.appearance.setModelType("slim".equals(draft.appearance.modelType()) ? "classic" : "slim"),
                () -> draft.appearance.setModelType("slim".equals(draft.appearance.modelType()) ? "classic" : "slim"));

        addCycleRow(x, y + (rowH + gap), stepW, labelW, rowH,
                "Skin Tone: " + CharacterAppearance.prettyLabel(draft.appearance.skinTone()),
                () -> cycleSkinTone(-1), () -> cycleSkinTone(1));

        addCycleRow(x, y + (rowH + gap) * 2, stepW, labelW, rowH,
                "Hair Style: " + CharacterAppearance.prettyLabel(draft.appearance.hairStyle()),
                () -> cycleHairStyle(-1), () -> cycleHairStyle(1));

        addCycleRow(x, y + (rowH + gap) * 3, stepW, labelW, rowH,
                "Hair Color: " + CharacterAppearance.prettyLabel(draft.appearance.hairColor()),
                () -> cycleHairColor(-1), () -> cycleHairColor(1));

        addCycleRow(x, y + (rowH + gap) * 4, stepW, labelW, rowH,
                "Eye Color: " + CharacterAppearance.prettyLabel(draft.appearance.eyeColor()),
                () -> cycleEyeColor(-1), () -> cycleEyeColor(1));
    }

    private void addCycleRow(int x, int y, int stepW, int midW, int h, String label, Runnable prev, Runnable next) {
        addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            prev.run();
            rebuildWidgets();
        }).bounds(x, y, stepW, h).build());
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            next.run();
            rebuildWidgets();
        }).bounds(x + stepW + 4, y, midW, h).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            next.run();
            rebuildWidgets();
        }).bounds(x + stepW + 4 + midW + 4, y, stepW, h).build());
    }

    private void cycleSkinTone(int delta) {
        draft.appearance.setSkinTone(cycleList(CharacterAppearance.SKIN_TONES, draft.appearance.skinTone(), delta));
    }

    private void cycleHairStyle(int delta) {
        draft.appearance.setHairStyle(cycleList(CharacterAppearance.HAIR_STYLES, draft.appearance.hairStyle(), delta));
    }

    private void cycleHairColor(int delta) {
        draft.appearance.setHairColor(cycleList(CharacterAppearance.HAIR_COLORS, draft.appearance.hairColor(), delta));
    }

    private void cycleEyeColor(int delta) {
        draft.appearance.setEyeColor(cycleList(CharacterAppearance.EYE_COLORS, draft.appearance.eyeColor(), delta));
    }

    private static String cycleList(List<String> list, String current, int delta) {
        int idx = Math.max(0, list.indexOf(current));
        return list.get((idx + delta + list.size()) % list.size());
    }

    private void computeLayout() {
        int margin = Math.max(12, Math.min(24, this.width / 36));
        int topY = Math.max(52, Math.min(62, this.height / 7));
        int bottomReserve = 38;
        int availH = Math.max(175, this.height - topY - bottomReserve);
        int availW = Math.max(380, this.width - margin * 2);
        int panelGap = 12;

        this.leftPanelW = Math.max(152, Math.min(240, (availW * 38) / 100));
        this.rightPanelW = availW - leftPanelW - panelGap;
        this.leftPanelX = margin;
        this.leftPanelY = topY;
        this.leftPanelH = availH;

        this.rightPanelX = leftPanelX + leftPanelW + panelGap;
        this.rightPanelY = topY;
        this.rightPanelH = availH;

        this.gridX = rightPanelX + 12;
        this.gridY = rightPanelY + 72;
        this.gridW = rightPanelW - 24;
        this.colorRowY = rightPanelY + rightPanelH - 42;
    }

    private static String tabLabel(String name, boolean active) {
        return active ? "[" + name + "]" : name;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeLayout();
        if (autoSpin && !draggingPreview) {
            previewYaw = (previewYaw + delta * 1.4f) % 360.0f;
        }

        renderTopLogoHeader(graphics, this.width / 2, 6, 160, 22, null);
        renderStepBar(graphics, this.width / 2, Math.max(26, leftPanelY - 22), 2);

        // LEFT: 3D Character Preview Panel
        drawGlassCard(graphics, leftPanelX, leftPanelY, leftPanelW, leftPanelH, 0xDF0A111D, 0xFF283A52, 0xFF38BDF8);
        graphics.centeredText(this.font, draft.firstName + " " + draft.lastName,
                leftPanelX + leftPanelW / 2, leftPanelY + 10, 0xFFFFFFFF);
        graphics.centeredText(this.font, "Drag character to rotate 360 deg",
                leftPanelX + leftPanelW / 2, leftPanelY + 21, 0xFF64748B);

        int previewBoxX = leftPanelX + 10;
        int previewBoxY = leftPanelY + 34;
        int previewBoxW = leftPanelW - 20;
        int previewBoxH = Math.max(88, leftPanelH - 66);
        graphics.fillGradient(previewBoxX, previewBoxY, previewBoxX + previewBoxW, previewBoxY + previewBoxH,
                0xC8070C16, 0xE60F1D32);
        graphics.outline(previewBoxX, previewBoxY, previewBoxW, previewBoxH, 0xFF1F324D);

        int modelScale = Math.max(30, Math.min(58, (previewBoxH - 18) / 2));
        CharacterPreviewRenderer.renderPreview(
                graphics,
                manager.skinComposer(),
                draft.appearance,
                previewBoxX + 2,
                previewBoxY + 2,
                previewBoxX + previewBoxW - 2,
                previewBoxY + previewBoxH - 2,
                modelScale,
                previewYaw,
                previewPitch
        );

        // RIGHT: Clothing / Appearance Customization Panel
        drawGlassCard(graphics, rightPanelX, rightPanelY, rightPanelW, rightPanelH, 0xE20A111D, 0xFF283A52, 0xFF34D399);
        String panelTitle = bodyTabActive
                ? "Base Appearance & Body Model"
                : ("Clothing: " + activeCategory.displayName() + " — " + activeCategory.description());
        graphics.text(this.font, this.font.plainSubstrByWidth(panelTitle, rightPanelW - 24),
                rightPanelX + 12, rightPanelY + 10, 0xFFFFFFFF);

        if (!bodyTabActive) {
            renderClothingGridAndColors(graphics, mouseX, mouseY);
        } else {
            graphics.text(this.font,
                    "Base outfit uses modest athletic underwear when upper/lower layers are removed.",
                    rightPanelX + 12, rightPanelY + rightPanelH - 24, 0xFF64748B);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void renderClothingGridAndColors(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<ClothingDefinition> items = ClothingCatalog.itemsFor(activeCategory);
        SelectedClothing selected = draft.appearance.getClothing(activeCategory);

        int cols = gridW >= 320 ? 3 : 2;
        int gap = 8;
        int cardW = (gridW - gap * (cols - 1)) / cols;
        int cardH = Math.max(46, Math.min(58, (colorRowY - gridY - 22) / 2));

        for (int i = 0; i < items.size(); i++) {
            ClothingDefinition def = items.get(i);
            int col = i % cols;
            int row = i / cols;
            int cx = gridX + col * (cardW + gap);
            int cy = gridY + row * (cardH + gap);
            if (cy + cardH > colorRowY - 12) break;

            boolean isSelected = def.id().equals(selected.id());
            boolean hovered = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cy && mouseY <= cy + cardH;

            int bg = isSelected ? 0xDD132B45 : (hovered ? 0xCC121D30 : 0xB40C1320);
            int border = isSelected ? 0xFF38BDF8 : (hovered ? 0xFF475569 : 0xFF1E293B);
            graphics.fill(cx, cy, cx + cardW, cy + cardH, bg);
            graphics.outline(cx, cy, cardW, cardH, border);

            if (isSelected) {
                graphics.fill(cx + 1, cy + 1, cx + cardW - 1, cy + 3, 0xFF38BDF8);
            }

            // Garment thumbnail preview
            int thumbSize = Math.min(28, cardH - 12);
            int tx = cx + 7;
            int ty = cy + (cardH - thumbSize) / 2;
            graphics.fill(tx - 1, ty - 1, tx + thumbSize + 1, ty + thumbSize + 1, 0xFF080D18);
            graphics.outline(tx - 1, ty - 1, thumbSize + 2, thumbSize + 2, 0xFF233247);

            ClothingColor previewColor = isSelected
                    ? selected.color()
                    : (def.supportsColor(selected.color()) ? selected.color() : def.defaultColor());
            Identifier thumbTex = manager.skinComposer().getGarmentThumbnail(def, previewColor);
            if (thumbTex != null) {
                graphics.blit(
                        RenderPipelines.GUI_TEXTURED,
                        thumbTex,
                        tx, ty,
                        0.0f, 0.0f,
                        thumbSize, thumbSize,
                        24, 24,
                        24, 24
                );
            } else {
                graphics.centeredText(this.font, "--", tx + thumbSize / 2, ty + thumbSize / 2 - 4, 0xFF64748B);
            }

            int textX = tx + thumbSize + 8;
            int textMaxW = Math.max(30, cx + cardW - textX - 6);
            graphics.text(this.font, this.font.plainSubstrByWidth(def.displayName(), textMaxW),
                    textX, cy + 8, isSelected ? 0xFFFFFFFF : 0xFFE2E8F0);
            graphics.text(this.font, this.font.plainSubstrByWidth(def.subtitle(), textMaxW),
                    textX, cy + 20, 0xFF94A3B8);

            if (isSelected) {
                graphics.text(this.font, "EQUIPPED", textX, cy + cardH - 13, 0xFF6EE7B7);
            }
        }

        // Color Selection Swatches at bottom of Right panel
        ClothingDefinition activeDef = ClothingCatalog.find(activeCategory, selected.id());
        List<ClothingColor> colors = activeDef.supportedColors();
        graphics.fill(gridX, colorRowY - 6, gridX + gridW, colorRowY - 5, 0x3394A3B8);
        graphics.text(this.font, "Color: " + selected.color().displayName(), gridX, colorRowY, 0xFFCBD5E1);

        int swSize = 20;
        int swGap = 8;
        int swY = colorRowY + 13;
        for (int i = 0; i < colors.size(); i++) {
            ClothingColor c = colors.get(i);
            int sx = gridX + i * (swSize + swGap);
            boolean activeColor = c == selected.color();
            boolean hoverSw = mouseX >= sx && mouseX <= sx + swSize && mouseY >= swY && mouseY <= swY + swSize;

            graphics.fill(sx, swY, sx + swSize, swY + swSize, c.swatchArgb());
            graphics.outline(sx, swY, swSize, swSize, activeColor ? 0xFF38BDF8 : (hoverSw ? 0xFFCBD5E1 : 0xFF334155));
            if (activeColor) {
                graphics.outline(sx - 2, swY - 2, swSize + 4, swSize + 4, 0xFF38BDF8);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.button() != 0) return false;
        double mx = event.x();
        double my = event.y();

        // Drag inside 3D preview box
        int previewBoxX = leftPanelX + 10;
        int previewBoxY = leftPanelY + 34;
        int previewBoxW = leftPanelW - 20;
        int previewBoxH = Math.max(88, leftPanelH - 66);
        if (mx >= previewBoxX && mx <= previewBoxX + previewBoxW && my >= previewBoxY && my <= previewBoxY + previewBoxH) {
            draggingPreview = true;
            autoSpin = false;
            lastMouseX = mx;
            lastMouseY = my;
            return true;
        }

        if (!bodyTabActive) {
            // Check garment cards
            List<ClothingDefinition> items = ClothingCatalog.itemsFor(activeCategory);
            SelectedClothing selected = draft.appearance.getClothing(activeCategory);
            int cols = gridW >= 320 ? 3 : 2;
            int gap = 8;
            int cardW = (gridW - gap * (cols - 1)) / cols;
            int cardH = Math.max(46, Math.min(58, (colorRowY - gridY - 22) / 2));

            for (int i = 0; i < items.size(); i++) {
                ClothingDefinition def = items.get(i);
                int col = i % cols;
                int row = i / cols;
                int cx = gridX + col * (cardW + gap);
                int cy = gridY + row * (cardH + gap);
                if (cy + cardH > colorRowY - 12) break;

                if (mx >= cx && mx <= cx + cardW && my >= cy && my <= cy + cardH) {
                    draft.appearance.setClothing(activeCategory, def.id(), selected.color());
                    return true;
                }
            }

            // Check color swatches
            ClothingDefinition activeDef = ClothingCatalog.find(activeCategory, selected.id());
            List<ClothingColor> colors = activeDef.supportedColors();
            int swSize = 20;
            int swGap = 8;
            int swY = colorRowY + 13;
            for (int i = 0; i < colors.size(); i++) {
                int sx = gridX + i * (swSize + swGap);
                if (mx >= sx && mx <= sx + swSize && my >= swY && my <= swY + swSize) {
                    draft.appearance.setClothingColor(activeCategory, colors.get(i));
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingPreview) {
            previewYaw += (float) ((event.x() - lastMouseX) * 1.2);
            previewPitch = Math.max(-22.0f, Math.min(22.0f, previewPitch + (float) ((event.y() - lastMouseY) * 0.45)));
            lastMouseX = event.x();
            lastMouseY = event.y();
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingPreview = false;
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(new CharacterCreationIdentityScreen(manager, draft));
    }
}
