package gg.realityrp.mod.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import gg.realityrp.mod.hud.FiveSlotHotbarRenderer;
import gg.realityrp.mod.hud.SlotAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> {

    protected InventoryScreenMixin(InventoryMenu menu, net.minecraft.client.gui.screens.recipebook.RecipeBookComponent<?> recipeBook, Inventory playerInventory, Component title) {
        super(menu, recipeBook, playerInventory, title);
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void realityrp$relocateHotbarToRightColumn(CallbackInfo ci) {
        if (this.menu == null || this.menu.slots.size() < 45) {
            return;
        }
        // Hotbar slots live at InventoryMenu indices 36..44 (container slots 0..8).
        // Slots 0..4 move vertically onto the right side of the inventory; slots 5..8 are hidden.
        for (int i = 0; i < 9; i++) {
            Slot slot = this.menu.slots.get(36 + i);
            SlotAccess access = (SlotAccess) slot;
            if (i < FiveSlotHotbarRenderer.SLOT_COUNT) {
                access.realityrp$setPos(184, 38 + i * 18);
                access.realityrp$setHidden(false);
            } else {
                access.realityrp$setPos(-2000, -2000);
                access.realityrp$setHidden(true);
            }
        }
    }

    @Redirect(
            method = "extractBackground",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"
            )
    )
    private void realityrp$drawInventoryWithoutBottomHotbar(
            GuiGraphicsExtractor graphics,
            RenderPipeline pipeline,
            Identifier texture,
            int x,
            int y,
            float u,
            float v,
            int w,
            int h,
            int texW,
            int texH
    ) {
        // Draw crafting + player preview + armor + 27-slot backpack (skip bottom 9-slot hotbar at v=139..159)
        graphics.blit(pipeline, texture, x, y, 0.0f, 0.0f, w, 139, texW, texH);
        // Stitch original bottom border strip cleanly underneath the 27-slot backpack
        graphics.blit(pipeline, texture, x, y + 139, 0.0f, 159.0f, w, 7, texW, texH);

        // Draw vertical 5-slot hotbar side panel on the right edge of the inventory
        int panelX = x + 178;
        int panelY = y + 32;
        int panelW = 28;
        int panelH = 102;

        // Classic Minecraft beveled GUI panel border
        graphics.fill(panelX + 1, panelY, panelX + panelW - 1, panelY + panelH, 0xFF000000);
        graphics.fill(panelX, panelY + 1, panelX + panelW, panelY + panelH - 1, 0xFF000000);
        // Inner light-grey surface
        graphics.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + panelH - 1, 0xFFC6C6C6);
        // Top-left white bevel highlight
        graphics.fill(panelX + 1, panelY + 1, panelX + panelW - 2, panelY + 3, 0xFFFFFFFF);
        graphics.fill(panelX + 1, panelY + 1, panelX + 3, panelY + panelH - 2, 0xFFFFFFFF);
        // Bottom-right dark bevel shadow
        graphics.fill(panelX + 2, panelY + panelH - 3, panelX + panelW - 1, panelY + panelH - 1, 0xFF555555);
        graphics.fill(panelX + panelW - 3, panelY + 2, panelX + panelW - 1, panelY + panelH - 1, 0xFF555555);

        Minecraft mc = Minecraft.getInstance();
        int selectedSlot = mc.player != null ? mc.player.getInventory().getSelectedSlot() : -1;

        for (int i = 0; i < FiveSlotHotbarRenderer.SLOT_COUNT; i++) {
            int fx = x + 183;
            int fy = y + 37 + i * 18;
            // Classic 18x18 recessed MC inventory slot
            graphics.fill(fx, fy, fx + 18, fy + 18, 0xFF8B8B8B);
            graphics.fill(fx, fy, fx + 17, fy + 1, 0xFF373737);
            graphics.fill(fx, fy, fx + 1, fy + 17, 0xFF373737);
            graphics.fill(fx + 1, fy + 17, fx + 18, fy + 18, 0xFFFFFFFF);
            graphics.fill(fx + 17, fy + 1, fx + 18, fy + 18, 0xFFFFFFFF);

            if (i == selectedSlot) {
                graphics.outline(fx, fy, 18, 18, 0xFFFBBF24);
            }
        }
    }
}
