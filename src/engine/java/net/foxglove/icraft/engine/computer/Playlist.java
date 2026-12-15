package net.foxglove.icraft.engine.computer;

/**
 * One playlist of a music app on the computer (B21), for the fullscreen view's playlist panel.
 *
 * @param id       how the app finds it again (on Linux an object path, e.g. {@code /org/strawberry/playlists/3}; Windows
 *                 lists no playlists); for
 *                 a shortcut the address handed to the app (e.g. {@code spotify:playlist:...})
 * @param name     what the player sees
 * @param shortcut true for a line from {@code ipod/computer/<app>.txt} ({@link AppShortcuts}), false for one of the
 *                 app's own playlists
 */
public record Playlist(String id, String name, boolean shortcut) {}
