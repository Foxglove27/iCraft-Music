package net.foxglove.icraft.client;

import net.foxglove.icraft.ClientConfig;
import net.minecraft.util.Mth;

public class IpodVolume {
    private static float volume = 1.0F; // 0.0 = silent, 1.0 = full
    private static boolean loaded = false;
    private static boolean changed = false;

    public static float get() {
        if (!loaded) {
            volume = ClientConfig.VOLUME.get().floatValue(); // read the saved value, once
            loaded = true;
        }
        return volume;
    }

    public static void set(float value) {
        volume = Mth.clamp(value, 0.0F, 1.0F);
        loaded = true;
        changed = true;
    }

    // ---- what the volume bars and controls show and change (B21) ----
    // In Computer mode they belong to the app on the computer; get() and set() stay the iPod's own volume, which
    // our sounds (and other players' docks) keep using.

    /** The volume the bars show: the iPod's, or in Computer mode the app's (-1 = the app's cannot be set from here). */
    public static float shown() {
        if (net.foxglove.icraft.client.computer.ComputerRemote.isActive()) {
            return (float) net.foxglove.icraft.client.computer.ComputerRemote.volume();
        }
        return get();
    }

    /** Sets the volume the bars show (a click on a bar). */
    public static void setShown(float value) {
        if (net.foxglove.icraft.client.computer.ComputerRemote.isActive()) {
            net.foxglove.icraft.client.computer.ComputerRemote.setVolume(value);
        } else {
            set(value);
        }
    }

    /** Turns the volume the bars show up or down (scrolling, the arrow keys). Nothing when it cannot be set. */
    public static void change(float delta) {
        float now = shown();
        if (now >= 0) setShown(now + delta);
    }

    // Writes the current volume to the config file
    public static void save() {
        if (!changed) return;
        ClientConfig.VOLUME.set((double) volume);
        ClientConfig.VOLUME.save();
        changed = false;
    }
}