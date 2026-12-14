package net.foxglove.icraft.item;

import net.foxglove.icraft.block.ModBlocks;
import net.foxglove.icraft.iCraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModCreativeModeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TAB =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, iCraft.MOD_ID);

    public static final Supplier<CreativeModeTab> ICRAFT_TAB = CREATIVE_MODE_TAB.register("icraft_tab",
            () -> CreativeModeTab.builder().icon(() -> new ItemStack(ModItems.IPOD.get()))
                    .title(Component.translatable("creativetab.icraft_music.ipod"))
                    .displayItems((itemDisplayParameters, output) -> {
                        for (DeferredItem<IpodItem> ipod : ModItems.IPODS.values()) {
                            output.accept(ipod);
                        }
                        output.accept(ModBlocks.SPEAKER);
                        output.accept(ModBlocks.DOCK);
                        output.accept(ModItems.MANUAL);
                        for (DeferredItem<Item> frontplate : ModItems.FRONTPLATES.values()) {
                            output.accept(frontplate);
                        }
                        for (DeferredItem<Item> clickwheel : ModItems.CLICKWHEELS.values()) {
                            output.accept(clickwheel);
                        }
                        for (DeferredItem<Item> button : ModItems.BUTTONS.values()) {
                            output.accept(button);
                        }
                        output.accept(ModItems.IPOD_BACKPLATE);
                        output.accept(ModItems.IPOD_SCREEN);
                        output.accept(ModItems.IPOD_LOGICBOARD);
                        output.accept(ModItems.MUSIC_DISC_PRPRPR); // the easter egg disc is left out on purpose
                    }).build());

    public static void register(IEventBus eventbus){
        CREATIVE_MODE_TAB.register(eventbus);
    }


}
