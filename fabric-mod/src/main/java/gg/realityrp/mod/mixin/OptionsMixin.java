package gg.realityrp.mod.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import gg.realityrp.mod.hud.FiveSlotHotbarRenderer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Options.class)
public abstract class OptionsMixin {

    @Shadow
    @Final
    public KeyMapping[] keyHotbarSlots;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void realityrp$unbindDisabledHotbarKeys(CallbackInfo ci) {
        if (this.keyHotbarSlots == null) return;
        for (int i = FiveSlotHotbarRenderer.SLOT_COUNT; i < this.keyHotbarSlots.length; i++) {
            this.keyHotbarSlots[i].setKey(InputConstants.UNKNOWN);
        }
        KeyMapping.resetMapping();
    }
}
