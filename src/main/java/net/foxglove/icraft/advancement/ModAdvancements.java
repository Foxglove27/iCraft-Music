package net.foxglove.icraft.advancement;

import net.foxglove.icraft.iCraft;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * Advancements (B36) that no vanilla trigger can tell apart: their JSON in {@code data/icraft_music/advancement/}
 * has one criterion {@code done} of the type {@code minecraft:impossible}, and the code grants it here.
 * The others (first iPod, the hidden one, a part swap) are vanilla {@code recipe_crafted} triggers in the JSON alone.
 */
public final class ModAdvancements {
    private ModAdvancements() {}

    /** Server side: gives the player the advancement {@code icraft_music:<name>}; nothing happens if they have it. */
    public static void award(ServerPlayer player, String name) {
        AdvancementHolder holder = player.level().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath(iCraft.MOD_ID, name));
        if (holder != null) player.getAdvancements().award(holder, "done");
    }
}
