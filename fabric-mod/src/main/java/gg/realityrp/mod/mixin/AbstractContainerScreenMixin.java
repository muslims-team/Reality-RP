package gg.realityrp.mod.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {

    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void realityrp$allowClickOnRightHotbarColumn(
            double mouseX,
            double mouseY,
            int guiLeft,
            int guiTop,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if ((Object) this instanceof InventoryScreen) {
            if (mouseX >= guiLeft + 178 && mouseX <= guiLeft + 206
                    && mouseY >= guiTop + 32 && mouseY <= guiTop + 134) {
                cir.setReturnValue(false);
            }
        }
    }
}
