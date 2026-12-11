package gg.realityrp.mod.hud;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.hud.RealityRPHudRenderer.ElemBounds;
import gg.realityrp.mod.hud.RealityRPHudRenderer.HudSection;
import gg.realityrp.mod.ui.theme.RealityButton;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public final class HudLayoutEditorScreen extends Screen {

    private static final int COLLISION_GAP = 4;
    private static final int SCREEN_EDGE_PAD = 4;

    private record Rect(int x, int y, int w, int h) {
        boolean intersects(int ox, int oy, int ow, int oh, int gap) {
            return ox < (x + w + gap)
                    && (ox + ow + gap) > x
                    && oy < (y + h + gap)
                    && (oy + oh + gap) > y;
        }
    }

    private final Screen parent;
    private final HudConfig config;
    private final RealityRPHudRenderer hudRenderer;

    private HudSection selectedSection = HudSection.WALLET;
    private boolean draggingMove = false;
    private boolean draggingResize = false;
    private double dragStartMouseX;
    private double dragStartMouseY;
    private double dragAnchorInElemX;
    private double dragAnchorInElemY;
    private float dragStartScale;

    public HudLayoutEditorScreen(Screen parent, HudConfig config, RealityRPHudRenderer hudRenderer) {
        super(Component.literal("RealityRP — HUD Layout Editor"));
        this.parent = parent;
        this.config = config;
        this.hudRenderer = hudRenderer;
    }

    @Override
    protected void init() {
        clearWidgets();
        int barW = Math.min(340, this.width - 20);
        int startX = (this.width - barW) / 2;
        int btnW = (barW - 6) / 2;

        addRenderableWidget(RealityButton.secondary(startX, 26, btnW, 18, "Reset Selected", this::resetSelected));
        addRenderableWidget(RealityButton.primary(startX + btnW + 6, 26, btnW, 18, "Done & Save", this::onClose));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.fill(0, 0, this.width, this.height, 0x38060A14);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();

        int cx = this.width / 2;
        int cy = this.height / 2;
        graphics.fill(cx, 52, cx + 1, this.height - 6, 0x2294A3B8);
        graphics.fill(6, cy, this.width - 6, cy + 1, 0x2294A3B8);

        hudRenderer.renderHud(graphics, mc, true);

        // Draw Bottom-Center 5-Slot Hotbar + Protected Zone outline so user sees reserved space
        FiveSlotHotbarRenderer.renderPreview(graphics, mc, config);
        ElemBounds hotbarZone = FiveSlotHotbarRenderer.computeReservedBounds(this.width, this.height, config);
        graphics.outline(hotbarZone.x() - 2, hotbarZone.y() - 2, hotbarZone.width() + 4, hotbarZone.height() + 4, 0x77F43F5E);
        String hotbarLabel = "Hotbar (Locked)";
        int hlw = this.font.width(hotbarLabel);
        graphics.text(this.font, hotbarLabel, hotbarZone.x() + (hotbarZone.width() - hlw) / 2, hotbarZone.y() - 12, 0xBBFDA4AF);

        for (HudSection sec : HudSection.values()) {
            ElemBounds b = hudRenderer.computeBounds(sec, this.font, this.width, this.height);
            boolean isSelected = sec == selectedSection;
            boolean hovered = b.contains(mouseX, mouseY) || b.isResizeHandle(mouseX, mouseY);

            int outlineColor = isSelected ? RealityTheme.CYAN_ACCENT : (hovered ? RealityTheme.BLUE_BRIGHT : 0x5594A3B8);
            graphics.outline(b.x() - 2, b.y() - 2, b.width() + 4, b.height() + 4, outlineColor);

            String tag = sec.label() + " " + String.format("%.2fx", getScale(sec));
            int tagW = this.font.width(tag) + 6;
            int tagY = b.y() > 64 ? b.y() - 13 : b.y() + b.height() + 4;
            graphics.fill(b.x() - 2, tagY, b.x() - 2 + tagW, tagY + 11, isSelected ? 0xDD102442 : 0xAA08111F);
            graphics.text(this.font, tag, b.x() + 1, tagY + 2, isSelected ? 0xFF7DD3FC : 0xFFCBD5E1);

            if (isSelected) {
                int hx = b.x() + b.width() - 3;
                int hy = b.y() + b.height() - 3;
                graphics.fill(hx, hy, hx + 7, hy + 7, RealityTheme.CYAN_ACCENT);
                graphics.outline(hx - 1, hy - 1, 9, 9, 0xFF060D19);
            }
        }

        int barW = Math.min(340, this.width - 20);
        int startX = (this.width - barW) / 2;
        RealityTheme.drawPanel(graphics, startX - 6, 4, barW + 12, 44, 0.94f, RealityTheme.BORDER_BLUE, RealityTheme.CYAN_ACCENT);

        String header = "Selected: " + selectedSection.label() + "  |  Drag = Move (No Overlap)  |  Corner/Scroll = Scale";
        graphics.centeredText(this.font, this.font.plainSubstrByWidth(header, barW), this.width / 2, 10, 0xFFF8FAFC);

        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (event.button() != 0) {
            return false;
        }

        double mx = event.x();
        double my = event.y();

        ElemBounds selBounds = hudRenderer.computeBounds(selectedSection, this.font, this.width, this.height);
        if (selBounds.isResizeHandle(mx, my)) {
            this.draggingResize = true;
            this.draggingMove = false;
            this.dragStartMouseX = mx;
            this.dragStartMouseY = my;
            this.dragStartScale = getScale(selectedSection);
            return true;
        }

        HudSection[] order = {
                HudSection.LEVEL,
                HudSection.LOCATION,
                HudSection.HEALTH,
                HudSection.HUNGER,
                HudSection.THIRST,
                HudSection.CHAT,
                HudSection.WALLET,
                HudSection.BANK
        };
        for (HudSection sec : order) {
            ElemBounds b = hudRenderer.computeBounds(sec, this.font, this.width, this.height);
            if (b.contains(mx, my) || b.isResizeHandle(mx, my)) {
                this.selectedSection = sec;
                if (b.isResizeHandle(mx, my)) {
                    this.draggingResize = true;
                    this.draggingMove = false;
                    this.dragStartScale = getScale(sec);
                } else {
                    this.draggingMove = true;
                    this.draggingResize = false;
                    this.dragAnchorInElemX = mx - b.x();
                    this.dragAnchorInElemY = my - b.y();
                }
                this.dragStartMouseX = mx;
                this.dragStartMouseY = my;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingResize) {
            double deltaDiag = ((event.x() - dragStartMouseX) + (event.y() - dragStartMouseY)) * 0.0065;
            applyScaleCollisionSafe(selectedSection, dragStartScale + (float) deltaDiag);
            return true;
        }
        if (draggingMove) {
            ElemBounds cur = hudRenderer.computeBounds(selectedSection, this.font, this.width, this.height);
            int targetX = (int) Math.round(event.x() - dragAnchorInElemX);
            int targetY = (int) Math.round(event.y() - dragAnchorInElemY);
            applyNonOverlappingScreenPos(selectedSection, targetX, targetY, cur.width(), cur.height());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingMove || draggingResize) {
            draggingMove = false;
            draggingResize = false;
            config.save();
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        for (HudSection sec : HudSection.values()) {
            ElemBounds b = hudRenderer.computeBounds(sec, this.font, this.width, this.height);
            if (b.contains(mouseX, mouseY)) {
                this.selectedSection = sec;
                break;
            }
        }
        if (verticalAmount != 0.0) {
            float step = verticalAmount > 0 ? 0.05f : -0.05f;
            applyScaleCollisionSafe(selectedSection, getScale(selectedSection) + step);
            config.save();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void applyScaleCollisionSafe(HudSection sec, float candidateScale) {
        float prevScale = getScale(sec);
        int prevOffX = getOffsetX(sec);
        int prevOffY = getOffsetY(sec);

        setScale(sec, candidateScale);
        ElemBounds after = hudRenderer.computeBounds(sec, this.font, this.width, this.height);
        List<Rect> obstacles = collectObstacles(sec);
        if (!hasCollision(after.x(), after.y(), after.width(), after.height(), obstacles)) {
            return;
        }

        // Try small clean nudge away from nearby obstacles so scaling near a border still feels smooth
        int[] snapped = resolveNonOverlappingPos(after.x(), after.y(), after.width(), after.height(), obstacles);
        double distSq = (double) (snapped[0] - after.x()) * (snapped[0] - after.x())
                + (double) (snapped[1] - after.y()) * (snapped[1] - after.y());
        if (distSq <= 42.0 * 42.0) {
            applyScreenPosAsOffsets(sec, snapped[0], snapped[1]);
        } else {
            // Revert scale if surrounded with no room to grow
            setScale(sec, prevScale);
            setOffsets(sec, prevOffX, prevOffY);
        }
    }

    private void applyNonOverlappingScreenPos(HudSection sec, int targetX, int targetY, int w, int h) {
        List<Rect> obstacles = collectObstacles(sec);
        int[] pos = resolveNonOverlappingPos(targetX, targetY, w, h, obstacles);
        applyScreenPosAsOffsets(sec, pos[0], pos[1]);
    }

    private void applyScreenPosAsOffsets(HudSection sec, int screenX, int screenY) {
        float fit = RealityRPHudRenderer.computeUiFitScale(this.width, this.height);
        int baseX = hudRenderer.defaultOffsetBaseX(sec, this.font, this.width, this.height);
        int baseY = hudRenderer.defaultOffsetBaseY(sec, this.font, this.width, this.height);
        int offX = Math.round((screenX - baseX) / fit);
        int offY = Math.round((screenY - baseY) / fit);
        setOffsets(sec, offX, offY);
    }

    private List<Rect> collectObstacles(HudSection exclude) {
        List<Rect> obstacles = new ArrayList<>();
        for (HudSection sec : HudSection.values()) {
            if (sec == exclude) continue;
            ElemBounds b = hudRenderer.computeBounds(sec, this.font, this.width, this.height);
            obstacles.add(new Rect(b.x(), b.y(), b.width(), b.height()));
        }

        // Protected Hotbar zone (Bottom-Center)
        ElemBounds hotbar = FiveSlotHotbarRenderer.computeReservedBounds(this.width, this.height, config);
        obstacles.add(new Rect(hotbar.x(), hotbar.y(), hotbar.width(), hotbar.height()));

        // Protected Editor Toolbar zone (Top-Center)
        int barW = Math.min(340, this.width - 20);
        int barX = (this.width - barW) / 2 - 6;
        obstacles.add(new Rect(barX, 4, barW + 12, 44));

        return obstacles;
    }

    private boolean hasCollision(int x, int y, int w, int h, List<Rect> obstacles) {
        if (x < SCREEN_EDGE_PAD || y < SCREEN_EDGE_PAD
                || x + w > this.width - SCREEN_EDGE_PAD
                || y + h > this.height - SCREEN_EDGE_PAD) {
            return true;
        }
        for (Rect obs : obstacles) {
            if (obs.intersects(x, y, w, h, COLLISION_GAP)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds the nearest non-overlapping position to (targetX, targetY) smoothly so dragging over
     * any other HUD widget or protected zone teleports cleanly to the closest open side to the cursor.
     */
    private int[] resolveNonOverlappingPos(int targetX, int targetY, int w, int h, List<Rect> obstacles) {
        int maxX = Math.max(SCREEN_EDGE_PAD, this.width - w - SCREEN_EDGE_PAD);
        int maxY = Math.max(SCREEN_EDGE_PAD, this.height - h - SCREEN_EDGE_PAD);
        int tx = Math.max(SCREEN_EDGE_PAD, Math.min(maxX, targetX));
        int ty = Math.max(SCREEN_EDGE_PAD, Math.min(maxY, targetY));

        if (!hasCollision(tx, ty, w, h, obstacles)) {
            return new int[]{tx, ty};
        }

        int bestX = tx;
        int bestY = ty;
        double bestDistSq = Double.MAX_VALUE;

        // Pass 1: Push candidates around each obstacle + Pass 2: 2nd-hop around overlapping neighbors
        List<int[]> seeds = new ArrayList<>();
        seeds.add(new int[]{tx, ty});
        for (Rect obs : obstacles) {
            if (obs.intersects(tx, ty, w, h, COLLISION_GAP)) {
                addObstacleEdgeCandidates(seeds, obs, tx, ty, w, h, maxX, maxY);
            }
        }

        // Expand seeds across adjacent obstacles so tight clusters (Wallet+Bank, Health+Hunger+Thirst) slide cleanly
        List<int[]> expanded = new ArrayList<>(seeds);
        for (int[] s : seeds) {
            for (Rect obs : obstacles) {
                if (obs.intersects(s[0], s[1], w, h, COLLISION_GAP)) {
                    addObstacleEdgeCandidates(expanded, obs, tx, ty, w, h, maxX, maxY);
                }
            }
        }

        for (int[] c : expanded) {
            int cx = Math.max(SCREEN_EDGE_PAD, Math.min(maxX, c[0]));
            int cy = Math.max(SCREEN_EDGE_PAD, Math.min(maxY, c[1]));
            if (!hasCollision(cx, cy, w, h, obstacles)) {
                double d2 = (double) (cx - tx) * (cx - tx) + (double) (cy - ty) * (cy - ty);
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    bestX = cx;
                    bestY = cy;
                }
            }
        }

        // Pass 3: Fine ring search near cursor if cluster edges still blocked
        int maxRadius = Math.max(this.width, this.height);
        int step = 8;
        for (int r = step; r <= maxRadius; r += step) {
            if (bestDistSq <= (double) r * r) {
                break;
            }
            int samples = Math.max(12, Math.min(48, (int) Math.ceil((2.0 * Math.PI * r) / step)));
            for (int k = 0; k < samples; k++) {
                double ang = (2.0 * Math.PI * k) / samples;
                int cx = Math.max(SCREEN_EDGE_PAD, Math.min(maxX, tx + (int) Math.round(Math.cos(ang) * r)));
                int cy = Math.max(SCREEN_EDGE_PAD, Math.min(maxY, ty + (int) Math.round(Math.sin(ang) * r)));
                if (!hasCollision(cx, cy, w, h, obstacles)) {
                    double d2 = (double) (cx - tx) * (cx - tx) + (double) (cy - ty) * (cy - ty);
                    if (d2 < bestDistSq) {
                        bestDistSq = d2;
                        bestX = cx;
                        bestY = cy;
                    }
                }
            }
        }

        return new int[]{bestX, bestY};
    }

    private static void addObstacleEdgeCandidates(
            List<int[]> out,
            Rect obs,
            int tx,
            int ty,
            int w,
            int h,
            int maxX,
            int maxY
    ) {
        int left = Math.max(SCREEN_EDGE_PAD, Math.min(maxX, obs.x() - COLLISION_GAP - w));
        int right = Math.max(SCREEN_EDGE_PAD, Math.min(maxX, obs.x() + obs.w() + COLLISION_GAP));
        int top = Math.max(SCREEN_EDGE_PAD, Math.min(maxY, obs.y() - COLLISION_GAP - h));
        int bottom = Math.max(SCREEN_EDGE_PAD, Math.min(maxY, obs.y() + obs.h() + COLLISION_GAP));

        out.add(new int[]{left, ty});
        out.add(new int[]{right, ty});
        out.add(new int[]{tx, top});
        out.add(new int[]{tx, bottom});
        out.add(new int[]{left, top});
        out.add(new int[]{right, top});
        out.add(new int[]{left, bottom});
        out.add(new int[]{right, bottom});
    }

    private void resetSelected() {
        switch (selectedSection) {
            case LEVEL -> config.resetLevelTransform();
            case LOCATION -> config.resetLocationTransform();
            case WALLET -> config.resetWalletTransform();
            case BANK -> config.resetBankTransform();
            case HEALTH -> config.resetHealthTransform();
            case HUNGER -> config.resetHungerTransform();
            case THIRST -> config.resetThirstTransform();
            case CHAT -> config.resetChatTransform();
        }
        config.save();
    }

    private float getScale(HudSection sec) {
        return switch (sec) {
            case LEVEL -> config.levelScale();
            case LOCATION -> config.locationScale();
            case WALLET -> config.walletScale();
            case BANK -> config.bankScale();
            case HEALTH -> config.healthScale();
            case HUNGER -> config.hungerScale();
            case THIRST -> config.thirstScale();
            case CHAT -> config.chatScale();
        };
    }

    private void setScale(HudSection sec, float value) {
        switch (sec) {
            case LEVEL -> config.setLevelScale(value);
            case LOCATION -> config.setLocationScale(value);
            case WALLET -> config.setWalletScale(value);
            case BANK -> config.setBankScale(value);
            case HEALTH -> config.setHealthScale(value);
            case HUNGER -> config.setHungerScale(value);
            case THIRST -> config.setThirstScale(value);
            case CHAT -> config.setChatScale(value);
        }
    }

    private int getOffsetX(HudSection sec) {
        return switch (sec) {
            case LEVEL -> config.levelOffsetX();
            case LOCATION -> config.locationOffsetX();
            case WALLET -> config.walletOffsetX();
            case BANK -> config.bankOffsetX();
            case HEALTH -> config.healthOffsetX();
            case HUNGER -> config.hungerOffsetX();
            case THIRST -> config.thirstOffsetX();
            case CHAT -> config.chatOffsetX();
        };
    }

    private int getOffsetY(HudSection sec) {
        return switch (sec) {
            case LEVEL -> config.levelOffsetY();
            case LOCATION -> config.locationOffsetY();
            case WALLET -> config.walletOffsetY();
            case BANK -> config.bankOffsetY();
            case HEALTH -> config.healthOffsetY();
            case HUNGER -> config.hungerOffsetY();
            case THIRST -> config.thirstOffsetY();
            case CHAT -> config.chatOffsetY();
        };
    }

    private void setOffsets(HudSection sec, int x, int y) {
        switch (sec) {
            case LEVEL -> {
                config.setLevelOffsetX(x);
                config.setLevelOffsetY(y);
            }
            case LOCATION -> {
                config.setLocationOffsetX(x);
                config.setLocationOffsetY(y);
            }
            case WALLET -> {
                config.setWalletOffsetX(x);
                config.setWalletOffsetY(y);
            }
            case BANK -> {
                config.setBankOffsetX(x);
                config.setBankOffsetY(y);
            }
            case HEALTH -> {
                config.setHealthOffsetX(x);
                config.setHealthOffsetY(y);
            }
            case HUNGER -> {
                config.setHungerOffsetX(x);
                config.setHungerOffsetY(y);
            }
            case THIRST -> {
                config.setThirstOffsetX(x);
                config.setThirstOffsetY(y);
            }
            case CHAT -> {
                config.setChatOffsetX(x);
                config.setChatOffsetY(y);
            }
        }
    }

    @Override
    public void onClose() {
        config.save();
        if (RealityRPClientMod.settings() != null) {
            RealityRPClientMod.settings().syncToServer();
        }
        Minecraft.getInstance().setScreen(parent);
    }
}
