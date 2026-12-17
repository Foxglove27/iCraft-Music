package net.foxglove.icraft.recipe;

import net.foxglove.icraft.iCraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModRecipes {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, iCraft.MOD_ID);

    // "icraft_music:ipod_assembly": an iPod from its six parts (B26)
    public static final Supplier<RecipeSerializer<IpodAssemblyRecipe>> IPOD_ASSEMBLY =
            SERIALIZERS.register("ipod_assembly",
                    () -> new RecipeSerializer<>(IpodAssemblyRecipe.MAP_CODEC, IpodAssemblyRecipe.STREAM_CODEC));

    // "icraft_music:ipod_part_swap": an iPod + a frontplate, click wheel or button; the old part comes back (B26)
    public static final Supplier<RecipeSerializer<IpodPartSwapRecipe>> IPOD_PART_SWAP =
            SERIALIZERS.register("ipod_part_swap",
                    () -> new RecipeSerializer<>(IpodPartSwapRecipe.MAP_CODEC, IpodPartSwapRecipe.STREAM_CODEC));

    public static void register(IEventBus eventBus) {
        SERIALIZERS.register(eventBus);
    }
}
