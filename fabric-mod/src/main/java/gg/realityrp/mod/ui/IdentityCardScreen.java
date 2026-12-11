package gg.realityrp.mod.ui;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.CharacterModels;
import gg.realityrp.mod.character.CharacterModels.CharacterProfile;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class IdentityCardScreen extends Screen {

    private final CharacterProfile character;
    private final long openedAtMs = System.currentTimeMillis();
    private int cardX, cardY, cardW, cardH;

    public IdentityCardScreen(CharacterProfile character) {
        super(Component.literal("RealityRP — Citizen Identity Card"));
        this.character = character;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();
        addRenderableWidget(RealityButton.secondary(cardX + cardW - 66, cardY + cardH - 28, 54, 18, "Close", this::onClose));
    }

    private void computeLayout() {
        this.cardW = Math.min(352, this.width - 28);
        this.cardH = 198;
        this.cardX = (this.width - cardW) / 2;
        this.cardY = (this.height - cardH) / 2;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0x99030711);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeLayout();
        float anim = Math.min(1.0f, (System.currentTimeMillis() - openedAtMs) / 160.0f);
        float eased = 1.0f - (float) Math.pow(1.0f - anim, 3.0);
        int slideY = Math.round((1.0f - eased) * 14.0f);

        float opacity = (RealityRPClientMod.settings() != null ? RealityRPClientMod.settings().uiOpacity() : 0.94f) * eased;
        int x = cardX;
        int y = cardY + slideY;

        RealityTheme.drawPanel(graphics, x, y, cardW, cardH, opacity, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);

        // Blue Official Header Strip
        graphics.fillGradient(x + 1, y + 2, x + cardW - 1, y + 32, 0xEE143266, 0xEE0D2247);
        graphics.fill(x + 1, y + 32, x + cardW - 1, y + 33, RealityTheme.CYAN_ACCENT);

        graphics.text(this.font, "REALITYRP CITIZEN ID", x + 14, y + 10, 0xFFFFFFFF);
        graphics.text(this.font, "OFFICIAL IDENTIFICATION DOCUMENT", x + 14, y + 20, RealityTheme.ICE_BLUE);

        String idNum = character.identityNumber() != null && !character.identityNumber().isBlank()
                ? character.identityNumber() : "RRP-ACTIVE";
        int idW = this.font.width(idNum) + 10;
        graphics.fill(x + cardW - 12 - idW, y + 9, x + cardW - 12, y + 24, 0xCC071122);
        graphics.outline(x + cardW - 12 - idW, y + 9, idW, 15, RealityTheme.CYAN_ACCENT);
        graphics.text(this.font, idNum, x + cardW - 7 - idW, y + 13, RealityTheme.ICE_BLUE);

        // Left: Portrait Frame + Verified Chip
        int portX = x + 14;
        int portY = y + 44;
        int portSize = 64;
        RealityTheme.drawPanel(graphics, portX, portY, portSize + 8, portSize + 8, 0.9f, RealityTheme.BORDER_BLUE, 0);
        Identifier skinTex = null;
        if (character.appearance() != null && RealityRPClientMod.characterManager() != null) {
            skinTex = RealityRPClientMod.characterManager().skinComposer().getOrComposeSkin(character.appearance());
        } else if (Minecraft.getInstance().player != null) {
            skinTex = Minecraft.getInstance().player.getSkin().body().texturePath();
        }
        RealityTheme.drawPlayerPortrait(graphics, skinTex, portX + 4, portY + 4, portSize);

        // Verified Stamp underneath portrait
        RealityTheme.drawBadge(graphics, this.font, portX, portY + portSize + 14, "VERIFIED",
                0xCC0D3B2E, RealityTheme.GREEN, 0xFF6EE7B7);

        // Smart-chip graphic
        int chipX = portX;
        int chipY = y + cardH - 28;
        graphics.fill(chipX, chipY, chipX + 24, chipY + 16, 0xFFD4AF37);
        graphics.outline(chipX, chipY, 24, 16, 0xFF926E16);
        graphics.fill(chipX + 7, chipY + 2, chipX + 17, chipY + 14, 0x5578530A);

        // Right: Read-only Identity Fields
        int fx = portX + portSize + 20;
        int fw = x + cardW - 14 - fx;
        int fy = y + 44;

        drawField(graphics, fx, fy, fw, "FIRST NAME", character.firstName());
        drawField(graphics, fx, fy + 18, fw, "LAST NAME", character.lastName());
        drawField(graphics, fx, fy + 36, fw, "DATE OF BIRTH", CharacterModels.formatDob(character.birthMonth(), character.birthDay()));
        drawField(graphics, fx, fy + 54, fw, "AGE", String.valueOf(character.age()));
        drawField(graphics, fx, fy + 72, fw, "GENDER", "female".equalsIgnoreCase(character.gender()) ? "Female" : "Male");
        drawField(graphics, fx, fy + 90, fw, "NATIONALITY", character.nationality());
        if (character.phoneNumber() != null && !character.phoneNumber().isBlank()) {
            drawField(graphics, fx, fy + 108, fw, "PHONE NUMBER", character.phoneNumber());
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawField(GuiGraphicsExtractor g, int x, int y, int w, String label, String value) {
        g.fill(x, y + 13, x + w, y + 14, 0x2238BDF8);
        g.text(this.font, label, x, y + 2, RealityTheme.TEXT_MUTED);
        String clipped = this.font.plainSubstrByWidth(value == null ? "-" : value, (w * 56) / 100);
        int vw = this.font.width(clipped);
        g.text(this.font, clipped, x + w - vw, y + 2, RealityTheme.TEXT_PRIMARY);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(null);
    }
}
