package net.foxglove.icraft.engine.computer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The shortcut files in ipod/computer/: their names come from app ids, their lines become addresses. */
class AppShortcutsTest {

    @Test
    void appKeyFromLinuxAndWindowsIds() {
        assertEquals("spotify", AppShortcuts.appKey("org.mpris.MediaPlayer2.spotify"));
        assertEquals("firefox", AppShortcuts.appKey("org.mpris.MediaPlayer2.firefox.instance_1_42"));
        assertEquals("spotify", AppShortcuts.appKey("Spotify.exe"));
        assertEquals("spotify", AppShortcuts.appKey("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"));
        assertEquals("chrome", AppShortcuts.appKey("Chrome#2"));
    }

    @Test
    void appKeyNeverLeavesTheFolder() {
        assertEquals("evil", AppShortcuts.appKey("../../evil"));
        assertEquals("evil", AppShortcuts.appKey("..\\..\\evil"));
        assertEquals("app", AppShortcuts.appKey(""));
        assertEquals("app", AppShortcuts.appKey("..."));
    }

    @Test
    void spotifyWebLinksBecomeSpotifyAddresses() {
        assertEquals("spotify:playlist:37i9dQZF1DX",
                AppShortcuts.toUri("https://open.spotify.com/intl-de/playlist/37i9dQZF1DX?si=abc"));
        assertEquals("spotify:album:abc", AppShortcuts.toUri("https://open.spotify.com/album/abc"));
        assertEquals("spotify:album:abc", AppShortcuts.toUri("spotify:album:abc"));
        assertNull(AppShortcuts.toUri("not a link"));
    }

    @Test
    void lines() {
        assertEquals(new Playlist("spotify:playlist:x", "Chill", true), AppShortcuts.parseLine("Chill | spotify:playlist:x", 1));
        assertEquals(new Playlist("spotify:track:y", "Playlist 3", true), AppShortcuts.parseLine("spotify:track:y", 3));
        assertNull(AppShortcuts.parseLine("# a comment", 1));
        assertNull(AppShortcuts.parseLine("   ", 1));
        assertNull(AppShortcuts.parseLine("Name | no address", 1));
    }

    @Test
    void atMost200Shortcuts() {
        String file = "spotify:track:x\n".repeat(250);
        List<Playlist> list = AppShortcuts.parse(file);
        assertEquals(AppShortcuts.MAX_SHORTCUTS, list.size());
    }
}
