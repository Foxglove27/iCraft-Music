package net.foxglove.icraft.client;

import net.foxglove.icraft.block.ModBlockEntities;
import net.foxglove.icraft.iCraft;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.ModItems;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Client-only setup on the mod event bus. */
@EventBusSubscriber(modid = iCraft.MOD_ID, value = Dist.CLIENT)
public class ClientModEvents {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.DOCK.get(), DockRenderer::new);
    }

    @SubscribeEvent
    public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(HeadphonesModel.LAYER, HeadphonesModel::createLayer);
    }

    /**
     * Item tints (B26), by the {@code tintindex} of a face: 0 = the frontplate. A frontplate and an assembled iPod
     * tint it with their colour. Faces without a tintindex (symbols, screen, backplate) stay as painted.
     */
    @SubscribeEvent
    public static void registerItemColors(RegisterColorHandlersEvent.Item event) {
        for (IpodColor color : IpodColor.values()) {
            int tint = color.tint();
            event.register((stack, tintIndex) -> tintIndex == 0 ? tint : -1, ModItems.IPODS.get(color).get());
            event.register((stack, tintIndex) -> tintIndex == 0 ? tint : -1, ModItems.FRONTPLATES.get(color).get());
        }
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
