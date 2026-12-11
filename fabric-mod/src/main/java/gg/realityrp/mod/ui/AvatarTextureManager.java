package gg.realityrp.mod.ui;

import com.mojang.blaze3d.platform.NativeImage;
import gg.realityrp.mod.RealityRPClientMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.Arrays;

public final class AvatarTextureManager {
    public static final Identifier DISCORD_ICON = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID,
            "textures/gui/discord_icon.png"
    );
    private static final Identifier AVATAR_ID = Identifier.fromNamespaceAndPath(
            RealityRPClientMod.MOD_ID,
            "dynamic/discord_avatar"
    );

    private DynamicTexture currentTexture;
    private byte[] lastBytes;
    private volatile boolean hasAvatarTexture = false;

    public Identifier currentTextureId() {
        return hasAvatarTexture ? AVATAR_ID : DISCORD_ICON;
    }

    public boolean hasLoadedAvatar() {
        return hasAvatarTexture;
    }

    public void updateFromPngBytes(byte[] pngBytes) {
        if (pngBytes == null || pngBytes.length == 0) {
            return;
        }
        if (lastBytes != null && Arrays.equals(lastBytes, pngBytes) && hasAvatarTexture) {
            return;
        }
        byte[] copy = Arrays.copyOf(pngBytes, pngBytes.length);

        Minecraft.getInstance().execute(() -> {
            try {
                NativeImage image = NativeImage.read(copy);
                if (currentTexture != null) {
                    Minecraft.getInstance().getTextureManager().release(AVATAR_ID);
                    currentTexture.close();
                    currentTexture = null;
                }
                DynamicTexture texture = new DynamicTexture(() -> "realityrp_discord_avatar", image);
                Minecraft.getInstance().getTextureManager().register(AVATAR_ID, texture);
                this.currentTexture = texture;
                this.lastBytes = copy;
                this.hasAvatarTexture = true;
            } catch (Exception e) {
                RealityRPClientMod.LOGGER.warn("Failed decoding Discord avatar PNG: {}", e.getMessage());
            }
        });
    }

    public void clear() {
        lastBytes = null;
        hasAvatarTexture = false;
        Minecraft.getInstance().execute(() -> {
            if (currentTexture != null) {
                Minecraft.getInstance().getTextureManager().release(AVATAR_ID);
                currentTexture.close();
                currentTexture = null;
            }
        });
    }
}
