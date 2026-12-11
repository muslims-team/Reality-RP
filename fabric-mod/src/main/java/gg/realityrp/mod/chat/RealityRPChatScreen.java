package gg.realityrp.mod.chat;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.hud.HudChatTracker;
import gg.realityrp.mod.hud.HudChatTracker.ChatChannel;
import gg.realityrp.mod.hud.HudChatTracker.ChatEntry;
import gg.realityrp.mod.network.RealityRPNetworking;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Complete custom RealityRP chat interface replacing vanilla ChatScreen.
 * Supports Global, Local, PM, Group, and System views, timestamps, scrolling,
 * sent-message history, and full slash-command execution.
 */
public final class RealityRPChatScreen extends Screen {

    private final String initialText;
    private EditBox inputBox;
    private EditBox targetBox;

    private ChatChannel sendChannel = ChatChannel.GLOBAL;
    private ChatChannel filterChannel = null; // null = All messages
    private int scrollLines = 0;
    private int historyIndex = -1;
    private String draftBuffer = "";

    private int boxX;
    private int boxY;
    private int boxW;
    private int boxH;

    public RealityRPChatScreen(String initialText) {
        super(Component.literal("RealityRP Chat"));
        this.initialText = initialText == null ? "" : initialText;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        // Keep the live world cleanly visible behind the chat panel (no vanilla dirt/blur)
    }

    @Override
    protected void init() {
        clearWidgets();
        computeBounds();

        // Channel filter/send tabs above chat log
        int tabY = boxY - 22;
        int tabH = 18;
        int tabGap = 4;
        String[] labels = {"All", "Global", "Local", "PM", "Group"};
        ChatChannel[] channels = {null, ChatChannel.GLOBAL, ChatChannel.LOCAL, ChatChannel.PM, ChatChannel.GROUP};
        int curX = boxX;
        for (int i = 0; i < labels.length; i++) {
            ChatChannel targetCh = channels[i];
            boolean selected = (targetCh == null && filterChannel == null)
                    || (targetCh != null && sendChannel == targetCh && filterChannel == targetCh)
                    || (targetCh != null && filterChannel == null && sendChannel == targetCh);
            int tw = Math.max(42, this.font.width(labels[i]) + 14);
            addRenderableWidget(new RealityButton(
                    curX, tabY, tw, tabH,
                    Component.literal(labels[i]),
                    selected ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                    () -> selectChannelTab(targetCh)
            ));
            curX += tw + tabGap;
        }

        boolean needsTarget = (sendChannel == ChatChannel.PM || sendChannel == ChatChannel.GROUP);
        int inputY = boxY + boxH + 6;
        int targetW = needsTarget ? Math.min(115, boxW / 3) : 0;
        int msgX = needsTarget ? (boxX + targetW + 6) : boxX;
        int msgW = boxW - (needsTarget ? (targetW + 6) : 0) - 58;

        if (needsTarget) {
            String prevTarget = targetBox != null ? targetBox.getValue() : "";
            this.targetBox = new EditBox(this.font, boxX, inputY, targetW, 20, Component.literal("Target"));
            this.targetBox.setMaxLength(36);
            this.targetBox.setHint(Component.literal(sendChannel == ChatChannel.PM ? "Player..." : "Group ID..."));
            this.targetBox.setValue(prevTarget);
            addRenderableWidget(targetBox);
        } else {
            this.targetBox = null;
        }

        String prevInput = inputBox != null ? inputBox.getValue() : initialText;
        this.inputBox = new EditBox(this.font, msgX, inputY, Math.max(80, msgW), 20, Component.literal("Message"));
        this.inputBox.setMaxLength(450);
        this.inputBox.setHint(Component.literal("Type a message or /command..."));
        this.inputBox.setValue(prevInput);
        this.inputBox.moveCursorToEnd(false);
        addRenderableWidget(inputBox);

        addRenderableWidget(RealityButton.primary(boxX + boxW - 52, inputY, 52, 20, "Send", this::submitCurrentMessage));

        setInitialFocus(inputBox);
        setFocused(inputBox);
    }

    private void computeBounds() {
        HudConfig cfg = RealityRPClientMod.hudConfig();
        int w = cfg != null ? Math.max(260, Math.round(cfg.chatWidth() * 1.25f)) : 310;
        int h = cfg != null ? Math.max(120, Math.round(cfg.chatHeight() * 1.35f)) : 148;
        this.boxW = Math.min(this.width - 24, w);
        this.boxH = Math.min(this.height - 86, h);

        int offX = cfg != null ? cfg.chatOffsetX() : 0;
        int offY = cfg != null ? cfg.chatOffsetY() : 0;
        int baseX = 14 + offX;
        int baseY = this.height - 46 - boxH + offY;
        this.boxX = Math.max(10, Math.min(this.width - boxW - 10, baseX));
        this.boxY = Math.max(34, Math.min(this.height - boxH - 36, baseY));
    }

    private void selectChannelTab(ChatChannel ch) {
        if (ch == null) {
            this.filterChannel = null;
        } else {
            this.sendChannel = ch;
            this.filterChannel = (this.filterChannel == ch) ? null : ch;
        }
        this.scrollLines = 0;
        rebuildWidgets();
    }

    private void submitCurrentMessage() {
        if (inputBox == null) return;
        String text = inputBox.getValue().trim();
        if (text.isEmpty()) {
            onClose();
            return;
        }

        HudChatTracker.addSentHistory(text);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.connection != null) {
            if (text.startsWith("/")) {
                String cmd = text.substring(1).trim();
                if (!cmd.isEmpty()) {
                    mc.player.connection.sendCommand(cmd);
                }
            } else {
                String target = targetBox != null ? targetBox.getValue().trim() : "";
                RealityRPNetworking.sendChatSend(sendChannel.id, text, target);
            }
        }
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeBounds();
        HudConfig cfg = RealityRPClientMod.hudConfig();
        float opacity = cfg != null ? Math.max(0.65f, cfg.chatOpacity()) : 0.88f;

        RealityTheme.drawPanel(graphics, boxX, boxY, boxW, boxH, opacity, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);

        List<ChatEntry> entries = HudChatTracker.snapshotAll(filterChannel);
        List<RenderedLine> wrapped = buildWrappedLines(entries, boxW - 18);

        int lineStep = this.font.lineHeight + 3;
        int visibleCapacity = Math.max(1, (boxH - 12) / lineStep);
        int maxScroll = Math.max(0, wrapped.size() - visibleCapacity);
        scrollLines = Math.max(0, Math.min(maxScroll, scrollLines));

        int endIdx = wrapped.size() - scrollLines;
        int startIdx = Math.max(0, endIdx - visibleCapacity);

        if (wrapped.isEmpty()) {
            graphics.centeredText(this.font, "No messages yet. Press Enter to send.",
                    boxX + boxW / 2, boxY + boxH / 2 - 4, RealityTheme.TEXT_MUTED);
        } else {
            int y = boxY + boxH - 8 - this.font.lineHeight;
            for (int i = endIdx - 1; i >= startIdx; i--) {
                RenderedLine rl = wrapped.get(i);
                graphics.text(this.font, rl.seq(), boxX + 8, y, rl.color());
                y -= lineStep;
            }
        }

        // Scrollbar on right edge
        if (maxScroll > 0) {
            int trackX = boxX + boxW - 5;
            int trackY = boxY + 6;
            int trackH = boxH - 12;
            graphics.fill(trackX, trackY, trackX + 2, trackY + trackH, 0x44334155);
            int thumbH = Math.max(12, Math.round(trackH * ((float) visibleCapacity / wrapped.size())));
            float ratio = 1.0f - ((float) scrollLines / maxScroll);
            int thumbY = trackY + Math.round((trackH - thumbH) * ratio);
            graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, RealityTheme.CYAN_ACCENT);
        }

        // Active input frame glow
        int inputY = boxY + boxH + 6;
        graphics.outline(boxX - 1, inputY - 1, boxW + 2, 22, RealityTheme.BORDER_SUBTLE);

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    private record RenderedLine(FormattedCharSequence seq, int color) {}

    private List<RenderedLine> buildWrappedLines(List<ChatEntry> entries, int maxWidth) {
        List<RenderedLine> out = new ArrayList<>();
        for (ChatEntry e : entries) {
            String prefix = "[" + e.timeLabel() + "] [" + e.channel().tag + "] ";
            String full = e.channel() == ChatChannel.SYSTEM
                    ? (prefix + e.message())
                    : (prefix + e.senderDisplay() + ": " + e.message());
            List<FormattedCharSequence> lines = this.font.split(Component.literal(full), maxWidth);
            for (int i = 0; i < lines.size(); i++) {
                int col = (i == 0) ? e.channel().color : RealityTheme.TEXT_PRIMARY;
                out.add(new RenderedLine(lines.get(i), col));
            }
        }
        return out;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            submitCurrentMessage();
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_UP) {
            scrollLines += 5;
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) {
            scrollLines = Math.max(0, scrollLines - 5);
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP && inputBox != null && inputBox.isFocused()) {
            navigateSentHistory(-1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_DOWN && inputBox != null && inputBox.isFocused()) {
            navigateSentHistory(1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB && inputBox != null && inputBox.isFocused()) {
            handleTabComplete();
            return true;
        }
        return super.keyPressed(event);
    }

    private void navigateSentHistory(int dir) {
        List<String> hist = HudChatTracker.sentHistory();
        if (hist.isEmpty()) return;
        if (historyIndex == -1) {
            draftBuffer = inputBox.getValue();
            if (dir < 0) historyIndex = hist.size() - 1;
            else return;
        } else {
            historyIndex += dir;
        }

        if (historyIndex < 0) {
            historyIndex = 0;
        } else if (historyIndex >= hist.size()) {
            historyIndex = -1;
            inputBox.setValue(draftBuffer);
            return;
        }
        inputBox.setValue(hist.get(historyIndex));
        inputBox.moveCursorToEnd(false);
    }

    private void handleTabComplete() {
        if (inputBox == null) return;
        String val = inputBox.getValue();
        int lastSpace = val.lastIndexOf(' ');
        String token = lastSpace >= 0 ? val.substring(lastSpace + 1) : val;
        if (token.startsWith("/")) {
            List<String> commonCmds = List.of("/phone", "/identity", "/balance", "/wallet", "/bank", "/deposit", "/withdraw", "/pay", "/link");
            for (String c : commonCmds) {
                if (c.startsWith(token.toLowerCase())) {
                    inputBox.setValue((lastSpace >= 0 ? val.substring(0, lastSpace + 1) : "") + c + " ");
                    inputBox.moveCursorToEnd(false);
                    return;
                }
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || token.isEmpty()) return;
        for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
            String name = info.getProfile().name();
            if (name != null && name.toLowerCase().startsWith(token.toLowerCase())) {
                inputBox.setValue((lastSpace >= 0 ? val.substring(0, lastSpace + 1) : "") + name + " ");
                inputBox.moveCursorToEnd(false);
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0) {
            scrollLines = Math.max(0, scrollLines + (scrollY > 0 ? 2 : -2));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(null);
    }
}
