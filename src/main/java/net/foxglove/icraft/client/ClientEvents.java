package net.foxglove.icraft.client;

import net.foxglove.icraft.ClientConfig;
import net.foxglove.icraft.iCraft;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = iCraft.MOD_ID, value = Dist.CLIENT)
public class ClientEvents {

    // Scan the library in the background as soon as the player is in a world, so the iPod opens with it ready
    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        IpodMute.reset();
        net.foxglove.icraft.client.audio.LibraryCache.refreshAsync();
        // the wallpaper too (read in the background), so it is there when the iPod first opens, not a moment later
        if (IpodSettings.wallpaper()) net.foxglove.icraft.client.audio.Wallpaper.refresh();
        net.foxglove.icraft.client.share.SharedFiles.reset();
        net.foxglove.icraft.client.share.FileUploader.reset();
        DockControl.forgetWorld();
        HeadphonesSender.reset();
    }

    // After dying the server has forgotten that music plays on this player: send it again
    @SubscribeEvent
    public static void onRespawn(ClientPlayerNetworkEvent.Clone event) {
        HeadphonesSender.reset();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        IpodPlayer.stop();
        net.foxglove.icraft.client.computer.ComputerRemote.leave(); // the app is paused (unless "Pause app on leave" is off) (and unmuted); the iPod lets go of it
        DockClientPlayer.stopAll();
        IpodMute.reset();
        HeadphonesSender.reset();
        net.foxglove.icraft.client.audio.CoverArt.clear();
        net.foxglove.icraft.client.audio.Wallpaper.clear();
        net.foxglove.icraft.client.share.SharedFiles.reset();
        net.foxglove.icraft.client.share.FileUploader.reset();
        DockControl.forgetWorld();
    }

    // A message from the server above the hotbar: the upload line ("Sharing ... n%") must not cover it at once.
    // "Still being uploaded" (FX3) is shown for 5 s instead of vanilla's 3, so it can be read (RT7).
    @SubscribeEvent
    public static void onSystemMessage(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay()) return;
        net.foxglove.icraft.client.share.FileUploader.quietFor(STILL_UPLOADING_TICKS * 50L);
        if (event.getMessage().getContents() instanceof TranslatableContents t
                && t.getKey().equals("message.icraft_music.share.still_uploading")) {
            event.setCanceled(true); // shown here instead, with a longer time
            Minecraft mc = Minecraft.getInstance();
            mc.gui.setOverlayMessage(event.getMessage(), false);
            mc.gui.overlayMessageTime = STILL_UPLOADING_TICKS; // access transformer
        }
    }

    private static final int STILL_UPLOADING_TICKS = 100;

    // While iCraft music plays for the player, the game's own background music (source MUSIC) is not started.
    // Cancelling the sound is enough: the music manager's own timer ends it and tries again later, so it comes
    // back by itself once the iPod or dock stops. Our own sounds are RECORDS and never affected.
    @SubscribeEvent
    public static void onPlaySound(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        if (sound != null && sound.getSource() == SoundSource.MUSIC && silenceBackgroundMusic()
                && (IpodPlayer.isListening() || DockClientPlayer.hasActiveSounds()
                    || net.foxglove.icraft.client.computer.ComputerRemote.countsForGameMusic())) {
            event.setSound(null);
        }
    }

    private static boolean silenceBackgroundMusic() {
        try {
            return ClientConfig.SILENCE_BACKGROUND_MUSIC.get();
        } catch (IllegalStateException e) {
            return false; // the config is not loaded yet
        }
    }

    // Every frame: right after the Esc menu closes, a paused song is paused again at once (see IpodPlayer.keepPaused)
    @SubscribeEvent
    public static void onRenderFrame(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre event) {
        IpodPlayer.keepPaused();
    }

    // Once per client tick: notices when a track has finished so the next one can start
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        IpodPlayer.clientTick();
        net.foxglove.icraft.client.audio.WorldSoundFader.tick();
        DockControl.tick();
        net.foxglove.icraft.client.computer.ComputerRemote.tick();
        HeadphonesSender.tick();
        net.foxglove.icraft.client.share.SharedFiles.tick();
        ModKeyMappings.tick(net.minecraft.client.Minecraft.getInstance().screen != null);
    }
}