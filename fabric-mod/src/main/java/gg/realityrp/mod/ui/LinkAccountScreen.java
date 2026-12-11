package gg.realityrp.mod.ui;

import gg.realityrp.mod.auth.AccountSnapshot;
import gg.realityrp.mod.auth.DiscordAuthManager;
import gg.realityrp.mod.auth.DiscordAuthManager.LinkState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

public final class LinkAccountScreen extends Screen {

    private final Screen parent;
    private final DiscordAuthManager authManager;
    private Button linkBtn;
    private Button closeBtn;
    private LinkState lastState;

    public LinkAccountScreen(Screen parent, DiscordAuthManager authManager) {
        super(Component.literal("RealityRP — Link Minecraft Account"));
        this.parent = parent;
        this.authManager = authManager;
        this.authManager.resetLinkState();
    }

    @Override
    protected void init() {
        int cardW = Math.min(340, this.width - 32);
        int cardH = 178;
        int left = (this.width - cardW) / 2;
        int top = (this.height - cardH) / 2;

        int btnY = top + cardH - 30;
        this.linkBtn = Button.builder(Component.literal("Link Account"), btn -> handlePrimaryAction())
                .bounds(left + 16, btnY, 138, 20)
                .build();
        this.closeBtn = Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + cardW - 116, btnY, 100, 20)
                .build();

        addRenderableWidget(linkBtn);
        addRenderableWidget(closeBtn);
        syncButtons();
    }

    private void handlePrimaryAction() {
        LinkState state = authManager.linkState();
        if (state == LinkState.SUCCESS) {
            onClose();
        } else if (state != LinkState.LINKING) {
            authManager.beginLinkCurrentAccount();
        }
    }

    private void syncButtons() {
        if (linkBtn == null || closeBtn == null) return;
        LinkState state = authManager.linkState();
        this.lastState = state;

        switch (state) {
            case IDLE, ERROR -> {
                linkBtn.active = true;
                linkBtn.setMessage(Component.literal(state == LinkState.ERROR ? "Retry Link" : "Link Account"));
                closeBtn.setMessage(Component.literal("Cancel"));
            }
            case LINKING -> {
                linkBtn.active = false;
                linkBtn.setMessage(Component.literal("Linking..."));
                closeBtn.setMessage(Component.literal("Close"));
            }
            case SUCCESS -> {
                linkBtn.active = true;
                linkBtn.setMessage(Component.literal("Done"));
                closeBtn.setMessage(Component.literal("Close"));
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (authManager.linkState() != lastState) {
            syncButtons();
        }

        int cardW = Math.min(340, this.width - 32);
        int cardH = 178;
        int left = (this.width - cardW) / 2;
        int top = (this.height - cardH) / 2;

        graphics.fill(left, top, left + cardW, top + cardH, 0xF0101521);
        graphics.outline(left, top, cardW, cardH, 0xFF334155);

        LinkState state = authManager.linkState();
        int barColor = switch (state) {
            case SUCCESS -> 0xFF34D399;
            case ERROR -> 0xFFEF4444;
            case LINKING -> 0xFF60A5FA;
            default -> 0xFF5865F2;
        };
        graphics.fill(left + 1, top + 1, left + cardW - 1, top + 3, barColor);

        graphics.text(this.font, "Link Minecraft Account", left + 16, top + 14, 0xFFFFFFFF);

        AccountSnapshot snap = authManager.account();
        String discordLabel = snap != null ? ("@" + snap.discordUsername()) : "Not Signed In";
        User mcUser = Minecraft.getInstance().getUser();
        String mcName = mcUser != null ? mcUser.getName() : "Unknown";
        boolean onlineSession = mcUser != null
                && mcUser.getAccessToken() != null
                && !mcUser.getAccessToken().isBlank()
                && !"0".equals(mcUser.getAccessToken());
        String modeLabel = onlineSession ? "Mojang Online Profile" : "Offline / Local Profile";

        graphics.text(this.font, "Discord: " + discordLabel, left + 16, top + 34, 0xFF94A3B8);
        graphics.text(this.font, "Minecraft: " + mcName + " (" + modeLabel + ")", left + 16, top + 47, 0xFFF8FAFC);

        String bodyText = switch (state) {
            case IDLE -> "Bind your active Minecraft profile (" + mcName + ") directly to " + discordLabel
                    + " so you can join RealityRP with Discord verification.";
            case LINKING -> "Binding " + mcName + " and refreshing your Discord guild verification...";
            case SUCCESS, ERROR -> authManager.linkMessage() != null ? authManager.linkMessage() : "";
        };

        int textColor = switch (state) {
            case SUCCESS -> 0xFF6EE7B7;
            case ERROR -> 0xFFFCA5A5;
            default -> 0xFFCBD5E1;
        };

        List<FormattedCharSequence> lines = this.font.split(Component.literal(bodyText), cardW - 32);
        int y = top + 70;
        for (int i = 0; i < Math.min(lines.size(), 5); i++) {
            graphics.text(this.font, lines.get(i), left + 16, y + i * 12, textColor);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        authManager.resetLinkState();
        Minecraft.getInstance().setScreen(parent);
    }
}
