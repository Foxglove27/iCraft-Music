package net.foxglove.icraft.engine.computer;

import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Playlist shortcuts for an app that does not list its own playlists (B21; made for Spotify): the player writes them
 * into {@code ipod/computer/<app>.txt}, one per line as {@code Name | link}, and a click hands the link to the app
 * ({@link MediaRemote#openUri}). {@code <app>} is the app's short name, {@code spotify} for Spotify. Blank lines and
 * lines starting with {@code #} are skipped. No Minecraft classes, so it can be tested on its own.
 */
public final class AppShortcuts {
    static final long MAX_FILE_BYTES = 64 * 1024;
    static final int MAX_SHORTCUTS = 200;
    private static final String MPRIS_PREFIX = "org.mpris.MediaPlayer2.";
    // a Spotify web link, also with a language part: https://open.spotify.com/intl-de/playlist/37i9dQZF1DX...?si=...
    private static final Pattern SPOTIFY_LINK = Pattern.compile(
            "https?://open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(playlist|album|artist|track|show|episode)/([A-Za-z0-9]+)");
    // anything that starts like an address ("spotify:", "https:", "file:")
    private static final Pattern URI = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]*:\\S+");

    private AppShortcuts() {}

    /**
     * The short name of an app, used as the file name: {@code org.mpris.MediaPlayer2.spotify} (Linux), {@code Spotify.exe}
     * and {@code SpotifyAB.SpotifyMusic_...!Spotify} (Windows) all become {@code spotify}. Only letters, digits, - and _
     * stay, so the name can never leave the folder.
     */
    public static String appKey(String appId) {
        String rest = appId.startsWith(MPRIS_PREFIX) ? appId.substring(MPRIS_PREFIX.length()) : appId;
        rest = rest.replaceFirst("#\\d+$", ""); // Windows: a second session of the same app ("Chrome#2")
        int cut = Math.max(rest.lastIndexOf('!'), Math.max(rest.lastIndexOf('\\'), rest.lastIndexOf('/')));
        if (cut >= 0 && cut + 1 < rest.length()) rest = rest.substring(cut + 1); // a Store app's part after '!', or a file name
        int dot = rest.indexOf('.'); // "firefox.instance_1_42" -> "firefox", "Spotify.exe" -> "spotify"
        String key = (dot > 0 ? rest.substring(0, dot) : rest).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        return key.isEmpty() ? "app" : key;
    }

    /** The shortcuts file of an app in this folder ({@code ipod/computer/}). */
    public static Path fileFor(Path folder, String appId) {
        return folder.resolve(appKey(appId) + ".txt");
    }

    /** Reads a shortcuts file; empty if it is missing, too large or unreadable. */
    public static List<Playlist> read(Path file) {
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE_BYTES) return List.of();
            return parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** The shortcuts in a file's text, in file order (at most 200). */
    public static List<Playlist> parse(String content) {
        List<Playlist> list = new ArrayList<>();
        for (String line : content.split("\\R")) {
            if (list.size() >= MAX_SHORTCUTS) break;
            Playlist shortcut = parseLine(line, list.size() + 1);
            if (shortcut != null) list.add(shortcut);
        }
        return List.copyOf(list);
    }

    // "Name | link" or just "link"; null for a blank line, a comment or a line without an address
    @Nullable
    static Playlist parseLine(String line, int number) {
        String trimmed = line.strip();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return null;
        int bar = trimmed.lastIndexOf('|'); // links never hold a '|', names might
        String name = bar >= 0 ? trimmed.substring(0, bar).strip() : "";
        String uri = toUri(bar >= 0 ? trimmed.substring(bar + 1).strip() : trimmed);
        if (uri == null) return null;
        return new Playlist(uri, name.isEmpty() ? "Playlist " + number : name, true);
    }

    /**
     * The address to hand to the app: a Spotify web link becomes a {@code spotify:} address (which the Spotify app
     * plays at once), any other address stays as it is; null when the text is no address at all.
     */
    @Nullable
    static String toUri(String link) {
        Matcher spotify = SPOTIFY_LINK.matcher(link);
        if (spotify.lookingAt()) return "spotify:" + spotify.group(1) + ":" + spotify.group(2);
        return URI.matcher(link).matches() ? link : null;
    }
}
