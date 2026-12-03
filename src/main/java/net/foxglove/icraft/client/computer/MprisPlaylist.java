package net.foxglove.icraft.client.computer;

import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.Struct;
import org.freedesktop.dbus.annotations.Position;

/**
 * One playlist as MPRIS sends it: a D-Bus struct of an object path and two strings (type {@code (oss)}). dbus-java
 * fills the fields in the order of their {@code @Position}.
 */
public final class MprisPlaylist extends Struct {
    @Position(0)
    public final DBusPath id;
    @Position(1)
    public final String name;
    @Position(2)
    public final String icon; // a picture address; not used

    public MprisPlaylist(DBusPath id, String name, String icon) {
        this.id = id;
        this.name = name;
        this.icon = icon;
    }
}
