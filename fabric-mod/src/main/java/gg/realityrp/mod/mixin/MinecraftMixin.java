package gg.realityrp.mod.mixin;

import gg.realityrp.mod.RealityRPClientMod;
import gg.realityrp.mod.character.ui.CharacterScreenBase;
import gg.realityrp.mod.chat.RealityRPChatScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent.ChatMethod;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Shadow
    public Screen screen;

    @Shadow
    public abstract void setScreen(Screen screen);

    @Inject(method = "openChatScreen", at = @At("HEAD"), cancellable = true)
    private void realityrp$replaceOpenChatScreen(ChatMethod method, CallbackInfo ci) {
        ci.cancel();
        if (this.screen instanceof CharacterScreenBase) {
            return;
        }
        if (RealityRPClientMod.characterManager() != null && !RealityRPClientMod.characterManager().hasEnteredWorld()) {
            return;
        }
        String initial = (method == ChatMethod.COMMAND) ? "/" : "";
        this.setScreen(new RealityRPChatScreen(initial));
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void realityrp$blockVanillaChatScreen(Screen nextScreen, CallbackInfo ci) {
        if (nextScreen != null && nextScreen.getClass() == ChatScreen.class) {
            ci.cancel();
            if (this.screen instanceof CharacterScreenBase) {
                return;
            }
            this.setScreen(new RealityRPChatScreen(""));
        }
    }
}
