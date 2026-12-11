package gg.realityrp.mod.ui;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.ServerUpdatesStore;
import gg.realityrp.mod.character.ServerUpdatesStore.UpdatePost;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

public final class UpdatesModalScreen extends Screen {

    private final Screen parent;
    private final ServerUpdatesStore store;
    private String categoryFilter = "all";
    private int selectedIndex = 0;
    private int listScroll = 0;
    private int contentScroll = 0;

    private int modalX, modalY, modalW, modalH;
    private int leftW, listY, listH, rightX, rightW;

    public UpdatesModalScreen(Screen parent, ServerUpdatesStore store) {
        super(Component.literal("RealityRP — Server Updates"));
        this.parent = parent;
        this.store = store;
        this.store.markRead();
        if (this.store.posts().isEmpty()) {
            this.store.fetchFromBackendAsync();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();

        int btnY = modalY + 34;
        String[] cats = {"all", "update", "announcement", "event"};
        String[] labels = {"All", "Updates", "News", "Events"};
        int x = modalX + 14;
        for (int i = 0; i < cats.length; i++) {
            String cat = cats[i];
            int bw = Math.max(46, this.font.width(labels[i]) + 14);
            boolean active = cat.equals(categoryFilter);
            addRenderableWidget(new RealityButton(
                    x, btnY, bw, 18,
                    Component.literal(labels[i]),
                    active ? RealityButton.Variant.PRIMARY : RealityButton.Variant.SECONDARY,
                    () -> {
                        this.categoryFilter = cat;
                        this.selectedIndex = 0;
                        this.listScroll = 0;
                        this.contentScroll = 0;
                        rebuildWidgets();
                    }
            ));
            x += bw + 5;
        }

        addRenderableWidget(RealityButton.secondary(modalX + modalW - 146, modalY + 10, 66, 18, "Refresh",
                () -> store.fetchFromBackendAsync().thenRun(() -> Minecraft.getInstance().execute(this::rebuildWidgets))));
        addRenderableWidget(RealityButton.danger(modalX + modalW - 74, modalY + 10, 60, 18, "Close", this::onClose));
    }

    private void computeLayout() {
        this.modalW = Math.min(540, this.width - 28);
        this.modalH = Math.min(300, this.height - 28);
        this.modalX = (this.width - modalW) / 2;
        this.modalY = (this.height - modalH) / 2;

        this.leftW = Math.max(150, (modalW * 38) / 100);
        this.listY = modalY + 58;
        this.listH = modalH - 72;
        this.rightX = modalX + 14 + leftW + 10;
        this.rightW = modalX + modalW - 14 - rightX;
    }

    private List<UpdatePost> filteredPosts() {
        List<UpdatePost> all = store.posts();
        if ("all".equals(categoryFilter)) return all;
        return all.stream().filter(p -> categoryFilter.equalsIgnoreCase(p.category())).toList();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0xA8030711);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        computeLayout();
        float opacity = RealityRPClientMod.settings() != null ? RealityRPClientMod.settings().uiOpacity() : 0.94f;
        RealityTheme.drawPanel(graphics, modalX, modalY, modalW, modalH, opacity, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);

        RealityTheme.drawBellIcon(graphics, modalX + 20, modalY + 19, RealityTheme.CYAN_ACCENT);
        graphics.text(this.font, "SERVER UPDATES & PATCH NOTES", modalX + 32, modalY + 14, RealityTheme.TEXT_PRIMARY);

        List<UpdatePost> list = filteredPosts();
        int listX = modalX + 14;
        RealityTheme.drawPanel(graphics, listX, listY, leftW, listH, 0.85f, RealityTheme.BORDER_SUBTLE, 0);
        RealityTheme.drawPanel(graphics, rightX, listY, rightW, listH, 0.85f, RealityTheme.BORDER_SUBTLE, 0);

        if (store.isLoading() && list.isEmpty()) {
            graphics.centeredText(this.font, "Loading server updates...", listX + leftW / 2, listY + listH / 2 - 4, RealityTheme.ICE_BLUE);
        } else if (list.isEmpty()) {
            String empty = store.lastError() != null ? store.lastError() : "No announcements published yet.";
            graphics.centeredText(this.font, this.font.plainSubstrByWidth(empty, leftW - 16),
                    listX + leftW / 2, listY + listH / 2 - 4, RealityTheme.TEXT_MUTED);
        } else {
            int rowH = 38;
            int maxRows = Math.max(1, (listH - 8) / rowH);
            listScroll = Math.max(0, Math.min(Math.max(0, list.size() - maxRows), listScroll));
            selectedIndex = Math.max(0, Math.min(list.size() - 1, selectedIndex));

            for (int i = 0; i < maxRows; i++) {
                int idx = listScroll + i;
                if (idx >= list.size()) break;
                UpdatePost post = list.get(idx);
                int ry = listY + 4 + i * rowH;
                boolean sel = idx == selectedIndex;
                boolean hov = mouseX >= listX + 4 && mouseX <= listX + leftW - 4 && mouseY >= ry && mouseY <= ry + rowH - 3;

                int bg = sel ? 0xDD173866 : (hov ? 0xCC112645 : 0x990A1528);
                int border = sel ? RealityTheme.CYAN_ACCENT : RealityTheme.BORDER_SUBTLE;
                graphics.fill(listX + 4, ry, listX + leftW - 4, ry + rowH - 3, bg);
                graphics.outline(listX + 4, ry, leftW - 8, rowH - 3, border);

                String catTag = post.category().toUpperCase();
                graphics.text(this.font, catTag + (post.pinned() ? " [PINNED]" : ""), listX + 10, ry + 5, RealityTheme.CYAN_ACCENT);
                graphics.text(this.font, this.font.plainSubstrByWidth(post.title(), leftW - 20), listX + 10, ry + 16, RealityTheme.TEXT_PRIMARY);
                String date = post.createdAt().length() >= 10 ? post.createdAt().substring(0, 10) : "";
                graphics.text(this.font, date, listX + 10, ry + 26, RealityTheme.TEXT_MUTED);
            }

            // Right side detail pane
            UpdatePost active = list.get(selectedIndex);
            int dx = rightX + 12;
            int dy = listY + 10;
            int dw = rightW - 24;

            RealityTheme.drawBadge(graphics, this.font, dx, dy, active.category().toUpperCase(),
                    0xCC15325E, RealityTheme.BORDER_BLUE, RealityTheme.ICE_BLUE);
            String date = active.createdAt().length() >= 10 ? active.createdAt().substring(0, 10) : "";
            String meta = active.authorName() + (date.isEmpty() ? "" : "  |  " + date);
            graphics.text(this.font, this.font.plainSubstrByWidth(meta, dw - 80), dx + 76, dy + 3, RealityTheme.TEXT_MUTED);

            List<FormattedCharSequence> titleLines = this.font.split(Component.literal(active.title()), dw);
            int ty = dy + 20;
            for (int i = 0; i < Math.min(2, titleLines.size()); i++) {
                graphics.text(this.font, titleLines.get(i), dx, ty, RealityTheme.TEXT_PRIMARY);
                ty += 12;
            }
            graphics.fill(dx, ty + 2, dx + dw, ty + 3, RealityTheme.BORDER_SUBTLE);

            String bodyText = (active.summary() != null && !active.summary().isBlank() ? active.summary() + "\n\n" : "")
                    + (active.content() != null ? active.content() : "");
            List<FormattedCharSequence> bodyLines = this.font.split(Component.literal(bodyText.trim()), dw);
            int bodyTop = ty + 10;
            int maxBodyLines = Math.max(1, (listY + listH - 10 - bodyTop) / 11);
            contentScroll = Math.max(0, Math.min(Math.max(0, bodyLines.size() - maxBodyLines), contentScroll));
            for (int i = 0; i < maxBodyLines; i++) {
                int bi = contentScroll + i;
                if (bi >= bodyLines.size()) break;
                graphics.text(this.font, bodyLines.get(bi), dx, bodyTop + i * 11, RealityTheme.TEXT_SECONDARY);
            }
        }

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() == 0) {
            int listX = modalX + 14;
            if (event.x() >= listX && event.x() <= listX + leftW && event.y() >= listY && event.y() <= listY + listH) {
                int rowH = 38;
                int rel = (int) (event.y() - (listY + 4));
                if (rel >= 0) {
                    int idx = listScroll + rel / rowH;
                    List<UpdatePost> list = filteredPosts();
                    if (idx >= 0 && idx < list.size()) {
                        selectedIndex = idx;
                        contentScroll = 0;
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int dir = scrollY > 0 ? -1 : 1;
        if (mouseX >= modalX + 14 && mouseX <= modalX + 14 + leftW) {
            listScroll = Math.max(0, listScroll + dir);
            return true;
        }
        if (mouseX >= rightX && mouseX <= rightX + rightW) {
            contentScroll = Math.max(0, contentScroll + dir * 2);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
