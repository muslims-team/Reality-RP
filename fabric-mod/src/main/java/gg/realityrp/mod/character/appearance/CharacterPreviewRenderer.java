package gg.realityrp.mod.character.appearance;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders an interactive 3D Minecraft character preview inside custom GUI screens
 * using the composed skin/clothing texture and smooth real-time yaw/pitch rotation.
 */
public final class CharacterPreviewRenderer {

    private CharacterPreviewRenderer() {}

    public static void renderPreview(
            GuiGraphicsExtractor graphics,
            PlayerSkinComposer composer,
            CharacterAppearance appearance,
            int x0,
            int y0,
            int x1,
            int y1,
            int scale,
            float bodyYawDeg,
            float headPitchDeg
    ) {
        if (appearance == null || x1 <= x0 || y1 <= y0) return;
        Identifier skinTex = composer.getOrComposeSkin(appearance);
        PlayerModelType modelType = appearance.isSlim() ? PlayerModelType.SLIM : PlayerModelType.WIDE;
        PlayerSkin customSkin = new PlayerSkin(
                new ClientAsset.ResourceTexture(skinTex, skinTex),
                null,
                null,
                modelType,
                true
        );

        AvatarRenderState state = buildRenderState(customSkin, bodyYawDeg, headPitchDeg);

        float pitchRad = (float) Math.toRadians(Math.max(-25.0f, Math.min(25.0f, headPitchDeg)));
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf().rotateX(pitchRad);
        pose.mul(cam);

        Vector3f translation = new Vector3f(0.0f, state.boundingBoxHeight * 0.5f + 0.0625f, 0.0f);
        graphics.entity(state, (float) scale, translation, pose, cam, x0, y0, x1, y1);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static AvatarRenderState buildRenderState(PlayerSkin skin, float bodyYawDeg, float headPitchDeg) {
        Minecraft mc = Minecraft.getInstance();
        AvatarRenderState state = null;
        if (mc.player != null) {
            try {
                EntityRenderer renderer = mc.getEntityRenderDispatcher().getRenderer((Entity) mc.player);
                EntityRenderState raw = renderer.createRenderState(mc.player, 1.0f);
                if (raw instanceof AvatarRenderState avatar) {
                    state = avatar;
                }
            } catch (Exception ignored) {
            }
        }
        if (state == null) {
            state = new AvatarRenderState();
            state.entityType = EntityType.PLAYER;
            state.headEquipment = ItemStack.EMPTY;
            state.chestEquipment = ItemStack.EMPTY;
            state.legsEquipment = ItemStack.EMPTY;
            state.feetEquipment = ItemStack.EMPTY;
            state.eyeHeight = 1.62f;
        }

        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.lightCoords = 0xF000F0;
        state.isInvisible = false;
        state.isInvisibleToPlayer = false;
        state.isSpectator = false;
        state.isCrouching = false;
        state.isFallFlying = false;
        state.isVisuallySwimming = false;
        state.isPassenger = false;
        state.isUsingItem = false;
        state.pose = Pose.STANDING;
        state.walkAnimationPos = 0.0f;
        state.walkAnimationSpeed = 0.0f;
        state.ageInTicks = 0.0f;
        state.boundingBoxWidth = 0.6f;
        state.boundingBoxHeight = 1.8f;
        state.scale = 1.0f;
        state.ageScale = 1.0f;
        state.nameTag = null;
        state.scoreText = null;
        state.skin = skin;
        state.showHat = true;
        state.showJacket = true;
        state.showLeftPants = true;
        state.showRightPants = true;
        state.showLeftSleeve = true;
        state.showRightSleeve = true;
        state.showCape = false;
        state.bodyRot = 180.0f + bodyYawDeg;
        state.yRot = 0.0f;
        state.xRot = Math.max(-25.0f, Math.min(25.0f, headPitchDeg));
        return state;
    }
}
