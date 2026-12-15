package net.foxglove.icraft.client.radio;

import net.foxglove.icraft.engine.radio.Playlists;
import net.foxglove.icraft.engine.radio.RadioException;
import net.foxglove.icraft.engine.radio.RadioStation;
import com.mojang.logging.LogUtils;
import net.foxglove.icraft.ClientConfig;
import net.foxglove.icraft.client.audio.LocalMusic;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The radio stations of the iPod's Radio menu (B20). They come from two places, both read again whenever the iPod
 * opens (the files are tiny):
 * <ul>
 *     <li>the folder {@code <game dir>/ipod/radio/}: a {@code .pls} or {@code .m3u} file is one station (named
 *     after the file, its addresses are the stream and its mirrors); a {@code .txt} file holds one station per
 *     line, {@code Name | address}, {@code address #Name} or just an address. A picture with the same name ({@code Cool FM.png}) is the
 *     station's cover, else {@code cover.png} (or .jpg) in the folder;</li>
 *     <li>the client config list {@code radioStations} (the same forms), shown after the folder's.</li>
 * </ul>
 */
public final class RadioStations {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MAX_FILE_BYTES = 64 * 1024;
    private static final int MAX_STATIONS = 200;
    private static final Set<String> REPORTED = new HashSet<>(); // problems already logged once
    private static final java.util.regex.Pattern ADDRESS_COMMENT = java.util.regex.Pattern.compile("(\\S+)\\s+#(.*)");
    private static final String[] PICTURES = {".png", ".jpg", ".jpeg"};

    private static List<RadioStation> stations = List.of();

    private RadioStations() {}

    /** The folder the station files are read from. */
    public static Path folder() {
        return LocalMusic.libraryRoot().resolve("radio").normalize();
    }

    /** The stations found by the last {@link #refresh()}: the folder's first, then the config's. */
    public static List<RadioStation> all() {
        return stations;
    }

    /** Reads the folder and the config again. Called when the iPod opens. */
    public static void refresh() {
        List<RadioStation> found = new ArrayList<>();
        Path dir = folder();
        Path folderCover = picture(dir, "cover");
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                List<Path> sorted = files.filter(Files::isRegularFile).sorted(LocalMusic.NATURAL).toList();
                for (Path file : sorted) {
                    if (found.size() >= MAX_STATIONS) break;
                    readFile(file, folderCover, found);
                }
            } catch (IOException e) {
                warnOnce("list", "Could not list the radio folder " + dir, e);
            }
        }
        for (String line : configLines()) {
            if (found.size() >= MAX_STATIONS) break;
            RadioStation station = parseLine(line, null);
            if (station != null) {
                found.add(station);
            } else if (!line.isBlank()) {
                warnOnce("config:" + line, "Ignoring the radio station \"" + line + "\" in the client config (expected Name | http(s)://address or http(s)://address #Name)", null);
            }
        }
        stations = List.copyOf(found);
    }

    private static List<? extends String> configLines() {
        try {
            return ClientConfig.RADIO_STATIONS.get();
        } catch (IllegalStateException e) {
            return List.of(); // the config is not loaded yet
        }
    }

    private static void readFile(Path file, @Nullable Path folderCover, List<RadioStation> into) {
        String fileName = file.getFileName().toString();
        String lower = fileName.toLowerCase(Locale.ROOT);
        boolean playlist = lower.endsWith(".pls") || lower.endsWith(".m3u") || lower.endsWith(".m3u8");
        boolean text = lower.endsWith(".txt");
        if (!playlist && !text) return; // pictures and anything else
        String content;
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                warnOnce("size:" + file, "Ignoring " + file + ": a station file may be at most 64 KiB", null);
                return;
            }
            content = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            // not UTF-8, or unreadable: try Latin-1 once before giving up
            try {
                content = Files.readString(file, StandardCharsets.ISO_8859_1);
            } catch (IOException again) {
                warnOnce("read:" + file, "Could not read the radio station file " + file, again);
                return;
            }
        }
        String baseName = LocalMusic.displayName(file);
        if (playlist) {
            try {
                List<String> urls = Playlists.urls(content);
                if (urls.isEmpty()) {
                    warnOnce("empty:" + file, "No http(s) address found in the radio station file " + file, null);
                    return;
                }
                Path cover = picture(file.getParent(), baseName);
                into.add(new RadioStation(baseName, urls, cover != null ? cover : folderCover));
            } catch (RadioException e) {
                warnOnce("hls:" + file, "Ignoring " + file + ": " + e.getMessage(), null);
            }
            return;
        }
        for (String line : content.split("\\R")) {
            if (into.size() >= MAX_STATIONS) return;
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            RadioStation station = parseLine(trimmed, folderCover);
            if (station != null) {
                into.add(station);
            } else {
                warnOnce("line:" + file + trimmed, "Ignoring the line \"" + trimmed + "\" in " + file + " (expected Name | http(s)://address or http(s)://address #Name)", null);
            }
        }
    }

    /**
     * "Name | address", "address #Name" (a common way to write station lists: the name as a comment after the
     * address) or a bare address (then the name is the address's host). Null if it is not usable.
     */
    @Nullable
    static RadioStation parseLine(String line, @Nullable Path folderCover) {
        String trimmed = line.strip();
        int bar = trimmed.lastIndexOf('|');
        String name = bar >= 0 ? trimmed.substring(0, bar).strip() : "";
        String url = (bar >= 0 ? trimmed.substring(bar + 1) : trimmed).strip();
        if (bar < 0) {
            // "address #Name": a # after a space (a # right inside an address is part of it)
            java.util.regex.Matcher comment = ADDRESS_COMMENT.matcher(url);
            if (comment.matches()) {
                url = comment.group(1);
                name = comment.group(2).strip();
            }
        }
        if (!Playlists.isWebAddress(url)) return null;
        if (name.isEmpty()) name = hostOf(url);
        if (name.length() > 48) name = name.substring(0, 48);
        Path cover = picture(folder(), name);
        return new RadioStation(name, List.of(url), cover != null ? cover : folderCover);
    }

    private static String hostOf(String url) {
        try {
            String host = new java.net.URI(url).getHost();
            return host != null ? host : url;
        } catch (java.net.URISyntaxException e) {
            return url;
        }
    }

    // <dir>/<name>.png (or .jpg/.jpeg), or null. Names with path characters are never looked up.
    @Nullable
    private static Path picture(Path dir, String name) {
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) return null;
        try {
            for (String ext : PICTURES) {
                Path p = dir.resolve(name + ext);
                if (Files.isRegularFile(p)) return p;
            }
        } catch (java.nio.file.InvalidPathException e) {
            // a station name with characters a file name cannot have (on Windows: : * ? ...): no cover
        }
        return null;
    }

    private static void warnOnce(String key, String message, @Nullable Throwable error) {
        if (!REPORTED.add(key)) return;
        if (error != null) {
            LOGGER.warn(message, error);
        } else {
            LOGGER.warn(message);
        }
    }
}
