package net.foxglove.icraft.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodItem;
import net.foxglove.icraft.item.IpodParts;
import net.foxglove.icraft.item.ModDataComponents;
import net.foxglove.icraft.item.ModItems;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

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

    // Reads and sends the recipe exactly like a shapeless recipe (the same fields as ShapelessRecipe.MAP_CODEC and
    // STREAM_CODEC), but creates our class
    public static final MapCodec<IpodPartSwapRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Recipe.CommonInfo.MAP_CODEC.forGetter(o -> o.commonInfo),
            CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(o -> o.bookInfo),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(ShapelessRecipe::result),
            Codec.lazyInitialized(() -> Ingredient.CODEC.listOf(1, ShapedRecipePattern.getMaxHeight() * ShapedRecipePattern.getMaxWidth()))
                    .fieldOf("ingredients").forGetter(o -> o.ingredients)
    ).apply(i, IpodPartSwapRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, IpodPartSwapRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, o -> o.commonInfo,
            CraftingRecipe.CraftingBookInfo.STREAM_CODEC, o -> o.bookInfo,
            ItemStackTemplate.STREAM_CODEC, ShapelessRecipe::result,
            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), o -> o.ingredients,
            IpodPartSwapRecipe::new);


    // our own copy: ShapelessRecipe keeps its list private, and the codecs above need it to write the recipe
    private final List<Ingredient> ingredients;

    public IpodPartSwapRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo, ItemStackTemplate result,
                              List<Ingredient> ingredients) {
        super(commonInfo, bookInfo, result, ingredients);
        this.ingredients = ingredients;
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
    public ItemStack assemble(CraftingInput input) {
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

    // ShapelessRecipe fixes the return type to RecipeSerializer<ShapelessRecipe>, and Java does not let a subclass
    // change it to RecipeSerializer<IpodPartSwapRecipe>. Ours only ever writes and reads IpodPartSwapRecipes, which
    // are shapeless recipes too, so the cast is safe.
    @Override
    @SuppressWarnings("unchecked")
    public RecipeSerializer<ShapelessRecipe> getSerializer() {
        return (RecipeSerializer<ShapelessRecipe>) (RecipeSerializer<?>) ModRecipes.IPOD_PART_SWAP.get();
    }
}
