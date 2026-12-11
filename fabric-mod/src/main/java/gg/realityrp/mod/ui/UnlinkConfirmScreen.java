package gg.realityrp.mod.ui;

import gg.realityrp.mod.auth.AccountSnapshot;
import gg.realityrp.mod.auth.DiscordAuthManager;
import gg.realityrp.mod.auth.DiscordAuthManager.UnlinkState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

public final class UnlinkConfirmScreen extends Screen {

    private final Screen parent;
    private final DiscordAuthManager authManager;
    private Button primaryBtn;
    private Button cancelBtn;
    private UnlinkState lastRenderedState;

    public UnlinkConfirmScreen(Screen parent, DiscordAuthManager authManager) {
        super(Component.literal("RealityRP — Unlink Discord Account"));
        this.parent = parent;
        this.authManager = authManager;
        this.authManager.resetUnlinkState();
    }

    @Override
    protected void init() {
        int cardW = Math.min(340, this.width - 32);
        int cardH = 186;
        int left = (this.width - cardW) / 2;
        int top = (this.height - cardH) / 2;

        int btnY = top + cardH - 30;
        this.primaryBtn = Button.builder(Component.literal("Send DM Code"), btn -> handlePrimaryAction())
                .bounds(left + 16, btnY, 136, 20)
                .build();
        this.cancelBtn = Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + cardW - 116, btnY, 100, 20)
                .build();

        addRenderableWidget(primaryBtn);
        addRenderableWidget(cancelBtn);
        syncButtons();
    }

    private void handlePrimaryAction() {
        AccountSnapshot snap = authManager.account();
        if (snap != null && !snap.isLinked()) {
            authManager.signOut();
            onClose();
            return;
        }
        UnlinkState state = authManager.unlinkState();
        switch (state) {
            case IDLE, EXPIRED, INVALID_CODE, DM_FAILED, NETWORK_ERROR -> authManager.beginUnlinkFlow();
            case SUCCESS -> onClose();
            default -> {}
        }
    }

    private void syncButtons() {
        if (primaryBtn == null || cancelBtn == null) return;
        AccountSnapshot snap = authManager.account();
        if (snap != null && !snap.isLinked()) {
            this.lastRenderedState = authManager.unlinkState();
            primaryBtn.visible = true;
            primaryBtn.active = true;
            primaryBtn.setMessage(Component.literal("Sign Out"));
            cancelBtn.setMessage(Component.literal("Close"));
            return;
        }
        UnlinkState state = authManager.unlinkState();
        this.lastRenderedState = state;

        switch (state) {
            case IDLE -> {
                primaryBtn.visible = true;
                primaryBtn.active = true;
                primaryBtn.setMessage(Component.literal("Send DM Code"));
                cancelBtn.setMessage(Component.literal("Cancel"));
            }
            case REQUESTING, PENDING_CONFIRMATION -> {
                primaryBtn.visible = true;
                primaryBtn.active = false;
                primaryBtn.setMessage(Component.literal("Awaiting DM..."));
                cancelBtn.setMessage(Component.literal("Close"));
            }
            case EXPIRED, INVALID_CODE, DM_FAILED, NETWORK_ERROR -> {
                primaryBtn.visible = true;
                primaryBtn.active = true;
                primaryBtn.setMessage(Component.literal("Request New Code"));
                cancelBtn.setMessage(Component.literal("Close"));
            }
            case SUCCESS -> {
                primaryBtn.visible = true;
                primaryBtn.active = true;
                primaryBtn.setMessage(Component.literal("Done"));
                cancelBtn.setMessage(Component.literal("Close"));
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (authManager.unlinkState() != lastRenderedState) {
            syncButtons();
        }

        int cardW = Math.min(340, this.width - 32);
        int cardH = 186;
        int left = (this.width - cardW) / 2;
        int top = (this.height - cardH) / 2;

        graphics.fill(left, top, left + cardW, top + cardH, 0xF0101521);
        graphics.outline(left, top, cardW, cardH, 0xFF334155);

        UnlinkState state = authManager.unlinkState();
        int barColor = switch (state) {
            case SUCCESS -> 0xFF34D399;
            case EXPIRED, INVALID_CODE, DM_FAILED, NETWORK_ERROR -> 0xFFEF4444;
            case PENDING_CONFIRMATION, REQUESTING -> 0xFFF59E0B;
            default -> 0xFF5865F2;
        };
        graphics.fill(left + 1, top + 1, left + cardW - 1, top + 3, barColor);

        graphics.text(this.font, "Secure Account Unlink", left + 16, top + 14, 0xFFFFFFFF);

        String statusBadge = switch (state) {
            case IDLE -> "CONFIRMATION REQUIRED";
            case REQUESTING -> "SENDING DM...";
            case PENDING_CONFIRMATION -> "PENDING CONFIRMATION";
            case EXPIRED -> "CODE EXPIRED";
            case INVALID_CODE -> "INVALID CODE";
            case DM_FAILED -> "DM DELIVERY FAILED";
            case SUCCESS -> "UNLINKED";
            case NETWORK_ERROR -> "ERROR";
        };
        graphics.text(this.font, statusBadge, left + 16, top + 32, barColor);

        String bodyText = buildBodyText(state);
        List<FormattedCharSequence> lines = this.font.split(Component.literal(bodyText), cardW - 32);
        int y = top + 52;
        for (int i = 0; i < Math.min(lines.size(), 6); i++) {
            graphics.text(this.font, lines.get(i), left + 16, y + i * 12, 0xFFCBD5E1);
        }

        if (state == UnlinkState.PENDING_CONFIRMATION) {
            long remainingSec = Math.max(0L, (authManager.unlinkExpiresAtMillis() - System.currentTimeMillis()) / 1000L);
            long mins = remainingSec / 60L;
            long secs = remainingSec % 60L;
            String timer = String.format("Code expires in %02d:%02d", mins, secs);
            graphics.text(this.font, timer, left + 16, top + 128, 0xFFFCD34D);
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private String buildBodyText(UnlinkState state) {
        AccountSnapshot snap = authManager.account();
        if (snap != null && !snap.isLinked()) {
            return "Your Discord account is currently not linked to any Minecraft account. "
                    + "Use Link Minecraft Account from the menu, or click Sign Out to switch Discord accounts.";
        }
        String mcName = snap != null && snap.minecraftUsername() != null ? snap.minecraftUsername() : "your Minecraft account";
        return switch (state) {
            case IDLE -> "Unlinking " + mcName + " requires Discord DM verification. "
                    + "We will send a single-use 5-minute confirmation code to your Discord DMs.";
            case REQUESTING -> "Requesting a secure unlink code from the backend and dispatching a Discord DM...";
            case PENDING_CONFIRMATION -> "A confirmation code has been sent to your Discord DMs. "
                    + "Reply directly to the bot's DM with that code to unlink your account.";
            case EXPIRED -> "Your confirmation code expired after 5 minutes. Request a new code to continue.";
            case INVALID_CODE -> authManager.unlinkMessage() != null
                    ? authManager.unlinkMessage()
                    : "Too many invalid confirmation codes were entered.";
            case DM_FAILED -> authManager.unlinkMessage() != null
                    ? authManager.unlinkMessage()
                    : "Could not deliver the Discord DM. Enable Direct Messages from server members and retry.";
            case NETWORK_ERROR -> authManager.unlinkMessage() != null
                    ? authManager.unlinkMessage()
                    : "A network error occurred while communicating with the backend.";
            case SUCCESS -> "Your Minecraft and Discord accounts have been unlinked and active sessions invalidated.";
        };
    }

    @Override
    public void onClose() {
        authManager.stopUnlinkPolling();
        authManager.resetUnlinkState();
        Minecraft.getInstance().setScreen(parent);
    }
}
