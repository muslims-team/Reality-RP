package gg.realityrp.mod.mixin;

import gg.realityrp.mod.hud.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slot.class)
public abstract class SlotMixin implements SlotAccess {

    @Shadow
    @Final
    @Mutable
    public int x;

    @Shadow
    @Final
    @Mutable
    public int y;

    @Unique
    private boolean realityrpHidden = false;

    @Override
    public void realityrp$setPos(int x, int y) {
        this.x = x;
        this.y = y;
    }

    @Override
    public void realityrp$setHidden(boolean hidden) {
        this.realityrpHidden = hidden;
    }

    @Inject(method = "isActive", at = @At("HEAD"), cancellable = true)
    private void realityrp$hideInactiveSlot(CallbackInfoReturnable<Boolean> cir) {
        if (this.realityrpHidden) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void realityrp$disallowHiddenPlace(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (this.realityrpHidden) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void realityrp$disallowHiddenPickup(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (this.realityrpHidden) {
            cir.setReturnValue(false);
        }
    }
}
