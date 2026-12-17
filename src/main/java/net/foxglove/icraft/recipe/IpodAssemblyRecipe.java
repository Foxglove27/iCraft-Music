package net.foxglove.icraft.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodParts;
import net.foxglove.icraft.item.ModDataComponents;
import net.foxglove.icraft.item.ModItems;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.*;

import java.util.List;

/**
 * Builds an iPod from its six parts (B26): backplate, screen, logic board, and a frontplate, click wheel and centre
 * button in any colours. The iPod gets the frontplate's colour (each colour is its own item) and remembers the wheel
 * and button colours on the stack.
 *
 * It is a normal shapeless recipe (the ingredients come from the JSON file, with tags for the coloured parts) except
 * for {@link #assemble}, so recipe viewers such as JEI and EMI can still show it. They show a white iPod as the result.
 */
public class IpodAssemblyRecipe extends ShapelessRecipe {

    // Reads and sends the recipe exactly like a shapeless recipe (the same fields as ShapelessRecipe.MAP_CODEC and
    // STREAM_CODEC), but creates our class
    public static final MapCodec<IpodAssemblyRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Recipe.CommonInfo.MAP_CODEC.forGetter(o -> o.commonInfo),
            CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(o -> o.bookInfo),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(ShapelessRecipe::result),
            Codec.lazyInitialized(() -> Ingredient.CODEC.listOf(1, ShapedRecipePattern.getMaxHeight() * ShapedRecipePattern.getMaxWidth()))
                    .fieldOf("ingredients").forGetter(o -> o.ingredients)
    ).apply(i, IpodAssemblyRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, IpodAssemblyRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, o -> o.commonInfo,
            CraftingRecipe.CraftingBookInfo.STREAM_CODEC, o -> o.bookInfo,
            ItemStackTemplate.STREAM_CODEC, ShapelessRecipe::result,
            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), o -> o.ingredients,
            IpodAssemblyRecipe::new);

    // our own copy: ShapelessRecipe keeps its list private, and the codecs above need it to write the recipe
    private final List<Ingredient> ingredients;

    public IpodAssemblyRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo, ItemStackTemplate result,
                              List<Ingredient> ingredients) {
        super(commonInfo, bookInfo, result, ingredients);
        this.ingredients = ingredients;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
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

    // ShapelessRecipe fixes the return type to RecipeSerializer<ShapelessRecipe>, and Java does not let a subclass
    // change it to RecipeSerializer<IpodAssemblyRecipe>. Ours only ever writes and reads IpodAssemblyRecipes, which
    // are shapeless recipes too, so the cast is safe.
    @Override
    @SuppressWarnings("unchecked")
    public RecipeSerializer<ShapelessRecipe> getSerializer() {
        return (RecipeSerializer<ShapelessRecipe>) (RecipeSerializer<?>) ModRecipes.IPOD_ASSEMBLY.get();
    }
}
