package net.foxglove.icraft.client.computer;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The media controls of one operating system (B21): which music apps run, what they play, and the buttons. One
 * implementation per system (Linux: {@link MprisRemote}, Windows: {@link WindowsRemote}); macOS maybe later. No
 * Minecraft classes.
 *
 * <p>Every method may block for a moment (it asks other programs), so only the "iCraft computer" thread of
 * {@link ComputerRemote} calls them, never the game's render or tick thread. Any of them may throw: the caller
 * catches everything.
 */
public interface MediaRemote extends AutoCloseable {

    /** The apps that are running now, each with its current track. Empty when none runs. */
    List<MediaApp> poll() throws Exception;

    void playPause(String appId) throws Exception;

    /** Pauses (nothing happens if it is paused already, unlike {@link #playPause}). */
    void pause(String appId) throws Exception;

    /** Plays (nothing happens if it plays already). */
    void play(String appId) throws Exception;

    void next(String appId) throws Exception;

    void previous(String appId) throws Exception;

    /** Jumps forwards (positive) or backwards (negative) within the track. */
    void seek(String appId, double offsetSeconds) throws Exception;

    /** Jumps to this second of the track {@code trackId} (the app ignores it if another track plays by now). */
    void setPosition(String appId, String trackId, double seconds) throws Exception;

    /** Sets the app's own volume (0 to 1). Some apps ignore it. */
    void setVolume(String appId, double volume) throws Exception;

    /** The app's playlists; empty when it has none, null when it does not offer playlists at all. */
    @Nullable
    List<Playlist> playlists(String appId) throws Exception;

    /** The id of the playlist the app plays now (an id from {@link #playlists}), or null when it does not say. */
    @Nullable
    String activePlaylist(String appId) throws Exception;

    /** Starts one of the app's playlists (an id from {@link #playlists}). */
    void playPlaylist(String appId, String playlistId) throws Exception;

    /** Hands the app an address to open and play (a playlist shortcut, e.g. {@code spotify:playlist:...}). */
    void openUri(String appId, String uri) throws Exception;

    /**
     * True when opening a new connection takes too long for the shutdown hook (Windows starts PowerShell, a second or
     * two): the hook then uses the worker's open one. False on Linux, where the hook opens its own (as tested in 0.9.0).
     */
    default boolean slowToOpen() {
        return false;
    }

    /** Lets go of the connection. Never throws. */
    @Override
    void close();
}
