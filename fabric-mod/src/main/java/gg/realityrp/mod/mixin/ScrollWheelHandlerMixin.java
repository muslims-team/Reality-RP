package gg.realityrp.mod.mixin;

import net.minecraft.client.ScrollWheelHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ScrollWheelHandler.class)
public abstract class ScrollWheelHandlerMixin {

    @ModifyVariable(method = "getNextScrollWheelSelection", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private static int realityrp$limitHotbarScrollSize(int selectionSize) {
        return selectionSize == 9 ? 5 : selectionSize;
    }
}
