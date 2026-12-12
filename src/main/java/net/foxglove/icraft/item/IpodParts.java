package net.foxglove.icraft.item;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredItem;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** Which colour a part item has (B26): the reverse of the part maps in {@link ModItems}. */
public final class IpodParts {
    private IpodParts() {}

    /** The colour of a frontplate item, or null if the stack is no frontplate. */
    @Nullable
    public static IpodColor frontplateColor(ItemStack stack) {
        return colorIn(ModItems.FRONTPLATES, stack);
    }

    /** The colour of a click wheel item, or null if the stack is no click wheel. */
    @Nullable
    public static IpodColor clickwheelColor(ItemStack stack) {
        return colorIn(ModItems.CLICKWHEELS, stack);
    }

    /** The colour of a centre button item, or null if the stack is no centre button. */
    @Nullable
    public static IpodColor buttonColor(ItemStack stack) {
        return colorIn(ModItems.BUTTONS, stack);
    }

    @Nullable
    private static <T extends net.minecraft.world.item.Item> IpodColor colorIn(Map<IpodColor, DeferredItem<T>> parts, ItemStack stack) {
        for (Map.Entry<IpodColor, DeferredItem<T>> entry : parts.entrySet()) {
            if (stack.is(entry.getValue().get())) return entry.getKey();
        }
        return null;
    }
}
