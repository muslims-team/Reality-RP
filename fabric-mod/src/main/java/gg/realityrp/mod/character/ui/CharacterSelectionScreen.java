package gg.realityrp.mod.character.ui;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.CharacterClientManager;
import gg.realityrp.mod.character.CharacterModels;
import gg.realityrp.mod.character.CharacterModels.CharacterCreationDraft;
import gg.realityrp.mod.character.CharacterModels.CharacterProfile;
import gg.realityrp.mod.character.CharacterModels.CharacterSlot;
import gg.realityrp.mod.character.CharacterModels.SelectionState;
import gg.realityrp.mod.character.appearance.CharacterPreviewRenderer;
import gg.realityrp.mod.ui.GlobalSettingsScreen;
import gg.realityrp.mod.ui.UpdatesModalScreen;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class CharacterSelectionScreen extends CharacterScreenBase {

    private final float[] slotHover = new float[3];
    private long lastFrameNanos = System.nanoTime();
    private float previewYaw = -16.0f;
    private boolean draggingPreview = false;
    private double lastDragX = 0.0;

    private RealityButton centerActionBtn;
    private int cardW;
    private int cardH;
    private int cardGap;
    private int startX;
    private int cardTopY;

    public CharacterSelectionScreen(CharacterClientManager manager) {
        super(manager, Component.literal("RealityRP — Character Selection"));
    }

    public void onStateRefreshed() {
        Minecraft.getInstance().execute(this::rebuildWidgets);
    }

    @Override
    public void onServerFeedback(boolean ok, String action, String message) {
        Minecraft.getInstance().execute(this::rebuildWidgets);
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();

        SelectionState state = currentState();
        CharacterSlot center = state.centerSlot();
        boolean hasChar = center.character() != null;
        boolean busy = manager.isRequestInFlight();

        String label = busy
                ? "Loading..."
                : (hasChar ? "Play Character" : "Create Character");

        int centerX = startX + (cardW + cardGap);
        int btnW = Math.min(cardW - 24, 156);
        int btnX = centerX + (cardW - btnW) / 2;
        int btnY = cardTopY + cardH - 32;

        this.centerActionBtn = new RealityButton(
                btnX, btnY, btnW, 22,
                Component.literal(label),
                hasChar ? RealityButton.Variant.SUCCESS : RealityButton.Variant.PRIMARY,
                this::handleCenterAction
        );
        this.centerActionBtn.active = !busy;
        addRenderableWidget(centerActionBtn);

        // Top-Right Corner: Updates & Settings Buttons
        int topBtnY = 10;
        boolean hasUnread = RealityRPClientMod.updatesStore() != null && RealityRPClientMod.updatesStore().hasUnread();
        String updatesLabel = hasUnread ? "Updates *" : "Updates";
        addRenderableWidget(RealityButton.secondary(this.width - 178, topBtnY, 80, 20, updatesLabel, () ->
                Minecraft.getInstance().setScreen(new UpdatesModalScreen(this, RealityRPClientMod.updatesStore()))));
        addRenderableWidget(RealityButton.secondary(this.width - 92, topBtnY, 80, 20, "Settings", () ->
                Minecraft.getInstance().setScreen(new GlobalSettingsScreen(this))));
    }

    private void computeLayout() {
        int usableW = Math.max(360, this.width - 40);
        this.cardGap = Math.max(10, Math.min(20, this.width / 48));
        this.cardW = Math.min(182, Math.max(112, (usableW - cardGap * 2) / 3));
        int headerSpace = Math.max(54, Math.min(82, this.height / 5));
        int bottomSpace = 28;
        this.cardH = Math.min(266, Math.max(176, this.height - headerSpace - bottomSpace));
        int totalW = cardW * 3 + cardGap * 2;
        this.startX = (this.width - totalW) / 2;
        this.cardTopY = headerSpace + Math.max(4, (this.height - headerSpace - bottomSpace - cardH) / 2);
    }

    private SelectionState currentState() {
        SelectionState state = manager.selectionState();
        if (state != null) return state;
        String uuid = Minecraft.getInstance().getUser() != null
                ? Minecraft.getInstance().getUser().getProfileId().toString()
                : "";
        return SelectionState.empty(uuid);
    }

    private void handleCenterAction() {
        SelectionState state = currentState();
        CharacterProfile profile = state.centerSlot().character();
        manager.clearFeedback();
        if (profile == null) {
            Minecraft.getInstance().setScreen(new CharacterCreationIdentityScreen(manager, new CharacterCreationDraft()));
        } else {
            manager.requestSelectCenterCharacter(profile.characterId());
            if (centerActionBtn != null) {
                centerActionBtn.active = false;
                centerActionBtn.setMessage(Component.literal("Entering World..."));
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeLayout();
        updateHoverAnimations(mouseX, mouseY);
        if (!draggingPreview) {
            previewYaw = (previewYaw + delta * 0.45f) % 360.0f;
        }

        int logoMaxW = Math.min(220, this.width - 60);
        int logoMaxH = Math.max(32, Math.min(54, cardTopY - 22));
        renderTopLogoHeader(graphics, this.width / 2, 10, logoMaxW, logoMaxH, "SELECT YOUR CHARACTER");

        SelectionState state = currentState();
        for (int i = 0; i < 3; i++) {
            CharacterSlot slot = state.slots().get(i);
            int cx = startX + i * (cardW + cardGap);
            int cy = cardTopY;
            if (slot.locked() || i != CharacterModels.CENTER_SLOT_INDEX) {
                renderLockedSlotCard(graphics, cx, cy, cardW, cardH, slotHover[i], i == 0 ? "SLOT 1" : "SLOT 3");
            } else {
                renderCenterSlotCard(graphics, cx, cy, cardW, cardH, slot.character(), slotHover[i], mouseX, mouseY);
            }
        }

        // Bottom feedback / status bar
        String msg = manager.feedbackMessage();
        if (msg != null && !msg.isBlank()) {
            int msgCol = manager.feedbackIsError() ? 0xFFFCA5A5 : 0xFF6EE7B7;
            graphics.centeredText(this.font, this.font.plainSubstrByWidth(msg, this.width - 40),
                    this.width / 2, cardTopY + cardH + 8, msgCol);
        } else {
            graphics.centeredText(this.font,
                    "One active character slot per account  |  Side slots are permanently locked",
                    this.width / 2, cardTopY + cardH + 8, 0xFF64748B);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void renderLockedSlotCard(GuiGraphicsExtractor graphics, int x, int y, int w, int h, float hover, String slotTag) {
        int bg = lerpColor(0xC8080B12, 0xD20B0F18, hover * 0.35f);
        int border = lerpColor(0xFF1E2636, 0xFF2B3548, hover * 0.35f);
        drawGlassCard(graphics, x, y, w, h, bg, border, 0xFF283142);

        // Top status pill
        int pillW = Math.min(76, w - 20);
        int pillX = x + (w - pillW) / 2;
        graphics.fill(pillX, y + 10, pillX + pillW, y + 24, 0xBB141925);
        graphics.outline(pillX, y + 10, pillW, 14, 0xFF334155);
        graphics.centeredText(this.font, slotTag, x + w / 2, y + 13, 0xFF64748B);

        // Darkened silhouette preview box
        int boxPad = 14;
        int boxX = x + boxPad;
        int boxY = y + 32;
        int boxW = w - boxPad * 2;
        int boxH = Math.max(76, h - 104);
        graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xB004060B);
        graphics.outline(boxX, boxY, boxW, boxH, 0xFF171E2C);

        // Darkened Minecraft-proportioned silhouette behind lock icon
        int silCenterX = boxX + boxW / 2;
        int silTopY = boxY + Math.max(10, (boxH - 68) / 2);
        int silColor = 0x55141C2B;
        graphics.fill(silCenterX - 9, silTopY, silCenterX + 9, silTopY + 18, silColor); // head
        graphics.fill(silCenterX - 11, silTopY + 20, silCenterX + 11, silTopY + 46, silColor); // torso
        graphics.fill(silCenterX - 18, silTopY + 20, silCenterX - 12, silTopY + 45, silColor); // left arm
        graphics.fill(silCenterX + 12, silTopY + 20, silCenterX + 18, silTopY + 45, silColor); // right arm
        graphics.fill(silCenterX - 10, silTopY + 47, silCenterX - 1, silTopY + 70, silColor); // left leg
        graphics.fill(silCenterX + 1, silTopY + 47, silCenterX + 10, silTopY + 70, silColor); // right leg

        // Crisp lock icon centered in preview
        int lockX = silCenterX;
        int lockY = boxY + boxH / 2 - 4;
        drawLockIcon(graphics, lockX, lockY, 0xFF94A3B8, 0xFF1E293B);

        graphics.centeredText(this.font, "LOCKED", x + w / 2, boxY + boxH + 12, 0xFF94A3B8);
        graphics.centeredText(this.font, "Slot Unavailable", x + w / 2, boxY + boxH + 25, 0xFF475569);

        // Disabled button look at bottom (non-interactive)
        int btnW = Math.min(w - 24, 140);
        int btnX = x + (w - btnW) / 2;
        int btnY = y + h - 32;
        graphics.fill(btnX, btnY, btnX + btnW, btnY + 22, 0x99111622);
        graphics.outline(btnX, btnY, btnW, 22, 0xFF1E293B);
        graphics.centeredText(this.font, "LOCKED", btnX + btnW / 2, btnY + 7, 0xFF475569);
    }

    private void renderCenterSlotCard(
            GuiGraphicsExtractor graphics,
            int x,
            int y,
            int w,
            int h,
            CharacterProfile character,
            float hover,
            int mouseX,
            int mouseY
    ) {
        boolean hasChar = character != null;
        int bg = lerpColor(0xDE0E1626, 0xEA131F35, hover);
        int border = lerpColor(hasChar ? 0xFF2563EB : 0xFF0EA5E9, 0xFF38BDF8, hover);
        int accent = hasChar ? 0xFF34D399 : 0xFF38BDF8;
        drawGlassCard(graphics, x, y, w, h, bg, border, accent);

        // Status Pill
        String statusText = hasChar ? "ACTIVE CHARACTER" : "AVAILABLE SLOT";
        int statusBg = hasChar ? 0xCC0D2E25 : 0xCC0F2740;
        int statusBorder = hasChar ? 0xFF10B981 : 0xFF0EA5E9;
        int statusCol = hasChar ? 0xFF6EE7B7 : 0xFF7DD3FC;
        int pillW = Math.min(w - 20, this.font.width(statusText) + 16);
        int pillX = x + (w - pillW) / 2;
        graphics.fill(pillX, y + 10, pillX + pillW, y + 24, statusBg);
        graphics.outline(pillX, y + 10, pillW, 14, statusBorder);
        graphics.centeredText(this.font, statusText, x + w / 2, y + 13, statusCol);

        int boxPad = 12;
        int boxX = x + boxPad;
        int boxY = y + 31;
        int boxW = w - boxPad * 2;

        if (!hasChar) {
            int boxH = Math.max(76, h - 104);
            graphics.fillGradient(boxX, boxY, boxX + boxW, boxY + boxH, 0xB0091220, 0xCC0D1B2E);
            graphics.outline(boxX, boxY, boxW, boxH, 0xFF1E3A5F);

            // Empty silhouette with subtle plus/sparkle prompt
            int cx = boxX + boxW / 2;
            int top = boxY + Math.max(10, (boxH - 68) / 2);
            int sil = 0x66244166;
            graphics.fill(cx - 9, top, cx + 9, top + 18, sil);
            graphics.fill(cx - 11, top + 20, cx + 11, top + 46, sil);
            graphics.fill(cx - 18, top + 20, cx - 12, top + 45, sil);
            graphics.fill(cx + 12, top + 20, cx + 18, top + 45, sil);
            graphics.fill(cx - 10, top + 47, cx - 1, top + 70, sil);
            graphics.fill(cx + 1, top + 47, cx + 10, top + 70, sil);

            graphics.centeredText(this.font, "+", cx, boxY + boxH / 2 - 4, 0xFF38BDF8);
            graphics.centeredText(this.font, "New Character", x + w / 2, boxY + boxH + 10, 0xFFF8FAFC);
            graphics.centeredText(this.font, "Click below to begin", x + w / 2, boxY + boxH + 23, 0xFF94A3B8);
            return;
        }

        // Character Created: 3D preview + Identity + Info
        int boxH = Math.max(78, h - 132);
        graphics.fillGradient(boxX, boxY, boxX + boxW, boxY + boxH, 0xB808101D, 0xD8111F36);
        graphics.outline(boxX, boxY, boxW, boxH, 0xFF284166);

        int modelScale = Math.max(24, Math.min(44, (boxH - 12) / 2));
        CharacterPreviewRenderer.renderPreview(
                graphics,
                manager.skinComposer(),
                character.appearance(),
                boxX + 2,
                boxY + 2,
                boxX + boxW - 2,
                boxY + boxH - 2,
                modelScale,
                previewYaw,
                0.0f
        );

        int infoY = boxY + boxH + 8;
        String name = this.font.plainSubstrByWidth(character.fullName(), w - 16);
        graphics.centeredText(this.font, name, x + w / 2, infoY, 0xFFFFFFFF);

        String genderLabel = "female".equalsIgnoreCase(character.gender()) ? "Female" : "Male";
        String line1 = character.age() + " yrs  |  " + genderLabel;
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(line1, w - 16), x + w / 2, infoY + 13, 0xFFCBD5E1);

        String line2 = character.nationality() + "  |  " + CharacterModels.formatDob(character.birthMonth(), character.birthDay());
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(line2, w - 16), x + w / 2, infoY + 25, 0xFF94A3B8);

        String cashLine = "Wallet " + formatMoney(character.walletCents()) + "  |  Bank " + formatMoney(character.bankCents());
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(cashLine, w - 16), x + w / 2, infoY + 37, 0xFF6EE7B7);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.button() == 0) {
            int centerX = startX + (cardW + cardGap);
            if (event.x() >= centerX && event.x() <= centerX + cardW
                    && event.y() >= cardTopY && event.y() <= cardTopY + cardH - 36) {
                if (currentState().centerSlot().character() != null) {
                    draggingPreview = true;
                    lastDragX = event.x();
                    return true;
                }
            }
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

    private void updateHoverAnimations(int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = now;

        for (int i = 0; i < 3; i++) {
            int cx = startX + i * (cardW + cardGap);
            boolean over = mouseX >= cx && mouseX <= cx + cardW && mouseY >= cardTopY && mouseY <= cardTopY + cardH;
            float target = over ? 1.0f : 0.0f;
            slotHover[i] += (target - slotHover[i]) * Math.min(1.0f, dt * 10.0f);
        }
    }

    private static void drawLockIcon(GuiGraphicsExtractor g, int cx, int cy, int metal, int hole) {
        // Shackle arch
        g.fill(cx - 5, cy - 10, cx + 5, cy - 8, metal);
        g.fill(cx - 5, cy - 10, cx - 3, cy - 4, metal);
        g.fill(cx + 3, cy - 10, cx + 5, cy - 4, metal);
        // Body
        g.fill(cx - 7, cy - 4, cx + 7, cy + 7, metal);
        // Keyhole
        g.fill(cx - 1, cy - 1, cx + 1, cy + 4, hole);
    }

    private static String formatMoney(long cents) {
        DecimalFormat fmt = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
        return "$" + fmt.format(cents / 100L);
    }
}
