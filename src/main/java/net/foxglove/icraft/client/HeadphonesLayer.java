package net.foxglove.icraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.ModAttachments;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Draws headphones on the head of a player while music plays on them (B18). The state is the synced attachment
 * {@link ModAttachments#HEADPHONES}; nothing is drawn in first person (the own model is not drawn there), for
 * invisible players, or when the viewer switched "Headphones" off in the iPod's Settings.
 */
public class HeadphonesLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float UNDER_HELMET = 0.98F;

    public HeadphonesLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible() || !IpodSettings.showHeadphones()) return;
        int ordinal = player.getData(ModAttachments.HEADPHONES.get());
        IpodColor[] colors = IpodColor.values();
        if (ordinal < 0 || ordinal >= colors.length) return;

        poseStack.pushPose();
        getParentModel().head.translateAndRotate(poseStack); // follows the head: turning, nodding, sneaking
        if (!player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            // A helmet covers them. Its box (1 pixel around the head) lies exactly on the band's top and the cups'
            // outer sides, and faces in the same place flicker: shrink them a little around the head's centre
            poseStack.translate(0.0F, -0.25F, 0.0F);
            poseStack.scale(UNDER_HELMET, UNDER_HELMET, UNDER_HELMET);
            poseStack.translate(0.0F, 0.25F, 0.0F);
        }
        HeadphonesModel.render(poseStack, buffer, packedLight, colors[ordinal].tint());
        poseStack.popPose();
    }
}
