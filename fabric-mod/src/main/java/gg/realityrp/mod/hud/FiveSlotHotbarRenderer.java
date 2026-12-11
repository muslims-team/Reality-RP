package gg.realityrp.mod.hud;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.ui.CharacterScreenBase;
import gg.realityrp.mod.chat.RealityRPChatScreen;
import gg.realityrp.mod.config.HudConfig;
import gg.realityrp.mod.ui.GlobalSettingsScreen;
import gg.realityrp.mod.ui.IdentityCardScreen;
import gg.realityrp.mod.ui.SmartphoneScreen;
import gg.realityrp.mod.ui.theme.RealityTheme;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class FiveSlotHotbarRenderer implements HudElement {

    public static final int SLOT_COUNT = 5;
    private static final int SLOT_SIZE = 20;
    private static final int SLOT_GAP = 3;
    private static final int BAR_PAD = 4;
    private static final int BAR_WIDTH = SLOT_COUNT * SLOT_SIZE + (SLOT_COUNT - 1) * SLOT_GAP + BAR_PAD * 2; // 120px
    private static final int BAR_HEIGHT = 26;

    private final HudConfig config;
    private final HudState state;

    public FiveSlotHotbarRenderer(HudConfig config, HudState state) {
        this.config = config;
        this.state = state;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        if (mc.screen instanceof HudLayoutEditorScreen
                || mc.screen instanceof CharacterScreenBase
                || mc.screen instanceof GlobalSettingsScreen
                || mc.screen instanceof IdentityCardScreen
                || mc.screen instanceof SmartphoneScreen) {
            return;
        }
        if (!(mc.getCameraEntity() instanceof Player player)) return;

        float progress = (mc.screen instanceof RealityRPChatScreen) ? 1.0f : state.hotbarEasedProgress();
        if (config.hotbarTabOnly() && progress <= 0.01f && !(mc.screen instanceof RealityRPChatScreen)) {
            return;
        }

        renderHotbarInternal(graphics, mc, config, player, progress);
    }

    public static void renderPreview(GuiGraphicsExtractor graphics, Minecraft mc, HudConfig config) {
        Player player = mc.getCameraEntity() instanceof Player p ? p : mc.player;
        renderHotbarInternal(graphics, mc, config, player, 1.0f);
    }

    public static RealityRPHudRenderer.ElemBounds computeReservedBounds(int screenW, int screenH, HudConfig config) {
        float fit = RealityRPHudRenderer.computeUiFitScale(screenW, screenH);
        float scale = config.hotbarScale() * fit;
        int scaledW = Math.round(BAR_WIDTH * scale);
        int scaledH = Math.round(BAR_HEIGHT * scale);
        int x = (screenW - scaledW) / 2;
        int y = screenH - scaledH - Math.round(6 * fit);
        return new RealityRPHudRenderer.ElemBounds(x, y, scaledW, scaledH, BAR_WIDTH, BAR_HEIGHT, scale);
    }

    private static void renderHotbarInternal(
            GuiGraphicsExtractor graphics,
            Minecraft mc,
            HudConfig config,
            Player player,
            float progress
    ) {
        float fit = RealityRPHudRenderer.computeUiFitScale(graphics.guiWidth(), graphics.guiHeight());
        float scale = config.hotbarScale() * fit;
        float scaledW = BAR_WIDTH * scale;
        float scaledH = BAR_HEIGHT * scale;

        float startX = (graphics.guiWidth() - scaledW) * 0.5f;
        float barY = graphics.guiHeight() - scaledH - Math.round(6 * fit);
        float slideY = config.hotbarTabOnly() ? (1.0f - progress) * (scaledH + 20.0f) : 0.0f;
        float opacity = config.hudOpacity() * progress;

        graphics.pose().pushMatrix();
        graphics.pose().translate(startX, barY + slideY);
        graphics.pose().scale(scale, scale);

        // RealityRP Blue glass hotbar chassis
        RealityTheme.drawPanel(graphics, 0, 0, BAR_WIDTH, BAR_HEIGHT, opacity, RealityTheme.BORDER_SUBTLE, RealityTheme.BLUE_PRIMARY);

        int selected = 0;
        if (player != null) {
            Inventory inv = player.getInventory();
            selected = Math.max(0, Math.min(SLOT_COUNT - 1, inv.getSelectedSlot()));

            // Offhand slot in matching blue glass
            ItemStack offhand = player.getOffhandItem();
            if (!offhand.isEmpty()) {
                HumanoidArm offArm = player.getMainArm().getOpposite();
                int offX = offArm == HumanoidArm.LEFT ? -28 : BAR_WIDTH + 6;
                RealityTheme.drawPanel(graphics, offX, 1, 22, 24, opacity, RealityTheme.BORDER_SUBTLE, 0);
                graphics.item(player, offhand, offX + 3, 5, 10);
                graphics.itemDecorations(mc.font, offhand, offX + 3, 5);
            }

            for (int i = 0; i < SLOT_COUNT; i++) {
                int sx = BAR_PAD + i * (SLOT_SIZE + SLOT_GAP);
                int sy = 3;
                boolean isSel = (i == selected);
                int slotBg = isSel ? RealityTheme.withAlpha(0xFF16325C, opacity) : RealityTheme.withAlpha(0xFF0A1424, opacity);
                int slotBorder = isSel ? RealityTheme.withAlpha(RealityTheme.CYAN_ACCENT, progress) : RealityTheme.withAlpha(0xFF1C304F, opacity);
                graphics.fill(sx, sy, sx + SLOT_SIZE, sy + SLOT_SIZE, slotBg);
                graphics.outline(sx, sy, SLOT_SIZE, SLOT_SIZE, slotBorder);
                if (isSel) {
                    graphics.fill(sx + 2, sy + SLOT_SIZE - 2, sx + SLOT_SIZE - 2, sy + SLOT_SIZE, RealityTheme.withAlpha(RealityTheme.CYAN_ACCENT, progress));
                }

                ItemStack stack = inv.getItem(i);
                if (!stack.isEmpty()) {
                    graphics.item(player, stack, sx + 2, sy + 2, i + 1);
                    graphics.itemDecorations(mc.font, stack, sx + 2, sy + 2);
                }
            }
        }

        graphics.pose().popMatrix();
    }
}
