package net.foxglove.icraft.client.computer;

import com.mojang.logging.LogUtils;
import net.foxglove.icraft.client.DockControl;
import net.foxglove.icraft.client.IpodPlayer;
import net.foxglove.icraft.client.IpodSettings;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The iPod as a remote for the music app on the computer (B21): the "Computer" row. While Computer mode is on, the
 * wheel, the keys, the HUD and the fullscreen view work on the app instead of on the iPod's own music (IpodPlayer's
 * controls and getters ask {@link #isActive()} first). The sound comes from the app itself: only this player hears
 * it, nothing goes to the server, no dock and no speakers. One source at a time: turning it on stops the iPod's own
 * music, starting iPod music turns it off ({@link #deactivate()}).
 *
 * <p>The system's media controls ({@link MediaRemote}) are only ever touched by one background thread, "iCraft
 * computer": it asks the apps every half second what they play and works off the button presses queued by the game.
 * The game reads the latest answer ({@link #apps()}) and never waits. The thread runs while Computer mode is on or the
 * Computer page is open ({@link #keepAwake()}), and ends 30 s after that.
 */
public final class ComputerRemote {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long POLL_MS = 500;
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long RETRY_NANOS = TimeUnit.SECONDS.toNanos(10);

    /** What the Computer page can say. */
    public enum State { LOOKING, READY, UNSUPPORTED, UNAVAILABLE }

    private record Snapshot(State state, List<MediaApp> apps) {}

    // the playlists of one app (null list = it offers none), and when they were read
    private record PlaylistSnapshot(String appId, @Nullable List<Playlist> playlists, long readAt) {}

    @FunctionalInterface
    private interface Action {
        void run(MediaRemote remote, String appId) throws Exception;
    }

    private record Command(String appId, Action action) {}

    private static volatile Snapshot snapshot = new Snapshot(State.LOOKING, List.of());
    private static volatile boolean active;
    @Nullable
    private static volatile UUID ipod;            // the iPod that controls the app
    @Nullable
    private static volatile String fixedId;       // the app picked on the Computer page (null = automatic)
    @Nullable
    private static volatile String lastPlayingId; // the app that played last (automatic choice when none plays)
    private static volatile long wantedAt = System.nanoTime();

    // ---- volume: the last value asked for, applied by the worker once per round (scrolling asks many times) ----
    private static final long VOLUME_HOLD_NANOS = TimeUnit.MILLISECONDS.toNanos(1500);
    private static volatile double wantedVolume = -1;   // -1 = nothing to send
    private static volatile double shownVolume = -1;    // what the bar shows right after a change
    private static volatile double volumeBefore = -1;   // what the app reported before the change
    private static volatile long volumeChangedAt;
    @Nullable
    private static volatile String volumeAppId;
    private static final Set<String> IGNORES_VOLUME = ConcurrentHashMap.newKeySet(); // apps that did not follow

    // ---- playlists (fullscreen view): read for the current app while the view asks for them ----
    private static final long PLAYLIST_REFRESH_NANOS = TimeUnit.SECONDS.toNanos(5);
    @Nullable
    private static volatile PlaylistSnapshot playlistSnapshot;
    private static volatile long playlistsWantedAt;

    private static final LinkedBlockingQueue<Command> COMMANDS = new LinkedBlockingQueue<>();
    private static final Object LOCK = new Object();
    private static Thread worker; // guarded by LOCK
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private ComputerRemote() {}

    /** The Flatpak app id when the game runs inside a Flatpak sandbox (e.g. a Prism Flatpak), else null. */
    @Nullable
    public static String flatpakId() {
        String id = System.getenv("FLATPAK_ID");
        return id == null || id.isBlank() ? null : id;
    }

    /** True on the systems this version supports (Linux for now; Windows and macOS come later). */
    public static boolean supported() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
    }

    // The backend of this system. Only called on the worker thread; MprisRemote (and with it dbus-java) is only
    // loaded here, so a system without it never touches those classes.
    private static MediaRemote openBackend() throws Exception {
        return new MprisRemote();
    }

    // ---- turning it on and off ----

    /**
     * Computer mode on: the iPod {@code ipodId} controls the app {@code appId} (the row clicked; it stays the chosen
     * one until it closes). What the iPod plays stops first, and the player's dock too.
     */
    public static void activate(@Nullable UUID ipodId, String appId) {
        IpodPlayer.stop();
        if (DockControl.isActive()) DockControl.stop();
        ipod = ipodId;
        fixedId = appId;
        active = true;
        keepAwake();
    }

    /** Computer mode off (iPod music starts, the player leaves the world, or the "stop" row). The app plays on. */
    public static void deactivate() {
        active = false;
    }

    public static boolean isActive() {
        return active;
    }

    /** Keeps the worker running for 30 more seconds (and starts it). Called every tick while it is needed. */
    public static void keepAwake() {
        wantedAt = System.nanoTime();
        if (!supported()) {
            snapshot = new Snapshot(State.UNSUPPORTED, List.of());
            return;
        }
        synchronized (LOCK) {
            if (worker == null) {
                worker = new Thread(ComputerRemote::work, "iCraft computer");
                worker.setDaemon(true);
                worker.start();
            }
        }
    }

    /** Every client tick (ClientEvents). */
    public static void tick() {
        if (active) keepAwake();
        // the app starts playing: the game's music that already runs stops too (new music is held back in
        // ClientEvents.onPlaySound), the same as when the iPod starts a song
        boolean counting = countsForGameMusic();
        if (counting && !wasCounting && IpodSettings.silenceBackgroundMusic()) {
            net.minecraft.client.Minecraft.getInstance().getMusicManager().stopPlaying();
        }
        wasCounting = counting;
    }

    private static boolean wasCounting; // countsForGameMusic() in the last tick (client thread only)

    // ---- what the game reads ----

    public static State state() {
        return snapshot.state();
    }

    /** The apps found by the last look, in the order the system lists them. */
    public static List<MediaApp> apps() {
        return snapshot.apps();
    }

    /** The app the iPod controls: the one picked, else the one that plays, else the one that played last, else the first. */
    @Nullable
    public static MediaApp current() {
        List<MediaApp> apps = snapshot.apps();
        String fixed = fixedId;
        if (fixed != null) {
            for (MediaApp app : apps) if (app.id().equals(fixed)) return app;
        }
        for (MediaApp app : apps) if (app.now().status() == NowPlaying.Status.PLAYING) return app;
        String last = lastPlayingId;
        if (last != null) {
            for (MediaApp app : apps) if (app.id().equals(last)) return app;
        }
        return apps.isEmpty() ? null : apps.get(0);
    }

    /** True while Computer mode is on and there is an app to control (the HUD shows it then). */
    public static boolean hasTrack() {
        return active && current() != null;
    }

    public static boolean isPlaying() {
        MediaApp app = current();
        return app != null && app.now().status() == NowPlaying.Status.PLAYING;
    }

    public static boolean isPaused() {
        return !isPlaying();
    }

    /** The track's title; without one, the app's name. */
    public static Component title() {
        MediaApp app = current();
        if (app == null) return Component.empty();
        return Component.literal(app.now().title().isEmpty() ? app.name() : app.now().title());
    }

    /** "Artist - Album", or whichever of the two the app says; without both, the app's name. */
    public static Component subtitle() {
        MediaApp app = current();
        if (app == null) return Component.empty();
        NowPlaying now = app.now();
        String text = now.artist().isEmpty() ? now.album()
                : now.album().isEmpty() ? now.artist() : now.artist() + " - " + now.album();
        return Component.literal(text.isEmpty() || now.title().isEmpty() ? app.name() : text);
    }

    @Nullable
    public static Path cover() {
        MediaApp app = current();
        return app != null ? ComputerCovers.get(app.now().artUrl()) : null;
    }

    /** Position and length for the fullscreen time bar, or null if the app does not tell. */
    @Nullable
    public static IpodPlayer.Timeline timeline() {
        MediaApp app = current();
        if (app == null) return null;
        double length = app.now().lengthSeconds();
        double position = app.now().positionNow();
        return length > 0 && position >= 0 ? new IpodPlayer.Timeline(position, length) : null;
    }

    public static boolean canSeek() {
        MediaApp app = current();
        return app != null && app.now().canSeek();
    }

    /** The app plays and counts as playing (Settings): the game's own music stays off. */
    public static boolean countsForGameMusic() {
        return active && isPlaying() && IpodSettings.computerCountsAsPlaying();
    }

    /**
     * Like music in the ears: counts as playing and the controlling iPod is in the player's inventory (not in a dock).
     * The world gets quieter and others see headphones.
     */
    public static boolean playsOnYou() {
        return countsForGameMusic() && IpodPlayer.carriedIpod(ipod) != null;
    }

    /** The colour of the controlling iPod while it plays on the player (headphones), or null. */
    @Nullable
    public static IpodColor playingColor() {
        if (!playsOnYou()) return null;
        ItemStack stack = IpodPlayer.carriedIpod(ipod);
        return stack != null && stack.getItem() instanceof IpodItem item ? item.getColor() : null;
    }

    // ---- volume ----

    /**
     * The app's own volume for the bar (0 to 1), or -1 when it cannot be set from here: the app does not tell its
     * volume, or it did not follow the last change (some apps ignore it). Right after a change the new value.
     */
    public static double volume() {
        MediaApp app = current();
        if (app == null || IGNORES_VOLUME.contains(app.id())) return -1;
        if (app.id().equals(volumeAppId) && System.nanoTime() - volumeChangedAt < VOLUME_HOLD_NANOS) return shownVolume;
        return app.now().volume();
    }

    /** Sets the app's own volume (the wheel's scroll, the fullscreen bar). Ignored when {@link #volume()} is -1. */
    public static void setVolume(double volume) {
        MediaApp app = current();
        if (!active || app == null || volume() < 0) return;
        double v = Math.clamp(volume, 0.0, 1.0);
        if (!app.id().equals(volumeAppId) || System.nanoTime() - volumeChangedAt >= VOLUME_HOLD_NANOS) {
            volumeBefore = app.now().volume(); // the value to compare with once the change had time to arrive
        }
        volumeAppId = app.id();
        shownVolume = v;
        wantedVolume = v;
        volumeChangedAt = System.nanoTime();
        COMMANDS.add(new Command(app.id(), (remote, id) -> {})); // an empty slip wakes the worker at once
        keepAwake();
    }

    // ---- playlists (fullscreen view) ----

    /** The fullscreen view is open in Computer mode: keep the current app's playlists fresh. Every tick. */
    public static void wantPlaylists() {
        playlistsWantedAt = System.nanoTime();
        keepAwake();
    }

    /** The current app's playlists: null when it offers none (or they are not read yet), else the list. */
    @Nullable
    public static List<Playlist> playlists() {
        MediaApp app = current();
        PlaylistSnapshot snap = playlistSnapshot;
        return app != null && snap != null && snap.appId().equals(app.id()) ? snap.playlists() : null;
    }

    public static void playPlaylist(String playlistId) {
        send((remote, id) -> remote.playPlaylist(id, playlistId));
    }

    // ---- the buttons (queued for the worker) ----

    public static void playPause() {
        send(MediaRemote::playPause);
    }

    public static void next() {
        send(MediaRemote::next);
    }

    public static void previous() {
        send(MediaRemote::previous);
    }

    /** Hold to skip: forwards or backwards by this many seconds. */
    public static void skipSeconds(double delta) {
        send((remote, id) -> remote.seek(id, delta));
    }

    /** A click on the time bar: to this second (by the track's id when the app gives one, else as a jump). */
    public static void seekTo(double seconds) {
        MediaApp app = current();
        if (app == null || !app.now().canSeek()) return;
        String track = app.now().trackId();
        double from = app.now().positionNow();
        if (track != null) send((remote, id) -> remote.setPosition(id, track, seconds));
        else if (from >= 0) send((remote, id) -> remote.seek(id, seconds - from));
    }

    private static void send(Action action) {
        MediaApp app = current();
        if (!active || app == null) return;
        COMMANDS.add(new Command(app.id(), action));
        keepAwake();
    }

    // ---- the worker thread ----

    private static void work() {
        MediaRemote remote = null;
        long retryAt = 0;
        try {
            while (true) {
                synchronized (LOCK) {
                    if (!active && System.nanoTime() - wantedAt > IDLE_NANOS) {
                        worker = null; // keepAwake starts a new one when needed
                        return;
                    }
                }
                if (remote == null) {
                    if (System.nanoTime() - retryAt < 0) {
                        COMMANDS.clear(); // nobody to send them to
                        Thread.sleep(POLL_MS);
                        continue;
                    }
                    try {
                        remote = openBackend();
                    } catch (Throwable e) { // includes a missing library (NoClassDefFoundError)
                        report("open", "The computer's media controls cannot be reached (no D-Bus session bus?): " + e);
                        snapshot = new Snapshot(State.UNAVAILABLE, List.of());
                        retryAt = System.nanoTime() + RETRY_NANOS;
                        continue;
                    }
                }
                Command command = COMMANDS.poll(POLL_MS, TimeUnit.MILLISECONDS);
                if (command != null) {
                    for (; command != null; command = COMMANDS.poll()) {
                        try {
                            command.action().run(remote, command.appId());
                        } catch (Exception e) {
                            LOGGER.debug("Media control for {} failed", command.appId(), e); // e.g. the app just closed
                        }
                    }
                    Thread.sleep(150); // give the app a moment, then show what changed
                }
                try {
                    applyVolume(remote);
                    update(remote.poll());
                    readPlaylists(remote);
                } catch (Throwable e) {
                    report("poll", "Lost the connection to the computer's media controls: " + e);
                    remote.close();
                    remote = null;
                    snapshot = new Snapshot(State.UNAVAILABLE, List.of());
                    retryAt = System.nanoTime() + RETRY_NANOS;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            if (remote != null) remote.close();
            synchronized (LOCK) {
                if (worker == Thread.currentThread()) worker = null;
            }
        }
    }

    // sends the last volume asked for (if any); a failure only means this app does not take it
    private static void applyVolume(MediaRemote remote) {
        double v = wantedVolume;
        String id = volumeAppId;
        if (v < 0 || id == null) return;
        wantedVolume = -1;
        try {
            remote.setVolume(id, v);
        } catch (Exception e) {
            IGNORES_VOLUME.add(id);
            LOGGER.debug("Volume for {} failed", id, e);
        }
    }

    // reads the current app's playlists when the fullscreen view wants them: at once for a new app, then every 5 s
    private static void readPlaylists(MediaRemote remote) {
        if (System.nanoTime() - playlistsWantedAt > TimeUnit.SECONDS.toNanos(2)) return; // nobody looks
        MediaApp app = current();
        if (app == null) return;
        PlaylistSnapshot snap = playlistSnapshot;
        if (snap != null && snap.appId().equals(app.id()) && System.nanoTime() - snap.readAt() < PLAYLIST_REFRESH_NANOS) return;
        List<Playlist> list;
        try {
            list = remote.playlists(app.id());
        } catch (Exception e) {
            list = null; // treated like an app without playlists
        }
        playlistSnapshot = new PlaylistSnapshot(app.id(), list == null ? null : List.copyOf(list), System.nanoTime());
    }

    private static void update(List<MediaApp> apps) {
        snapshot = new Snapshot(State.READY, List.copyOf(apps));
        String fixed = fixedId;
        if (fixed != null && apps.stream().noneMatch(app -> app.id().equals(fixed))) {
            fixedId = null; // the picked app has closed: back to the automatic choice
        }
        for (MediaApp app : apps) {
            if (app.now().status() == NowPlaying.Status.PLAYING) {
                lastPlayingId = app.id();
                break;
            }
        }
        // a volume change that had time to arrive but the app still reports the old value: it ignores us
        String volumeId = volumeAppId;
        if (volumeId != null && wantedVolume < 0 && System.nanoTime() - volumeChangedAt >= VOLUME_HOLD_NANOS
                && Math.abs(shownVolume - volumeBefore) > 0.02) {
            for (MediaApp app : apps) {
                if (app.id().equals(volumeId) && Math.abs(app.now().volume() - volumeBefore) <= 0.001) {
                    IGNORES_VOLUME.add(volumeId);
                }
            }
            volumeAppId = null; // checked once
        }
    }

    // one warning per kind of problem, not every half second
    private static void report(String key, String message) {
        if (REPORTED.add(key)) LOGGER.warn(message);
    }
}
