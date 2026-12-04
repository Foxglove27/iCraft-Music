package net.foxglove.icraft.client.computer;

import org.freedesktop.dbus.Container;
import org.freedesktop.dbus.DBusPath;
import org.freedesktop.dbus.connections.impl.DBusConnection;
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder;
import org.freedesktop.dbus.exceptions.DBusException;
import org.freedesktop.dbus.interfaces.DBus;
import org.freedesktop.dbus.interfaces.Properties;
import org.freedesktop.dbus.types.UInt32;
import org.freedesktop.dbus.types.Variant;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Linux media controls (B21): MPRIS over the D-Bus session bus. Every music app on a Linux desktop (Spotify,
 * Firefox and Chrome tabs, VLC, Rhythmbox, ...) offers itself on the bus under a name starting with
 * {@code org.mpris.MediaPlayer2.}; this class lists those names, reads their properties and presses their buttons.
 * Uses the dbus-java library. No Minecraft classes, so it can be tested on its own.
 */
public final class MprisRemote implements MediaRemote {
    private static final String PREFIX = "org.mpris.MediaPlayer2.";
    private static final String PATH = "/org/mpris/MediaPlayer2";
    private static final String ROOT_INTERFACE = "org.mpris.MediaPlayer2";
    private static final String PLAYER_INTERFACE = "org.mpris.MediaPlayer2.Player";
    private static final String PLAYLISTS_INTERFACE = "org.mpris.MediaPlayer2.Playlists";
    private static final int MAX_PLAYLISTS = 200;

    private final DBusConnection connection;
    private final DBus bus;
    // the apps' properties objects and names, kept while they run (asked for again every poll otherwise)
    private final Map<String, Properties> properties = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();

    /** Connects to the session bus. Throws if there is none (no desktop session, a container, ...). */
    public MprisRemote() throws DBusException {
        connection = DBusConnectionBuilder.forSessionBus().withShared(false).build();
        bus = connection.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus.class);
    }

    @Override
    public List<MediaApp> poll() throws DBusException {
        List<MediaApp> apps = new ArrayList<>();
        List<String> running = new ArrayList<>();
        for (String name : bus.ListNames()) {
            if (name.startsWith(PREFIX)) running.add(name);
        }
        properties.keySet().retainAll(running); // forget the apps that have closed
        names.keySet().retainAll(running);
        for (String id : running) {
            try {
                Properties props = propertiesOf(id);
                Map<String, Variant<?>> player = props.GetAll(PLAYER_INTERFACE);
                apps.add(new MediaApp(id, nameOf(id, props), read(player)));
            } catch (RuntimeException e) {
                // an app that is just closing, or answers nonsense: leave it out this time
                properties.remove(id);
            }
        }
        return apps;
    }

    private Properties propertiesOf(String id) throws DBusException {
        Properties props = properties.get(id);
        if (props == null) {
            props = connection.getRemoteObject(id, PATH, Properties.class);
            properties.put(id, props);
        }
        return props;
    }

    // The app's own name ("Spotify"); without one, the part of its bus name after the prefix ("spotify")
    private String nameOf(String id, Properties props) {
        return names.computeIfAbsent(id, key -> {
            try {
                Object identity = props.Get(ROOT_INTERFACE, "Identity");
                if (identity instanceof String s && !s.isBlank()) return s;
            } catch (RuntimeException e) {
                // the property is optional in practice
            }
            String rest = key.substring(PREFIX.length());
            int dot = rest.indexOf('.'); // "firefox.instance_1_42" -> "firefox"
            return dot > 0 ? rest.substring(0, dot) : rest;
        });
    }

    /** Turns the properties of {@code org.mpris.MediaPlayer2.Player} into a {@link NowPlaying}. */
    static NowPlaying read(Map<String, Variant<?>> player) {
        long readAt = System.nanoTime();
        Map<?, ?> meta = value(player.get("Metadata")) instanceof Map<?, ?> m ? m : Map.of();
        String title = text(meta.get("xesam:title"));
        String artist = text(meta.get("xesam:artist"));
        String album = text(meta.get("xesam:album"));
        String art = text(meta.get("mpris:artUrl"));
        double length = micros(meta.get("mpris:length"));
        String trackId = text(meta.get("mpris:trackid"));
        NowPlaying.Status status = switch (text(player.get("PlaybackStatus"))) {
            case "Playing" -> NowPlaying.Status.PLAYING;
            case "Paused" -> NowPlaying.Status.PAUSED;
            default -> NowPlaying.Status.STOPPED;
        };
        return new NowPlaying(title, artist, album, art.isEmpty() ? null : art, status,
                micros(player.get("Position")), readAt, length, trackId.isEmpty() ? null : trackId,
                flag(player.get("CanSeek")), flag(player.get("CanGoNext")), flag(player.get("CanGoPrevious")),
                volume(player.get("Volume")));
    }

    // a D-Bus value comes wrapped in a Variant (sometimes twice); unwrap it
    @Nullable
    private static Object value(@Nullable Object o) {
        while (o instanceof Variant<?> v) o = v.getValue();
        return o;
    }

    // a string, an object path, or a list of strings (xesam:artist is a list: "A, B")
    private static String text(@Nullable Object o) {
        o = value(o);
        if (o instanceof String s) return s.strip();
        if (o instanceof DBusPath p) return p.getPath();
        if (o instanceof String[] list) return String.join(", ", list).strip();
        if (o instanceof Collection<?> list) {
            List<String> parts = new ArrayList<>();
            for (Object part : list) {
                String s = text(part);
                if (!s.isEmpty()) parts.add(s);
            }
            return String.join(", ", parts);
        }
        return "";
    }

    // microseconds (a signed or unsigned 64-bit number) to seconds; -1 = missing or nonsense
    private static double micros(@Nullable Object o) {
        o = value(o);
        if (!(o instanceof Number n)) return -1;
        double seconds = n.doubleValue() / 1_000_000.0;
        return seconds >= 0 ? seconds : -1;
    }

    // the volume (a double, 0 to 1, some apps go above); -1 = the app does not say
    private static double volume(@Nullable Object o) {
        o = value(o);
        return o instanceof Number n && n.doubleValue() >= 0 ? Math.min(1.0, n.doubleValue()) : -1;
    }

    private static boolean flag(@Nullable Object o) {
        return value(o) instanceof Boolean b && b;
    }

    private MprisPlayer player(String appId) throws DBusException {
        return connection.getRemoteObject(appId, PATH, MprisPlayer.class);
    }

    @Override
    public void playPause(String appId) throws DBusException {
        player(appId).PlayPause();
    }

    @Override
    public void pause(String appId) throws DBusException {
        player(appId).Pause();
    }

    @Override
    public void play(String appId) throws DBusException {
        player(appId).Play();
    }

    @Override
    public void next(String appId) throws DBusException {
        player(appId).Next();
    }

    @Override
    public void previous(String appId) throws DBusException {
        player(appId).Previous();
    }

    @Override
    public void seek(String appId, double offsetSeconds) throws DBusException {
        player(appId).Seek(Math.round(offsetSeconds * 1_000_000.0));
    }

    @Override
    public void setPosition(String appId, String trackId, double seconds) throws DBusException {
        player(appId).SetPosition(new DBusPath(trackId), Math.round(Math.max(0, seconds) * 1_000_000.0));
    }

    @Override
    public void setVolume(String appId, double volume) throws DBusException {
        propertiesOf(appId).Set(PLAYER_INTERFACE, "Volume", new Variant<>(Math.clamp(volume, 0.0, 1.0)));
    }

    @Override
    @Nullable
    public List<Playlist> playlists(String appId) throws DBusException {
        Map<String, Variant<?>> info;
        try {
            info = propertiesOf(appId).GetAll(PLAYLISTS_INTERFACE);
        } catch (RuntimeException e) {
            return null; // the app does not offer playlists (D-Bus answers with an error)
        }
        long count = value(info.get("PlaylistCount")) instanceof Number n ? n.longValue() : 0;
        if (count <= 0) return List.of();
        // the order must be one the app offers: its own ("UserDefined") if it has one, else its first
        String orderings = text(info.get("Orderings")); // a list, joined as "A, B"
        String order = orderings.contains("UserDefined") ? "UserDefined"
                : orderings.isEmpty() ? "Alphabetical" : orderings.split(", ")[0];
        MprisPlaylists source = connection.getRemoteObject(appId, PATH, MprisPlaylists.class);
        List<Playlist> list = new ArrayList<>();
        for (MprisPlaylist p : source.GetPlaylists(new UInt32(0), new UInt32(Math.min(count, MAX_PLAYLISTS)), order, false)) {
            if (p.id != null && p.name != null && !p.name.isBlank()) list.add(new Playlist(p.id.getPath(), p.name.strip(), false));
        }
        return list;
    }

    @Override
    @Nullable
    public String activePlaylist(String appId) throws DBusException {
        Object active;
        try {
            active = propertiesOf(appId).Get(PLAYLISTS_INTERFACE, "ActivePlaylist");
        } catch (RuntimeException e) {
            return null; // the app does not offer playlists
        }
        // MPRIS sends a "maybe playlist", type (b(oss)): a flag "valid", then the playlist (id, name, icon)
        Object[] maybe = parts(active);
        if (maybe == null || maybe.length < 2 || !flag(maybe[0])) return null;
        Object[] playlist = parts(maybe[1]);
        if (playlist == null || playlist.length < 1) return null;
        String id = text(playlist[0]);
        return id.isEmpty() ? null : id;
    }

    // the fields of a D-Bus struct: dbus-java hands one inside a Variant over as an array, a list or a Struct
    @Nullable
    private static Object[] parts(@Nullable Object o) {
        o = value(o);
        if (o instanceof Object[] array) return array;
        if (o instanceof List<?> list) return list.toArray();
        if (o instanceof Container struct) return struct.getParameters();
        return null;
    }

    @Override
    public void playPlaylist(String appId, String playlistId) throws DBusException {
        connection.getRemoteObject(appId, PATH, MprisPlaylists.class).ActivatePlaylist(new DBusPath(playlistId));
    }

    @Override
    public void openUri(String appId, String uri) throws DBusException {
        player(appId).OpenUri(uri);
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception e) {
            // closing anyway
        }
    }
}
