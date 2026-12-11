package gg.realityrp.mod.mixin;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.CharacterClientManager;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void realityrp$applyCharacterOutfitSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        CharacterClientManager mgr = RealityRPClientMod.characterManager();
        if (mgr == null) return;
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;
        PlayerSkin original = cir.getReturnValue();
        PlayerSkin custom = mgr.resolvePlayerSkin(self.getUUID(), original);
        if (custom != null && custom != original) {
            cir.setReturnValue(custom);
        }
    }
}
