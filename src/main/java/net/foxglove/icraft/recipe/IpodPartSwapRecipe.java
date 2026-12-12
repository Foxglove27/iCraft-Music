package net.foxglove.icraft.recipe;

import com.mojang.serialization.MapCodec;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodItem;
import net.foxglove.icraft.item.IpodParts;
import net.foxglove.icraft.item.ModDataComponents;
import net.foxglove.icraft.item.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * "An iPod + a frontplate, click wheel or centre button = the same iPod with that part" (B26). The iPod keeps
 * everything stored on it (discs, link, ID, name, the other parts' colours), and the part it had comes back into the
 * crafting grid. Putting in a part of the colour the iPod already has does not match (it would only swap two equal parts).
 * Replaces the old "iPod + dye" recipe: the colours now come from dyed parts.
 *
 * One class for all three JSON files (ingredients: the iPods tag + the frontplates, click wheels or buttons tag);
 * which part is swapped is found from the item in the grid. Recipe viewers show a white iPod as the result.
 */
public class IpodPartSwapRecipe extends ShapelessRecipe {

    public IpodPartSwapRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    /** What a swap does: the finished iPod, the old part that comes back, and the grid slot it comes back into. */
    private record Swap(ItemStack result, ItemStack oldPart, int ipodSlot) {}

    @Nullable
    private static Swap swap(CraftingInput input) {
        int ipodSlot = -1;
        ItemStack ipod = ItemStack.EMPTY, part = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.getItem() instanceof IpodItem) { ipod = stack; ipodSlot = i; }
            else if (!stack.isEmpty()) part = stack;
        }
        if (!(ipod.getItem() instanceof IpodItem ipodItem) || part.isEmpty()) return null;

        IpodColor c;
        if ((c = IpodParts.frontplateColor(part)) != null) {
            IpodColor old = ipodItem.getColor();
            if (c == old) return null;
            // the frontplate's colour is the iPod item itself: a new item with everything copied over
            ItemStack result = new ItemStack(ModItems.IPODS.get(c).get());
            result.applyComponents(ipod.getComponentsPatch());
            return new Swap(result, new ItemStack(ModItems.FRONTPLATES.get(old).get()), ipodSlot);
        }
        if ((c = IpodParts.clickwheelColor(part)) != null) {
            IpodColor old = IpodItem.wheelColor(ipod);
            if (c == old) return null;
            ItemStack result = ipod.copyWithCount(1);
            result.set(ModDataComponents.WHEEL_COLOR.get(), c);
            return new Swap(result, new ItemStack(ModItems.CLICKWHEELS.get(old).get()), ipodSlot);
        }
        if ((c = IpodParts.buttonColor(part)) != null) {
            IpodColor old = IpodItem.buttonColor(ipod);
            if (c == old) return null;
            ItemStack result = ipod.copyWithCount(1);
            result.set(ModDataComponents.BUTTON_COLOR.get(), c);
            return new Swap(result, new ItemStack(ModItems.BUTTONS.get(old).get()), ipodSlot);
        }
        return null;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return super.matches(input, level) && swap(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        Swap swap = swap(input);
        return swap == null ? ItemStack.EMPTY : swap.result();
    }

    /** The old part is left in the grid where the iPod was. */
    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> remaining = super.getRemainingItems(input);
        Swap swap = swap(input);
        if (swap != null) remaining.set(swap.ipodSlot(), swap.oldPart());
        return remaining;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.IPOD_PART_SWAP.get();
    }

    // Reads and sends the recipe exactly like a shapeless recipe, but creates our class
    public static class Serializer implements RecipeSerializer<IpodPartSwapRecipe> {
        private static final MapCodec<IpodPartSwapRecipe> CODEC =
                RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(IpodPartSwapRecipe::new, recipe -> recipe);

        private static final StreamCodec<RegistryFriendlyByteBuf, IpodPartSwapRecipe> STREAM_CODEC =
                RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(IpodPartSwapRecipe::new, recipe -> recipe);

        @Override
        public MapCodec<IpodPartSwapRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, IpodPartSwapRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }
}
