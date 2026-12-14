package net.foxglove.icraft.client.screen;

import com.mojang.blaze3d.platform.Lighting;
import net.foxglove.icraft.iCraft;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.ModDataComponents;
import net.foxglove.icraft.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * Draws the assembled iPod as a 3D model inside a screen (P18a): the iPod's own screen ({@link IpodScreen}) and the
 * click wheel page of the manual. It is the item model without its glass, tinted through a stack with the wanted
 * colours, so frontplate, click wheel, symbols and centre button look exactly as on the item.
 */
public final class IpodModelView {
    /**
     * The assembled iPod without its glass ({@code models/item/ipod_assembled_no_glass.json} hides that part).
     * No item uses it, so {@code ClientModEvents} has it loaded.
     */
    public static final ModelResourceLocation MODEL_NO_GLASS = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(iCraft.MOD_ID, "item/ipod_assembled_no_glass"));

    private IpodModelView() {}

    /** A stand-in iPod with these colours; the item colour handlers read them from it. */
    public static ItemStack stack(IpodColor color, IpodColor wheel, IpodColor button) {
        ItemStack stack = new ItemStack(ModItems.IPODS.get(color).get());
        stack.set(ModDataComponents.WHEEL_COLOR.get(), wheel);
        stack.set(ModDataComponents.BUTTON_COLOR.get(), button);
        return stack;
    }

    /**
     * Draws the iPod with its centre at the pose's origin, front facing the viewer, {@code unit} GUI pixels per model
     * unit (1/16 block). The body is 8 x 12 units; front and back lie less than half a unit in front of and behind
     * the origin, so translate z far enough forward that what was drawn before does not hide it.
     */
    public static void draw(GuiGraphics g, ItemStack stack, float unit) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getModelManager().getModel(MODEL_NO_GLASS); // the stack still gives the tints
        g.pose().pushPose();
        // as in GuiGraphics.renderItem (16 there for a 16-pixel slot); y is flipped because models count upwards
        g.pose().scale(16.0F * unit, -16.0F * unit, 16.0F * unit);
        boolean flat = !model.usesBlockLight(); // gui_light "front": lit straight from the front, like the icon
        if (flat) {
            Lighting.setupForFlatItems();
        }
        // NONE = no display transform: the model as built, its centre (8, 8, 8) at the origin, front facing us
        mc.getItemRenderer().render(stack, ItemDisplayContext.NONE, false, g.pose(), g.bufferSource(),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
        g.flush();
        if (flat) {
            Lighting.setupFor3DItems();
        }
        g.pose().popPose();
    }
}
