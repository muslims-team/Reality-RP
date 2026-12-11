package gg.realityrp.mod.mixin;

import gg.realityrp.mod.hud.HudChatTracker;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void realityrp$disableVanillaChatRender(
            GuiGraphicsExtractor graphics,
            Font font,
            int tickCount,
            int mouseX,
            int mouseY,
            ChatComponent.DisplayMode displayMode,
            boolean isFocused,
            CallbackInfo ci
    ) {
        ci.cancel();
    }

    @Inject(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD")
    )
    private void realityrp$onAddMessage(
            Component content,
            MessageSignature signature,
            GuiMessageSource source,
            GuiMessageTag tag,
            CallbackInfo ci
    ) {
        HudChatTracker.addMessage(content);
    }

    @Inject(method = "clearMessages", at = @At("HEAD"))
    private void realityrp$onClearMessages(boolean clearHistory, CallbackInfo ci) {
        HudChatTracker.clear();
    }
}
