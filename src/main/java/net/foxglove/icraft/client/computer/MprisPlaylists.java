package net.foxglove.icraft.client.computer;

import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.interfaces.DBusInterface;
import org.freedesktop.dbus.types.UInt32;

import java.util.List;

/**
 * The playlists of a Linux music app (the optional MPRIS interface {@code org.mpris.MediaPlayer2.Playlists}). Only
 * some apps offer it (Rhythmbox, Strawberry, ...; not Spotify or browsers as far as known). Names as MPRIS spells them.
 */
@DBusInterfaceName("org.mpris.MediaPlayer2.Playlists")
public interface MprisPlaylists extends DBusInterface {
    /** Starts the playlist with this id. */
    void ActivatePlaylist(DBusPath playlistId);

    /** {@code max} playlists from {@code index} on, sorted by {@code order} (one of the app's "Orderings"). */
    List<MprisPlaylist> GetPlaylists(UInt32 index, UInt32 max, String order, boolean reverse);
}
