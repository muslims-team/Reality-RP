package gg.realityrp.mod.ui;

import gg.realityrp.mod.auth.AccountSnapshot;
import gg.realityrp.mod.auth.DiscordAuthManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class AccountInfoScreen extends Screen {

    private final Screen parent;
    private final DiscordAuthManager authManager;
    private Button refreshBtn;
    private Button linkBtn;

    public AccountInfoScreen(Screen parent, DiscordAuthManager authManager) {
        super(Component.literal("RealityRP — Discord Account Information"));
        this.parent = parent;
        this.authManager = authManager;
    }

    @Override
    protected void init() {
        int cardW = Math.min(340, this.width - 32);
        int cardH = 224;
        int left = (this.width - cardW) / 2;
        int top = (this.height - cardH) / 2;

        int btnY = top + cardH - 30;
        this.refreshBtn = Button.builder(Component.literal("Refresh"), btn -> authManager.refreshAccount(true))
                .bounds(left + 16, btnY, 92, 20)
                .build();
        this.linkBtn = Button.builder(Component.literal("Link Account"), btn ->
                        Minecraft.getInstance().setScreen(new LinkAccountScreen(this, authManager)))
                .bounds(left + 114, btnY, 108, 20)
                .build();
        Button closeBtn = Button.builder(Component.literal("Close"), btn -> onClose())
                .bounds(left + cardW - 108, btnY, 92, 20)
                .build();

        addRenderableWidget(refreshBtn);
        addRenderableWidget(linkBtn);
        addRenderableWidget(closeBtn);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int cardW = Math.min(340, this.width - 32);
        int cardH = 224;
        int left = (this.width - cardW) / 2;
        int top = (this.height - cardH) / 2;

        graphics.fill(left, top, left + cardW, top + cardH, 0xF0101521);
        graphics.outline(left, top, cardW, cardH, 0xFF334155);
        graphics.fill(left + 1, top + 1, left + cardW - 1, top + 3, 0xFF5865F2);

        graphics.text(this.font, "Account Information", left + 16, top + 14, 0xFFFFFFFF);

        AccountSnapshot snap = authManager.account();
        if (refreshBtn != null) {
            refreshBtn.active = !authManager.isRefreshing();
            refreshBtn.setMessage(Component.literal(authManager.isRefreshing() ? "Refreshing..." : "Refresh"));
        }
        if (linkBtn != null) {
            linkBtn.visible = snap != null && !snap.isLinked();
        }

        if (snap == null) {
            graphics.text(this.font, "No active Discord account session.", left + 16, top + 46, 0xFFFCA5A5);
            super.extractRenderState(graphics, mouseX, mouseY, delta);
            return;
        }

        int avX = left + 16;
        int avY = top + 34;
        int avSize = 36;
        graphics.fill(avX - 1, avY - 1, avX + avSize + 1, avY + avSize + 1, 0xFF090D16);
        Identifier tex = authManager.avatarManager().currentTextureId();
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                tex,
                avX, avY,
                0.0f, 0.0f,
                avSize, avSize,
                avSize, avSize
        );

        graphics.text(this.font, snap.displayDiscordName(), avX + avSize + 10, avY + 4, 0xFFFFFFFF);
        graphics.text(this.font, "@" + snap.discordUsername(), avX + avSize + 10, avY + 15, 0xFF94A3B8);
        graphics.text(this.font, "ID: " + AccountSnapshot.abbreviateId(snap.discordId()), avX + avSize + 10, avY + 26, 0xFF64748B);

        int rowY = top + 82;
        int rowStep = 18;
        String fallbackName = Minecraft.getInstance().getUser() != null ? Minecraft.getInstance().getUser().getName() : "—";
        String mcName = snap.isLinked() ? snap.displayMinecraftName(fallbackName) : "Not Linked";
        String mcUuid = snap.isLinked() ? AccountSnapshot.abbreviateId(snap.minecraftUuid()) : "—";
        String linkLabel = snap.linkingStatus() != null ? snap.linkingStatus() : "UNLINKED";
        String verifyLabel = formatVerificationStatus(snap.verificationStatus());
        String lastChecked = formatTimestamp(snap.lastVerifiedAt());

        drawFieldRow(graphics, left + 16, rowY, cardW - 32, "Minecraft Username", mcName, 0xFFF8FAFC);
        drawFieldRow(graphics, left + 16, rowY + rowStep, cardW - 32, "Minecraft UUID", mcUuid, 0xFFCBD5E1);
        drawFieldRow(graphics, left + 16, rowY + rowStep * 2, cardW - 32, "Linking Status", linkLabel,
                snap.isLinked() ? 0xFF34D399 : 0xFFF59E0B);
        drawFieldRow(graphics, left + 16, rowY + rowStep * 3, cardW - 32, "Verification Status", verifyLabel,
                snap.statusAccentColor());
        drawFieldRow(graphics, left + 16, rowY + rowStep * 4, cardW - 32, "Last Verified", lastChecked, 0xFF94A3B8);

        if (!snap.isLinked()) {
            graphics.text(this.font, "Click 'Link Account' to bind your Minecraft profile.", left + 16, rowY + rowStep * 5 + 4, 0xFFFCD34D);
        } else {
            String toast = authManager.statusMessage();
            if (toast != null && !toast.isBlank()) {
                int color = authManager.statusIsError() ? 0xFFFCA5A5 : 0xFF6EE7B7;
                graphics.text(this.font, this.font.plainSubstrByWidth(toast, cardW - 32), left + 16, rowY + rowStep * 5 + 4, color);
            }
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private void drawFieldRow(GuiGraphicsExtractor graphics, int x, int y, int width, String label, String value, int valueColor) {
        graphics.fill(x, y + 13, x + width, y + 14, 0x22FFFFFF);
        graphics.text(this.font, label, x, y + 2, 0xFF94A3B8);
        String clipped = this.font.plainSubstrByWidth(value == null ? "—" : value, width / 2);
        int vw = this.font.width(clipped);
        graphics.text(this.font, clipped, x + width - vw, y + 2, valueColor);
    }

    private static String formatVerificationStatus(String raw) {
        if (raw == null || raw.isBlank()) return "UNKNOWN";
        return switch (raw.toLowerCase()) {
            case "verified" -> "VERIFIED";
            case "missing_role" -> "MISSING ROLE";
            case "not_in_guild" -> "NOT IN DISCORD";
            case "not_linked" -> "NOT LINKED";
            case "blocked" -> "BLOCKED";
            default -> raw.toUpperCase();
        };
    }

    private static String formatTimestamp(String iso) {
        if (iso == null || iso.isBlank()) return "Never";
        return iso.length() >= 19 ? iso.substring(0, 10) + " " + iso.substring(11, 19) + " UTC" : iso;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
