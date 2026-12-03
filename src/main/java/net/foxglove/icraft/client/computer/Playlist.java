package net.foxglove.icraft.client.computer;

/**
 * One playlist of a music app on the computer (B21), for the fullscreen view's playlist panel.
 *
 * @param id   how the app finds it again (on Linux an object path, e.g. {@code /org/strawberry/playlists/3})
 * @param name what the player sees
 */
public record Playlist(String id, String name) {}
