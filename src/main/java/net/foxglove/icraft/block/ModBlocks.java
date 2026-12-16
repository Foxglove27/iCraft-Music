package net.foxglove.icraft.block;

import net.foxglove.icraft.iCraft;
import net.foxglove.icraft.item.ModItems;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

public class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(iCraft.MOD_ID);

    public static final DeferredBlock<Block> SPEAKER = registerBlock("speaker",
            SpeakerBlock::new,
            () -> BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.METAL),
            Item.Properties::new,
            SpeakerItem::new);

    // The secret rainbow speaker (B38): plays music discs backwards, everything else forwards. Crafted from two speakers
    // with a jukebox between them (hint in the speaker's tooltip); in no creative tab and hidden from recipe viewers. Never part of a 2x4 wall
    // (Multiblock only counts the normal speaker).
    public static final DeferredBlock<Block> RAINBOW_SPEAKER = registerBlock("rainbow_speaker",
            SpeakerBlock::new,
            () -> BlockBehaviour.Properties.of()
                    .strength(4f).requiresCorrectToolForDrops().sound(SoundType.METAL),
            () -> new Item.Properties().rarity(Rarity.EPIC));

    public static final DeferredBlock<Block> DOCK = registerBlock("dock",
            DockBlock::new,
            () -> BlockBehaviour.Properties.of()
                    .strength(3f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion());

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Function<BlockBehaviour.Properties, T> block,
                                                                    Supplier<BlockBehaviour.Properties> properties) {
        return registerBlock(name, block, properties, Item.Properties::new);
    }

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Function<BlockBehaviour.Properties, T> block,
                                                                    Supplier<BlockBehaviour.Properties> properties,
                                                                    Supplier<Item.Properties> itemProperties) {
        return registerBlock(name, block, properties, itemProperties, BlockItem::new);
    }

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Function<BlockBehaviour.Properties, T> block,
                                                                    Supplier<BlockBehaviour.Properties> properties,
                                                                    Supplier<Item.Properties> itemProperties,
                                                                    BiFunction<Block, Item.Properties, BlockItem> item) {
        DeferredBlock<T> toReturn = BLOCKS.registerBlock(name, block, properties);
        registerBlockItem(name, toReturn, itemProperties, item);
        return toReturn;
    }

    private static <T extends Block> void registerBlockItem(String name, DeferredBlock<T> block, Supplier<Item.Properties> itemProperties,
                                                            BiFunction<Block, Item.Properties, BlockItem> item) {
        ModItems.ITEMS.registerItem(name, props -> item.apply(block.get(), props), () -> itemProperties.get().useBlockDescriptionPrefix());
    }

    public static void register(IEventBus eventBus) {
        BLOCKS.register(eventBus);
    }
}
