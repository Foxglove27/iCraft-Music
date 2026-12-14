package net.foxglove.icraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.foxglove.icraft.iCraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import org.jetbrains.annotations.Nullable;

/**
 * The headphones (B18): the user's Blockbench model {@code models/entity/headphones.json} (made with the "head"
 * display slot, so it sits on a head like a carved pumpkin; the head display values are exact: 1 model pixel =
 * 1 head pixel), loaded as a standalone model
 * ({@link ClientModEvents#registerAdditionalModels}). Faces painted with the headphones texture
 * {@code textures/entity/headphones.png} are tinted with the playing iPod's colour (a tint only darkens, so that
 * texture is light); faces with other textures (the speaker grilles) stay as painted. The texture is in the block
 * atlas through {@code assets/minecraft/atlases/blocks.json}, because baked models only see that atlas.
 */
public final class HeadphonesModel {
    public static final ModelResourceLocation MODEL =
            ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(iCraft.MOD_ID, "entity/headphones"));
    /** The texture whose faces get the tint (by sprite name, so a new export from Blockbench needs no tintindex). */
    private static final ResourceLocation TINTED = ResourceLocation.fromNamespaceAndPath(iCraft.MOD_ID, "entity/headphones");

    private HeadphonesModel() {}

    /**
     * Draws the model on the head. The pose must be the head's (after {@code head.translateAndRotate}): head
     * coordinates in blocks, y pointing down, the neck at 0. A helmet is drawn over it (user's choice, 2026-12-14).
     */
    public static void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, int tint) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(MODEL);
        float r = ((tint >> 16) & 0xFF) / 255.0F, g = ((tint >> 8) & 0xFF) / 255.0F, b = (tint & 0xFF) / 255.0F;
        VertexConsumer consumer = buffer.getBuffer(Sheets.cutoutBlockSheet());
        RandomSource random = RandomSource.create(42L);

        poseStack.pushPose();
        // the way vanilla puts a carved pumpkin on a head (CustomHeadLayer.translateToHead), so the model sits where
        // Blockbench's "head" display slot showed it
        poseStack.translate(0.0F, -0.25F, 0.0F);                  // the head's centre
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));       // face forward
        poseStack.scale(0.625F, -0.625F, -0.625F);                // item size on a head, y up
        model.getTransforms().getTransform(ItemDisplayContext.HEAD).apply(false, poseStack);
        poseStack.translate(-0.5F, -0.5F, -0.5F);                 // a model is 0..16, centred like an item
        PoseStack.Pose pose = poseStack.last();
        for (Direction side : Direction.values()) draw(model, side, random, pose, consumer, r, g, b, packedLight);
        draw(model, null, random, pose, consumer, r, g, b, packedLight);
        poseStack.popPose();
    }

    private static void draw(BakedModel model, @Nullable Direction side, RandomSource random, PoseStack.Pose pose,
                             VertexConsumer consumer, float r, float g, float b, int packedLight) {
        random.setSeed(42L);
        for (BakedQuad quad : model.getQuads(null, side, random)) {
            boolean tinted = quad.getSprite().contents().name().equals(TINTED);
            consumer.putBulkData(pose, quad, tinted ? r : 1.0F, tinted ? g : 1.0F, tinted ? b : 1.0F, 1.0F,
                    packedLight, OverlayTexture.NO_OVERLAY);
        }
    }
}
