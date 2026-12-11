package gg.realityrp.mod.ui;

import gg.realityrp.mod.auth.AccountSnapshot;
import gg.realityrp.mod.auth.DiscordAuthManager;
import gg.realityrp.mod.auth.DiscordAuthManager.AuthState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class DiscordAccountWidget extends AbstractWidget {

    public static final int LOGGED_OUT_WIDTH = 140;
    public static final int LOGGED_OUT_HEIGHT = 24;
    public static final int LOGGED_IN_WIDTH = 166;
    public static final int LOGGED_IN_HEIGHT = 28;
    public static final int MARGIN = 8;

    private static final int DROPDOWN_ITEM_HEIGHT = 22;
    private static final int DROPDOWN_PADDING = 4;
    private static final int DROPDOWN_GAP = 4;
    private static final int DROPDOWN_ITEM_COUNT = 4;

    private final Screen parentScreen;
    private final DiscordAuthManager authManager;

    private boolean dropdownOpen = false;
    private float hoverProgress = 0.0f;
    private float dropdownProgress = 0.0f;
    private float clickPulse = 0.0f;
    private long lastFrameNanos = System.nanoTime();

    public DiscordAccountWidget(Screen parentScreen, DiscordAuthManager authManager, int screenWidth) {
        super(0, MARGIN, LOGGED_IN_WIDTH, LOGGED_IN_HEIGHT, Component.literal("Discord Account"));
        this.parentScreen = parentScreen;
        this.authManager = authManager;
        reposition(screenWidth);
    }

    public void reposition(int screenWidth) {
        AuthState state = authManager.authState();
        boolean isMultiplayer = parentScreen instanceof JoinMultiplayerScreen;
        int targetW = (state == AuthState.LOGGED_IN) ? LOGGED_IN_WIDTH : LOGGED_OUT_WIDTH;
        int targetH = (state == AuthState.LOGGED_IN)
                ? (isMultiplayer ? 26 : LOGGED_IN_HEIGHT)
                : LOGGED_OUT_HEIGHT;
        int topY = isMultiplayer ? 4 : MARGIN;
        this.width = targetW;
        this.height = targetH;
        this.setX(Math.max(MARGIN, screenWidth - targetW - MARGIN));
        this.setY(topY);
    }

    public boolean isDropdownOpen() {
        return dropdownOpen && authManager.authState() == AuthState.LOGGED_IN;
    }

    public void closeDropdown() {
        this.dropdownOpen = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        reposition(parentScreen.width);
        updateAnimations();

        Font font = Minecraft.getInstance().font;
        AuthState state = authManager.authState();

        if (this.isHovered()) {
            handleCursor(graphics);
        }

        if (state == AuthState.LOGGED_IN) {
            renderLoggedInButton(graphics, font);
        } else {
            dropdownOpen = false;
            renderLoggedOutButton(graphics, font, state == AuthState.AUTHENTICATING);
        }
    }

    public void renderOverlay(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;

        if (authManager.authState() == AuthState.LOGGED_IN && dropdownProgress > 0.02f) {
            renderDropdown(graphics, font, mouseX, mouseY);
        }

        String toast = authManager.statusMessage();
        if (toast != null && !toast.isBlank()) {
            renderStatusToast(graphics, font, toast, authManager.statusIsError());
        }
    }

    private void renderLoggedOutButton(GuiGraphicsExtractor graphics, Font font, boolean authenticating) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        int bgBase = authenticating ? 0xE622293C : 0xE0141926;
        int bgHover = authenticating ? 0xF02B344D : 0xEB222B42;
        int bgColor = lerpColor(bgBase, bgHover, hoverProgress);
        if (clickPulse > 0.01f) {
            bgColor = lerpColor(bgColor, 0xFF394670, clickPulse * 0.45f);
        }

        int borderColor = lerpColor(0xB35865F2, 0xFF7983F5, hoverProgress);

        graphics.fill(x, y, x + w, y + h, bgColor);
        graphics.outline(x, y, w, h, borderColor);

        graphics.fill(x + 1, y + 1, x + 3, y + h - 1, 0xFF5865F2);

        int iconSize = 14;
        int iconX = x + 8;
        int iconY = y + (h - iconSize) / 2;
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                AvatarTextureManager.DISCORD_ICON,
                iconX, iconY,
                0.0f, 0.0f,
                iconSize, iconSize,
                iconSize, iconSize
        );

        String label;
        if (authenticating) {
            int dots = (int) ((System.currentTimeMillis() / 400L) % 4L);
            label = "Signing in" + ".".repeat(dots);
        } else {
            label = "Login with Discord";
        }

        int textColor = lerpColor(0xFFE2E8F0, 0xFFFFFFFF, hoverProgress);
        int textX = iconX + iconSize + 6;
        int textY = y + (h - font.lineHeight) / 2 + 1;
        graphics.text(font, label, textX, textY, textColor);
    }

    private void renderLoggedInButton(GuiGraphicsExtractor graphics, Font font) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        AccountSnapshot snap = authManager.account();
        String mcName = Minecraft.getInstance().getUser() != null ? Minecraft.getInstance().getUser().getName() : "Player";
        String primaryName = snap != null ? snap.displayMinecraftName(mcName) : mcName;
        String statusText = authManager.isRefreshing()
                ? "Refreshing..."
                : (snap != null ? snap.compactStatusLabel() : "Connected");
        int accent = authManager.isRefreshing() ? 0xFF60A5FA : (snap != null ? snap.statusAccentColor() : 0xFF34D399);

        int bgColor = lerpColor(0xE0131824, 0xEB1C2436, Math.max(hoverProgress, dropdownOpen ? 0.7f : 0.0f));
        if (clickPulse > 0.01f) {
            bgColor = lerpColor(bgColor, 0xFF28334D, clickPulse * 0.45f);
        }
        int borderColor = dropdownOpen
                ? 0xFF5865F2
                : lerpColor(0x88334155, 0xCC64748B, hoverProgress);

        graphics.fill(x, y, x + w, y + h, bgColor);
        graphics.outline(x, y, w, h, borderColor);

        int avSize = 20;
        int avX = x + 5;
        int avY = y + (h - avSize) / 2;
        graphics.fill(avX - 1, avY - 1, avX + avSize + 1, avY + avSize + 1, 0xFF0B0E14);
        Identifier tex = authManager.avatarManager().currentTextureId();
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                tex,
                avX, avY,
                0.0f, 0.0f,
                avSize, avSize,
                avSize, avSize
        );
        graphics.fill(avX + avSize - 4, avY + avSize - 4, avX + avSize + 1, avY + avSize + 1, 0xFF0B0E14);
        graphics.fill(avX + avSize - 3, avY + avSize - 3, avX + avSize, avY + avSize, accent);

        int textX = avX + avSize + 6;
        int maxTextWidth = w - (textX - x) - 16;
        String clippedName = font.plainSubstrByWidth(primaryName, maxTextWidth);
        graphics.text(font, clippedName, textX, y + 5, 0xFFF8FAFC);

        String clippedStatus = font.plainSubstrByWidth(statusText, maxTextWidth);
        graphics.text(font, clippedStatus, textX, y + 16, accent);

        String chevron = dropdownOpen ? "▲" : "▼";
        graphics.text(font, chevron, x + w - 12, y + (h - font.lineHeight) / 2 + 1, 0xFF94A3B8);
    }

    private void renderDropdown(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        int fullH = DROPDOWN_PADDING * 2 + DROPDOWN_ITEM_HEIGHT * DROPDOWN_ITEM_COUNT;
        int animH = Math.max(4, Math.round(fullH * dropdownProgress));
        int dx = getX();
        int dy = getY() + getHeight() + DROPDOWN_GAP;
        int dw = getWidth();

        int alpha = Math.max(20, Math.min(242, Math.round(242 * dropdownProgress)));
        int bg = (alpha << 24) | 0x0F141F;
        int borderAlpha = Math.max(30, Math.min(220, Math.round(220 * dropdownProgress)));
        int border = (borderAlpha << 24) | 0x3B4963;

        graphics.fill(dx, dy, dx + dw, dy + animH, bg);
        graphics.outline(dx, dy, dw, animH, border);

        if (dropdownProgress < 0.35f) {
            return;
        }

        graphics.enableScissor(dx + 1, dy + 1, dx + dw - 1, dy + animH - 1);

        AccountSnapshot snap = authManager.account();
        boolean linked = snap != null && snap.isLinked();
        String refreshLabel = authManager.isRefreshing() ? "Refreshing..." : "Refresh Account";
        String[] labels = linked
                ? new String[]{"Account Information", refreshLabel, "Unlink Account", "Sign Out"}
                : new String[]{"Account Information", "Link Minecraft Account", refreshLabel, "Sign Out"};

        for (int i = 0; i < DROPDOWN_ITEM_COUNT; i++) {
            int iy = dy + DROPDOWN_PADDING + i * DROPDOWN_ITEM_HEIGHT;
            boolean hovered = mouseX >= dx + 2 && mouseX <= dx + dw - 2 && mouseY >= iy && mouseY < iy + DROPDOWN_ITEM_HEIGHT;
            boolean isDanger = (linked && i == 2) || (i == 3);

            if (hovered) {
                int itemBg = isDanger ? 0x55EF4444 : 0x445865F2;
                graphics.fill(dx + 3, iy + 1, dx + dw - 3, iy + DROPDOWN_ITEM_HEIGHT - 1, itemBg);
            }

            int dotColor;
            if (!linked && i == 1) {
                dotColor = 0xFFF59E0B;
            } else if (isDanger) {
                dotColor = 0xFFF87171;
            } else if ((linked && i == 1) || (!linked && i == 2)) {
                dotColor = 0xFF60A5FA;
            } else {
                dotColor = 0xFF34D399;
            }
            graphics.fill(dx + 8, iy + 9, dx + 12, iy + 13, dotColor);

            int textColor = isDanger
                    ? (hovered ? 0xFFFECACA : 0xFFFCA5A5)
                    : (hovered ? 0xFFFFFFFF : 0xFFE2E8F0);
            graphics.text(font, labels[i], dx + 18, iy + (DROPDOWN_ITEM_HEIGHT - font.lineHeight) / 2 + 1, textColor);
        }

        graphics.disableScissor();
    }

    private void renderStatusToast(GuiGraphicsExtractor graphics, Font font, String message, boolean isError) {
        int maxW = Math.min(260, parentScreen.width - 16);
        String clipped = font.plainSubstrByWidth(message, maxW - 14);
        int boxW = Math.max(getWidth(), font.width(clipped) + 14);
        int boxH = 18;
        int tx = Math.max(MARGIN, parentScreen.width - boxW - MARGIN);
        int ty = getY() + getHeight() + DROPDOWN_GAP;
        if (isDropdownOpen()) {
            ty += DROPDOWN_PADDING * 2 + DROPDOWN_ITEM_HEIGHT * DROPDOWN_ITEM_COUNT + 4;
        }

        int bg = isError ? 0xE62A1215 : 0xE610221C;
        int border = isError ? 0xFFEF4444 : 0xFF34D399;
        int textColor = isError ? 0xFFFECACA : 0xFFA7F3D0;

        graphics.fill(tx, ty, tx + boxW, ty + boxH, bg);
        graphics.outline(tx, ty, boxW, boxH, border);
        graphics.text(font, clipped, tx + 7, ty + (boxH - font.lineHeight) / 2 + 1, textColor);
    }

    public boolean handleOverlayMouseClick(double mouseX, double mouseY, int button) {
        if (button != 0) return false;

        if (this.visible && this.active && isMouseOver(mouseX, mouseY)) {
            playDownSound(Minecraft.getInstance().getSoundManager());
            activateMainWidget();
            return true;
        }

        if (!isDropdownOpen()) {
            return false;
        }

        int dx = getX();
        int dy = getY() + getHeight() + DROPDOWN_GAP;
        int dw = getWidth();
        int dh = DROPDOWN_PADDING * 2 + DROPDOWN_ITEM_HEIGHT * DROPDOWN_ITEM_COUNT;

        if (mouseX >= dx && mouseX <= dx + dw && mouseY >= dy && mouseY <= dy + dh) {
            int relY = (int) mouseY - (dy + DROPDOWN_PADDING);
            int index = relY / DROPDOWN_ITEM_HEIGHT;
            AccountSnapshot snap = authManager.account();
            boolean linked = snap != null && snap.isLinked();

            if (index == 0) {
                dropdownOpen = false;
                Minecraft.getInstance().setScreen(new AccountInfoScreen(parentScreen, authManager));
                return true;
            }
            if (index == 1) {
                dropdownOpen = false;
                if (linked) {
                    authManager.refreshAccount(true);
                } else {
                    Minecraft.getInstance().setScreen(new LinkAccountScreen(parentScreen, authManager));
                }
                return true;
            }
            if (index == 2) {
                dropdownOpen = false;
                if (linked) {
                    Minecraft.getInstance().setScreen(new UnlinkConfirmScreen(parentScreen, authManager));
                } else {
                    authManager.refreshAccount(true);
                }
                return true;
            }
            if (index == 3) {
                dropdownOpen = false;
                authManager.signOut();
                return true;
            }
            return true;
        }

        dropdownOpen = false;
        return false;
    }

    private void activateMainWidget() {
        this.clickPulse = 1.0f;
        AuthState state = authManager.authState();
        if (state == AuthState.LOGGED_OUT) {
            authManager.startDiscordLogin();
        } else if (state == AuthState.AUTHENTICATING) {
            authManager.cancelLogin();
        } else if (state == AuthState.LOGGED_IN) {
            this.dropdownOpen = !this.dropdownOpen;
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        activateMainWidget();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
        defaultButtonNarrationText(narration);
    }

    private void updateAnimations() {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = now;

        float targetHover = this.isHovered() ? 1.0f : 0.0f;
        hoverProgress += (targetHover - hoverProgress) * Math.min(1.0f, dt * 14.0f);

        float targetDrop = isDropdownOpen() ? 1.0f : 0.0f;
        dropdownProgress += (targetDrop - dropdownProgress) * Math.min(1.0f, dt * 16.0f);

        if (clickPulse > 0.0f) {
            clickPulse = Math.max(0.0f, clickPulse - dt * 6.0f);
        }
    }

    private static int lerpColor(int a, int b, float t) {
        t = Math.max(0.0f, Math.min(1.0f, t));
        int aa = (a >>> 24) & 0xFF;
        int ar = (a >>> 16) & 0xFF;
        int ag = (a >>> 8) & 0xFF;
        int ab = a & 0xFF;

        int ba = (b >>> 24) & 0xFF;
        int br = (b >>> 16) & 0xFF;
        int bg = (b >>> 8) & 0xFF;
        int bb = b & 0xFF;

        int ra = Math.round(aa + (ba - aa) * t);
        int rr = Math.round(ar + (br - ar) * t);
        int rg = Math.round(ag + (bg - ag) * t);
        int rb = Math.round(ab + (bb - ab) * t);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }
}
