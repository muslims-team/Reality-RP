package gg.realityrp.mod.character.ui;

import gg.realityrp.mod.character.CharacterClientManager;
import gg.realityrp.mod.character.CharacterModels;
import gg.realityrp.mod.character.CharacterModels.CharacterCreationDraft;
import gg.realityrp.mod.character.appearance.CharacterAppearance;
import gg.realityrp.mod.character.appearance.CharacterAppearance.SelectedClothing;
import gg.realityrp.mod.character.appearance.CharacterPreviewRenderer;
import gg.realityrp.mod.character.appearance.ClothingCatalog;
import gg.realityrp.mod.character.appearance.ClothingCategory;
import gg.realityrp.mod.character.appearance.ClothingDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class CharacterConfirmationScreen extends CharacterScreenBase {

    private final CharacterCreationDraft draft;
    private Button backBtn;
    private Button confirmBtn;

    private float previewYaw = -18.0f;
    private boolean draggingPreview = false;
    private double lastDragX;
    private String localStatus;
    private boolean localIsError = false;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    public CharacterConfirmationScreen(CharacterClientManager manager, CharacterCreationDraft draft) {
        super(manager, Component.literal("RealityRP — Confirm Character"));
        this.draft = draft;
    }

    @Override
    public void onServerFeedback(boolean ok, String action, String message) {
        Minecraft.getInstance().execute(() -> {
            this.localStatus = message;
            this.localIsError = !ok;
            if (confirmBtn != null) {
                confirmBtn.active = true;
                confirmBtn.setMessage(Component.literal("Confirm Character"));
            }
            if (backBtn != null) {
                backBtn.active = true;
            }
        });
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();

        int btnW = Math.min(168, (panelW - 44) / 2);
        int footerY = panelY + panelH - 32;

        this.backBtn = Button.builder(Component.literal("<- Go Back"), b ->
                Minecraft.getInstance().setScreen(new CharacterAppearanceScreen(manager, draft)))
                .bounds(panelX + 16, footerY, btnW, 22).build();

        boolean busy = manager.isRequestInFlight();
        this.confirmBtn = Button.builder(Component.literal(busy ? "Saving Character..." : "Confirm Character"), b -> handleConfirm())
                .bounds(panelX + panelW - 16 - btnW, footerY, btnW, 22).build();
        this.backBtn.active = !busy;
        this.confirmBtn.active = !busy;

        addRenderableWidget(backBtn);
        addRenderableWidget(confirmBtn);
    }

    private void handleConfirm() {
        if (manager.isRequestInFlight()) return;
        this.localStatus = "Validating and saving character...";
        this.localIsError = false;
        if (backBtn != null) backBtn.active = false;
        if (confirmBtn != null) {
            confirmBtn.active = false;
            confirmBtn.setMessage(Component.literal("Saving Character..."));
        }
        manager.submitCharacterCreation(draft);
    }

    private void computeLayout() {
        this.panelW = Math.min(480, this.width - 28);
        this.panelH = Math.min(258, this.height - 74);
        this.panelX = (this.width - panelW) / 2;
        this.panelY = Math.max(52, (this.height - panelH) / 2 + 12);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeLayout();
        if (!draggingPreview) {
            previewYaw = (previewYaw + delta * 0.4f) % 360.0f;
        }

        renderTopLogoHeader(graphics, this.width / 2, 6, 160, 22, null);
        renderStepBar(graphics, this.width / 2, Math.max(26, panelY - 22), 3);

        drawGlassCard(graphics, panelX, panelY, panelW, panelH, 0xE60B111E, 0xFF2B415C, 0xFF34D399);
        graphics.text(this.font, "Step 3 — Final Confirmation", panelX + 16, panelY + 11, 0xFFFFFFFF);
        graphics.text(this.font, "Review your character before permanently locking in Slot 2.",
                panelX + 16, panelY + 22, 0xFF94A3B8);

        int previewW = Math.max(118, (panelW * 34) / 100);
        int previewX = panelX + 16;
        int previewY = panelY + 36;
        int previewH = panelH - 76;

        graphics.fillGradient(previewX, previewY, previewX + previewW, previewY + previewH, 0xC0070C15, 0xDC0F1B30);
        graphics.outline(previewX, previewY, previewW, previewH, 0xFF1E324C);

        int modelScale = Math.max(28, Math.min(48, (previewH - 16) / 2));
        CharacterPreviewRenderer.renderPreview(
                graphics,
                manager.skinComposer(),
                draft.appearance,
                previewX + 2,
                previewY + 2,
                previewX + previewW - 2,
                previewY + previewH - 2,
                modelScale,
                previewYaw,
                0.0f
        );

        int infoX = previewX + previewW + 14;
        int infoW = panelX + panelW - 16 - infoX;
        int y = previewY;

        drawRow(graphics, infoX, y, infoW, "First Name", draft.firstName, 0xFFFFFFFF);
        drawRow(graphics, infoX, y + 15, infoW, "Last Name", draft.lastName, 0xFFFFFFFF);
        drawRow(graphics, infoX, y + 30, infoW, "Age", String.valueOf(draft.parsedAge()), 0xFFE2E8F0);
        drawRow(graphics, infoX, y + 45, infoW, "Gender", "female".equals(draft.gender) ? "Female" : "Male", 0xFFE2E8F0);
        drawRow(graphics, infoX, y + 60, infoW, "Nationality", draft.nationality, 0xFFE2E8F0);
        drawRow(graphics, infoX, y + 75, infoW, "Date of Birth", CharacterModels.formatDob(draft.birthMonth, draft.birthDay), 0xFFE2E8F0);

        int clothY = y + 96;
        graphics.text(this.font, "Selected Outfit", infoX, clothY, 0xFF38BDF8);
        int rowOffset = clothY + 12;
        for (ClothingCategory cat : ClothingCategory.values()) {
            if (rowOffset > previewY + previewH - 10) break;
            SelectedClothing sc = draft.appearance.getClothing(cat);
            ClothingDefinition def = ClothingCatalog.find(cat, sc.id());
            String val = def.isNone()
                    ? "None"
                    : (def.displayName() + " (" + sc.color().displayName() + ")");
            drawRow(graphics, infoX, rowOffset, infoW, cat.displayName(), val,
                    def.isNone() ? 0xFF64748B : 0xFFCBD5E1);
            rowOffset += 12;
        }

        if (localStatus != null && !localStatus.isBlank()) {
            graphics.centeredText(this.font, this.font.plainSubstrByWidth(localStatus, panelW - 32),
                    panelX + panelW / 2, panelY + panelH - 46, localIsError ? 0xFFFCA5A5 : 0xFF7DD3FC);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawRow(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int valueColor) {
        g.fill(x, y + 10, x + w, y + 11, 0x1AFFFFFF);
        g.text(this.font, label, x, y, 0xFF94A3B8);
        String clipped = this.font.plainSubstrByWidth(value == null ? "-" : value, (w * 60) / 100);
        int vw = this.font.width(clipped);
        g.text(this.font, clipped, x + w - vw, y, valueColor);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        int previewW = Math.max(118, (panelW * 34) / 100);
        int previewX = panelX + 16;
        int previewY = panelY + 36;
        int previewH = panelH - 76;
        if (event.button() == 0 && event.x() >= previewX && event.x() <= previewX + previewW
                && event.y() >= previewY && event.y() <= previewY + previewH) {
            draggingPreview = true;
            lastDragX = event.x();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingPreview) {
            previewYaw += (float) ((event.x() - lastDragX) * 1.15);
            lastDragX = event.x();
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
        Minecraft.getInstance().setScreen(new CharacterAppearanceScreen(manager, draft));
    }
}
