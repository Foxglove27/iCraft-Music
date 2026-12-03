package net.foxglove.icraft.client.computer;

import com.mojang.logging.LogUtils;
import net.foxglove.icraft.client.DockControl;
import net.foxglove.icraft.client.IpodMute;
import net.foxglove.icraft.client.IpodPlayer;
import net.foxglove.icraft.client.IpodSettings;
import net.foxglove.icraft.client.audio.LocalMusic;
import net.foxglove.icraft.item.IpodColor;
import net.foxglove.icraft.item.IpodItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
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
 *
 * <p>Mute works like on the iPod: the app's own volume goes to 0 (and back), or, for an app that ignores its volume,
 * it is paused. Leaving the world or closing the game pauses the app ({@link #leave()}, a shutdown hook).
 */
public final class ComputerRemote {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long POLL_MS = 500;
    private static final long IDLE_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long RETRY_NANOS = TimeUnit.SECONDS.toNanos(10);

    /** What the Computer page can say. */
    public enum State { LOOKING, READY, UNSUPPORTED, UNAVAILABLE }

    private record Snapshot(State state, List<MediaApp> apps) {}

    // the playlists of one app (null list = it offers none), its shortcuts from ipod/computer/, and when they were read
    private record PlaylistSnapshot(String appId, @Nullable List<Playlist> playlists, List<Playlist> shortcuts, long readAt) {}

    // what leaving the world or closing the game does to the app: pause it, and give back the volume a mute took
    private record LeaveOrder(String appId, double restoreVolume) {}

    // how the controlled app is muted: not at all, by its own volume (0 now, restoreVolume later), or paused
    private enum Mute { NONE, VOLUME, PAUSE }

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

    // ---- mute (client thread; volatile because the shutdown hook reads them too) ----
    private static final long MUTE_PAUSE_GRACE_NANOS = TimeUnit.MILLISECONDS.toNanos(1500);
    private static volatile Mute mute = Mute.NONE;
    @Nullable
    private static volatile String muteAppId;      // the app the mute was done to
    private static volatile double restoreVolume;  // its volume before the mute (Mute.VOLUME)
    private static boolean pausedByMute;           // Mute.PAUSE: it played and our Pause stopped it
    private static long mutePausedAt;              // when that Pause was sent

    // ---- leaving: the order the worker (or, when the game closes, the shutdown hook) carries out ----
    @Nullable
    private static volatile LeaveOrder pendingLeave;
    private static boolean shutdownHookAdded;      // guarded by LOCK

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

    /** Computer mode off (iPod music starts, or the "stop" row). The app plays on; a mute is undone in the next tick. */
    public static void deactivate() {
        active = false;
    }

    /**
     * The player leaves the world (and with it, possibly, the game): the controlled app is paused and gets back the
     * volume a mute took, then Computer mode ends. If the game closes before the worker gets to it, the shutdown
     * hook does it.
     */
    public static void leave() {
        if (!active) return;
        LeaveOrder order = leaveOrderNow();
        if (order != null) {
            pendingLeave = order;
            COMMANDS.add(new Command(order.appId(), (remote, id) -> {
                carryOut(remote, order);
                if (pendingLeave == order) pendingLeave = null;
            }));
            keepAwake();
        }
        mute = Mute.NONE; // the order gives the volume back, so the next tick must not do it again
        muteAppId = null;
        deactivate();
    }

    /** The iPod that controls the app (null outside Computer mode or for an iPod without an id). */
    @Nullable
    public static UUID ipod() {
        return active ? ipod : null;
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
            if (!shutdownHookAdded) {
                shutdownHookAdded = true;
                try {
                    Runtime.getRuntime().addShutdownHook(new Thread(ComputerRemote::onShutdown, "iCraft computer shutdown"));
                } catch (IllegalStateException e) {
                    // the game is closing already
                }
            }
        }
    }

    /** Every client tick (ClientEvents). */
    public static void tick() {
        if (active) keepAwake();
        tickMute();
        // the app starts playing: the game's music that already runs stops too (new music is held back in
        // ClientEvents.onPlaySound), the same as when the iPod starts a song
        boolean counting = countsForGameMusic();
        if (counting && !wasCounting && IpodSettings.silenceBackgroundMusic()) {
            net.minecraft.client.Minecraft.getInstance().getMusicManager().stopPlaying();
        }
        wasCounting = counting;
    }

    private static boolean wasCounting; // countsForGameMusic() in the last tick (client thread only)

    // Mute follows IpodMute (the double-click, the key) for the controlling iPod, like the iPod's own music: the
    // app's volume goes to 0 and back, or the app is paused when it does not take a volume. Client thread.
    private static void tickMute() {
        boolean silenced = active && IpodMute.silences(ipod);
        MediaApp app = current();
        if (mute != Mute.NONE) {
            boolean otherApp = app != null && !app.id().equals(muteAppId); // the automatic choice moved on
            if (!silenced || otherApp) unmuteApp(active && !otherApp);
        }
        if (silenced && mute == Mute.NONE && app != null) muteApp(app);
        String id = muteAppId;
        if (mute == Mute.VOLUME && id != null && IGNORES_VOLUME.contains(id)) {
            // the app did not follow the 0: pause it instead (the volume stays as it was, so nothing to give back)
            mute = Mute.PAUSE;
            pauseForMute(app);
        } else if (mute == Mute.PAUSE && app != null && app.now().status() == NowPlaying.Status.PLAYING
                && System.nanoTime() - mutePausedAt > MUTE_PAUSE_GRACE_NANOS) {
            // played again (the wheel, a key, or in the app itself): the mute is over, so "Muted" never shows while
            // the app can be heard
            mute = Mute.NONE;
            muteAppId = null;
            IpodMute.release(ipod);
        }
    }

    private static void muteApp(MediaApp app) {
        double volume = volume(); // before mute is set: afterwards volume() answers restoreVolume
        muteAppId = app.id();
        if (volume >= 0) {
            restoreVolume = volume;
            mute = Mute.VOLUME;
            sendVolume(app.id(), 0, volume);
        } else {
            mute = Mute.PAUSE;
            pauseForMute(app);
        }
    }

    private static void pauseForMute(@Nullable MediaApp app) {
        String id = muteAppId;
        pausedByMute = app != null && app.id().equals(id) && app.now().status() == NowPlaying.Status.PLAYING;
        mutePausedAt = System.nanoTime();
        if (pausedByMute) sendTo(id, MediaRemote::pause);
    }

    // undoes the mute: the volume comes back; a paused app plays again only if resume (not when Computer mode ended,
    // since the iPod's own music may be starting)
    private static void unmuteApp(boolean resume) {
        String id = muteAppId;
        if (id != null) {
            if (mute == Mute.VOLUME) sendVolume(id, restoreVolume, 0);
            else if (mute == Mute.PAUSE && pausedByMute && resume) sendTo(id, MediaRemote::play);
        }
        mute = Mute.NONE;
        muteAppId = null;
    }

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
        if (mute == Mute.VOLUME && app.id().equals(muteAppId)) return restoreVolume; // like the iPod: the bar keeps it
        if (app.id().equals(volumeAppId) && System.nanoTime() - volumeChangedAt < VOLUME_HOLD_NANOS) return shownVolume;
        return app.now().volume();
    }

    /** Sets the app's own volume (the wheel's scroll, the fullscreen bar). Ignored when {@link #volume()} is -1. */
    public static void setVolume(double volume) {
        MediaApp app = current();
        if (!active || app == null || volume() < 0) return;
        double v = Math.clamp(volume, 0.0, 1.0);
        if (mute == Mute.VOLUME && app.id().equals(muteAppId)) {
            restoreVolume = v; // muted: the app stays at 0, the new volume comes with the unmute
            return;
        }
        boolean newChange = !app.id().equals(volumeAppId) || System.nanoTime() - volumeChangedAt >= VOLUME_HOLD_NANOS;
        // the value to compare with once the change had time to arrive (the first of a scroll burst)
        sendVolume(app.id(), v, newChange ? app.now().volume() : volumeBefore);
    }

    // writes a volume on the whiteboard for the worker (only the last one is sent) and wakes it
    private static void sendVolume(String appId, double volume, double before) {
        volumeBefore = before;
        volumeAppId = appId;
        shownVolume = volume;
        wantedVolume = volume;
        volumeChangedAt = System.nanoTime();
        COMMANDS.add(new Command(appId, (remote, id) -> {})); // an empty slip wakes the worker at once
        keepAwake();
    }

    // ---- playlists (fullscreen view) ----

    /** The fullscreen view is open in Computer mode: keep the current app's playlists fresh. Every tick. */
    public static void wantPlaylists() {
        playlistsWantedAt = System.nanoTime();
        keepAwake();
    }

    /**
     * The current app's playlists for the panel: first its shortcuts from {@code ipod/computer/<app>.txt}, then the
     * playlists the app lists itself. Empty when there are none (or they are not read yet).
     */
    public static List<Playlist> playlists() {
        PlaylistSnapshot snap = currentPlaylists();
        if (snap == null) return List.of();
        if (snap.playlists() == null || snap.playlists().isEmpty()) return snap.shortcuts();
        List<Playlist> all = new ArrayList<>(snap.shortcuts());
        all.addAll(snap.playlists());
        return all;
    }

    /** True when the panel should say how to add shortcuts: Spotify (which lists no playlists itself) and no file yet. */
    public static boolean shortcutHint() {
        PlaylistSnapshot snap = currentPlaylists();
        return snap != null && AppShortcuts.appKey(snap.appId()).equals("spotify") && snap.shortcuts().isEmpty()
                && (snap.playlists() == null || snap.playlists().isEmpty());
    }

    @Nullable
    private static PlaylistSnapshot currentPlaylists() {
        MediaApp app = current();
        PlaylistSnapshot snap = playlistSnapshot;
        return app != null && snap != null && snap.appId().equals(app.id()) ? snap : null;
    }

    /** A click on the panel: a shortcut's address goes to the app, one of its own playlists is started by its id. */
    public static void playPlaylist(Playlist playlist) {
        if (playlist.shortcut()) send((remote, id) -> remote.openUri(id, playlist.id()));
        else send((remote, id) -> remote.playPlaylist(id, playlist.id()));
    }

    /** The folder of the shortcut files, {@code ipod/computer/} (created with the library). */
    public static Path shortcutFolder() {
        return LocalMusic.libraryRoot().resolve("computer");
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

    // a button for one app, also outside Computer mode (undoing a mute)
    private static void sendTo(@Nullable String appId, Action action) {
        if (appId == null) return;
        COMMANDS.add(new Command(appId, action));
        keepAwake();
    }

    // ---- leaving ----

    // what leaving does now: pause the app the iPod controls (or the muted one) and give back a mute's volume
    @Nullable
    private static LeaveOrder leaveOrderNow() {
        String muted = muteAppId;
        MediaApp app = current();
        String id = mute != Mute.NONE && muted != null ? muted : app != null ? app.id() : null;
        return id == null ? null : new LeaveOrder(id, mute == Mute.VOLUME ? restoreVolume : -1);
    }

    // Pause first, then the volume, so a muted app does not get loud for a moment. Both can be done twice.
    private static void carryOut(MediaRemote remote, LeaveOrder order) throws Exception {
        remote.pause(order.appId());
        if (order.restoreVolume() >= 0) remote.setVolume(order.appId(), order.restoreVolume());
    }

    // The game closes (the JVM shuts down): the worker is a daemon and dies with it, so the pause is sent from here,
    // over a connection of its own, waiting 1.5 s at most. A crash that kills the process is not covered.
    private static void onShutdown() {
        LeaveOrder order = pendingLeave;
        if (order == null && active) order = leaveOrderNow();
        if (order == null) return;
        LeaveOrder last = order;
        Thread sender = new Thread(() -> {
            try (MediaRemote remote = openBackend()) {
                carryOut(remote, last);
            } catch (Throwable e) {
                // the game is closing; nothing more to do
            }
        }, "iCraft computer pause");
        sender.setDaemon(true);
        sender.start();
        try {
            sender.join(1500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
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
        // the shortcut file is read again every 5 s too, so an edit shows up without a restart
        List<Playlist> shortcuts = AppShortcuts.read(AppShortcuts.fileFor(shortcutFolder(), app.id()));
        playlistSnapshot = new PlaylistSnapshot(app.id(), list == null ? null : List.copyOf(list), shortcuts, System.nanoTime());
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
