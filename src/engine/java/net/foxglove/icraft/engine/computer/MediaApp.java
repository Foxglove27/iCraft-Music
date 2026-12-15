package net.foxglove.icraft.engine.computer;

/**
 * One music app found on the computer (B21).
 *
 * @param id   how the backend finds it again (on Linux its D-Bus name, e.g. {@code org.mpris.MediaPlayer2.spotify}; on
 *             Windows the app's id from Windows, e.g. {@code Spotify.exe} or {@code SpotifyAB.SpotifyMusic_...!Spotify},
 *             with {@code #2} for a second session of the same app)
 * @param name what the player sees (e.g. "Spotify", "Mozilla Firefox")
 * @param now  its current track and state
 */
public record MediaApp(String id, String name, NowPlaying now) {}
