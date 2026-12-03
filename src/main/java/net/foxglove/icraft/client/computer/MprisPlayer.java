package net.foxglove.icraft.client.computer;

import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.annotations.DBusInterfaceName;
import org.freedesktop.dbus.interfaces.DBusInterface;

/**
 * The buttons of a Linux music app, as the MPRIS standard names them on D-Bus (interface
 * {@code org.mpris.MediaPlayer2.Player}). dbus-java turns each call on this interface into a message to the app.
 * The method names must stay exactly as MPRIS spells them (capital first letter).
 */
@DBusInterfaceName("org.mpris.MediaPlayer2.Player")
public interface MprisPlayer extends DBusInterface {
    void PlayPause();

    void Pause();

    void Play();

    void Next();

    void Previous();

    /** Moves by this many microseconds (negative = back). */
    void Seek(long offsetMicros);

    /** Jumps to this position (microseconds) of the track with this id. */
    void SetPosition(DBusPath trackId, long positionMicros);

    /** Opens and plays an address the app understands (Spotify: {@code spotify:playlist:...}). */
    void OpenUri(String uri);
}
