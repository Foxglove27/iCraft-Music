package net.foxglove.icraft.item;

import net.foxglove.icraft.iCraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mod's own sounds (B34): the songs of its two music discs. The files are in
 * {@code assets/icraft_music/sounds/music_disc/}, listed in {@code sounds.json}; the discs reach them through the
 * jukebox songs in {@code data/icraft_music/jukebox_song/}.
 */
public class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, iCraft.MOD_ID);

    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_DISC_PRPRPR = register("music_disc.prprpr");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_DISC_DUDUDUDUU = register("music_disc.dudududuu");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(iCraft.MOD_ID, name)));
    }

    public static void register(IEventBus eventBus) {
        SOUNDS.register(eventBus);
    }
}
