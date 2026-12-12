package net.foxglove.icraft.recipe;

import com.mojang.serialization.MapCodec;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodParts;
import net.foxglove.icraft.item.ModDataComponents;
import net.foxglove.icraft.item.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/**
 * Builds an iPod from its six parts (B26): backplate, screen, logic board, and a frontplate, click wheel and centre
 * button in any colours. The iPod gets the frontplate's colour (each colour is its own item) and remembers the wheel
 * and button colours on the stack.
 *
 * It is a normal shapeless recipe (the ingredients come from the JSON file, with tags for the coloured parts) except
 * for {@link #assemble}, so recipe viewers such as JEI and EMI can still show it. They show a white iPod as the result.
 */
public class IpodAssemblyRecipe extends ShapelessRecipe {

    public IpodAssemblyRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        IpodColor front = IpodColor.WHITE, wheel = IpodColor.WHITE, button = IpodColor.WHITE;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            IpodColor c;
            if ((c = IpodParts.frontplateColor(stack)) != null) front = c;
            else if ((c = IpodParts.clickwheelColor(stack)) != null) wheel = c;
            else if ((c = IpodParts.buttonColor(stack)) != null) button = c;
        }
        ItemStack result = new ItemStack(ModItems.IPODS.get(front).get());
        // only stored when it differs from the default, so a plain iPod stays equal to a fresh one
        if (wheel != IpodColor.WHITE) result.set(ModDataComponents.WHEEL_COLOR.get(), wheel);
        if (button != IpodColor.WHITE) result.set(ModDataComponents.BUTTON_COLOR.get(), button);
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.IPOD_ASSEMBLY.get();
    }

    // Reads and sends the recipe exactly like a shapeless recipe, but creates our class
    public static class Serializer implements RecipeSerializer<IpodAssemblyRecipe> {
        private static final MapCodec<IpodAssemblyRecipe> CODEC =
                RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(IpodAssemblyRecipe::new, recipe -> recipe);

        private static final StreamCodec<RegistryFriendlyByteBuf, IpodAssemblyRecipe> STREAM_CODEC =
                RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(IpodAssemblyRecipe::new, recipe -> recipe);

        @Override
        public MapCodec<IpodAssemblyRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, IpodAssemblyRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
