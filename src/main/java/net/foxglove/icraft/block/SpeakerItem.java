package net.foxglove.icraft.block;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

import java.util.function.Consumer;

// The normal speaker's item. A block has no tooltip of its own any more, so the hint to the secret
// rainbow speaker (B38) lives here.
public class SpeakerItem extends BlockItem {
    public SpeakerItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("tooltip.icraft_music.speaker.hint").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
