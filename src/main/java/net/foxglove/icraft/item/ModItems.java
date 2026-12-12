package net.foxglove.icraft.item;

import net.foxglove.icraft.iCraft;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.Map;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(iCraft.MOD_ID);

    // One iPod item per colour, registered in a loop
    public static final Map<IpodColor, DeferredItem<IpodItem>> IPODS = new EnumMap<>(IpodColor.class);

    static {
        for (IpodColor color : IpodColor.values()) {
            IPODS.put(color, ITEMS.register(color.itemName(),
                    () -> new IpodItem(new Item.Properties().stacksTo(1), color)));
        }
    }

    // The plain white iPod, used for the creative tab icon and the now-playing icon
    public static final DeferredItem<IpodItem> IPOD = IPODS.get(IpodColor.WHITE);

    // The book that explains the mod
    public static final DeferredItem<ManualItem> MANUAL = ITEMS.register("manual",
            () -> new ManualItem(new Item.Properties().stacksTo(1)));

    // The front of an iPod, a crafting part (B26): one per colour, tinted with the colour's dye in the model
    public static final Map<IpodColor, DeferredItem<Item>> FRONTPLATES = new EnumMap<>(IpodColor.class);

    static {
        for (IpodColor color : IpodColor.values()) {
            FRONTPLATES.put(color, ITEMS.registerSimpleItem(color.frontplateName()));
        }
    }

    // The white frontplate
    public static final DeferredItem<Item> IPOD_FRONTPLATE = FRONTPLATES.get(IpodColor.WHITE);

    // The click wheel and the centre button, crafting parts (B26): one per colour, like the frontplate
    public static final Map<IpodColor, DeferredItem<Item>> CLICKWHEELS = new EnumMap<>(IpodColor.class);
    public static final Map<IpodColor, DeferredItem<Item>> BUTTONS = new EnumMap<>(IpodColor.class);

    static {
        for (IpodColor color : IpodColor.values()) {
            CLICKWHEELS.put(color, ITEMS.registerSimpleItem(color.clickwheelName()));
            BUTTONS.put(color, ITEMS.registerSimpleItem(color.buttonName()));
        }
    }

    // The hollow back of an iPod, a crafting part (B26)
    public static final DeferredItem<Item> IPOD_BACKPLATE = ITEMS.registerSimpleItem("ipod_backplate");

    // The display of an iPod, a crafting part (B26)
    public static final DeferredItem<Item> IPOD_SCREEN = ITEMS.registerSimpleItem("ipod_screen");

    // The circuit board of an iPod, a crafting part (B26)
    public static final DeferredItem<Item> IPOD_LOGICBOARD = ITEMS.registerSimpleItem("ipod_logicboard");

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}