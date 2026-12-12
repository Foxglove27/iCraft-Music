package net.foxglove.icraft.item;

import com.mojang.serialization.Codec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/**
 * The colours an iPod can have: one per vanilla dye. Each colour is its own iPod item, frontplate, click wheel and
 * centre button item (registered in {@link ModItems}). The iPod item's colour is its frontplate; its click wheel and
 * button colours are stored on the stack ({@link ModDataComponents#WHEEL_COLOR}, {@link ModDataComponents#BUTTON_COLOR}).
 * The parts take the dye's colour as a tint (B26), so all colours share one model per part and one GUI skin.
 * New colours go at the end: the ordinal is sent to other players for the headphones (B18).
 */
public enum IpodColor implements StringRepresentable {
    WHITE(DyeColor.WHITE),
    BLACK(DyeColor.BLACK),
    BLUE(DyeColor.BLUE),
    GREEN(DyeColor.GREEN),
    PINK(DyeColor.PINK),
    PURPLE(DyeColor.PURPLE),
    RED(DyeColor.RED),
    YELLOW(DyeColor.YELLOW),
    CYAN(DyeColor.CYAN),
    ORANGE(DyeColor.ORANGE),
    MAGENTA(DyeColor.MAGENTA),
    LIGHT_BLUE(DyeColor.LIGHT_BLUE),
    LIME(DyeColor.LIME),
    GRAY(DyeColor.GRAY),
    LIGHT_GRAY(DyeColor.LIGHT_GRAY),
    BROWN(DyeColor.BROWN);

    // Saved by the dye's name ("light_blue"), sent over the network by ordinal
    public static final Codec<IpodColor> CODEC = StringRepresentable.fromEnum(IpodColor::values);
    public static final StreamCodec<FriendlyByteBuf, IpodColor> STREAM_CODEC = NeoForgeStreamCodecs.enumCodec(IpodColor.class);

    private final DyeColor dye;
    private final String itemName;
    private final String frontplateName;
    private final String clickwheelName;
    private final String buttonName;

    IpodColor(DyeColor dye) {
        this.dye = dye;
        // white keeps the original names "ipod" and "ipod_frontplate"; the others add the dye's name ("ipod_light_blue")
        boolean white = dye == DyeColor.WHITE;
        this.itemName = white ? "ipod" : "ipod_" + dye.getName();
        this.frontplateName = white ? "ipod_frontplate" : "ipod_frontplate_" + dye.getName();
        this.clickwheelName = white ? "ipod_clickwheel" : "ipod_clickwheel_" + dye.getName();
        this.buttonName = white ? "ipod_button" : "ipod_button_" + dye.getName();
    }

    /**
     * This colour's tint as opaque ARGB: the vanilla dye's colour ({@link DyeColor#getTextureDiffuseColor()}).
     * Used for the item models (frontplate and assembled iPod), the iPod screen's body, the headphones (B18)
     * and the screens' accent.
     */
    public int tint() {
        return dye.getTextureDiffuseColor();
    }

    // The vanilla dye this colour is made with.
    public DyeColor dye() {
        return dye;
    }

    // The registry name of this colour's iPod item.
    public String itemName() {
        return itemName;
    }

    // The registry name of this colour's frontplate.
    public String frontplateName() {
        return frontplateName;
    }

    // The registry name of this colour's click wheel.
    public String clickwheelName() {
        return clickwheelName;
    }

    // The registry name of this colour's centre button.
    public String buttonName() {
        return buttonName;
    }

    @Override
    public String getSerializedName() {
        return dye.getName();
    }
}
