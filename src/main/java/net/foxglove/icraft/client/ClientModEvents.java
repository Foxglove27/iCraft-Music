package net.foxglove.icraft.client;

import net.foxglove.icraft.block.ModBlockEntities;
import net.foxglove.icraft.client.screen.IpodModelView;
import net.foxglove.icraft.iCraft;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodItem;
import net.foxglove.icraft.item.ModItems;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Client-only setup on the mod event bus. */
@EventBusSubscriber(modid = iCraft.MOD_ID, value = Dist.CLIENT)
public class ClientModEvents {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.DOCK.get(), DockRenderer::new);
    }

    /** Models no item uses, loaded so client code can draw them: the iPod without its glass for the iPod's screen. */
    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        event.register(IpodModelView.MODEL_NO_GLASS);
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(HeadphonesModel.LAYER, HeadphonesModel::createLayer);
    }

    /**
     * Item tints (B26), by the {@code tintindex} of a face: 0 = the frontplate, 1 = the click wheel, 2 = the centre
     * button. A part item tints its own index with its colour; an assembled iPod tints 0 with its item's colour and
     * 1 and 2 with the colours stored on the stack. Faces without a tintindex (symbols, screen, backplate) stay as painted.
     */
    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        for (IpodColor color : IpodColor.values()) {
            int tint = color.tint();
            event.register((stack, tintIndex) -> switch (tintIndex) {
                case 0 -> tint;
                case 1 -> IpodItem.wheelColor(stack).tint();
                case 2 -> IpodItem.buttonColor(stack).tint();
                case 3 -> symbolTint(IpodItem.wheelColor(stack));
                default -> -1;
            }, ModItems.IPODS.get(color).get());
            event.register((stack, tintIndex) -> tintIndex == 0 ? tint : -1, ModItems.FRONTPLATES.get(color).get());
            int symbols = symbolTint(color);
            event.register((stack, tintIndex) -> tintIndex == 1 ? tint : tintIndex == 3 ? symbols : -1,
                    ModItems.CLICKWHEELS.get(color).get());
            event.register((stack, tintIndex) -> tintIndex == 2 ? tint : -1, ModItems.BUTTONS.get(color).get());
        }
    }

    // The click wheel's symbols (tint index 3; their texture is white): grey on the white wheel, as drawn, white on
    // every other colour
    private static int symbolTint(IpodColor wheel) {
        return wheel == IpodColor.WHITE ? 0xFF7E7E83 : -1;
    }

    /** Headphones on the default and slim player models (B18). */
    @SubscribeEvent
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (net.minecraft.client.resources.PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer renderer) {
                renderer.addLayer(new HeadphonesLayer(renderer, new HeadphonesModel(event.getEntityModels().bakeLayer(HeadphonesModel.LAYER))));
            }
        }
    }
}
