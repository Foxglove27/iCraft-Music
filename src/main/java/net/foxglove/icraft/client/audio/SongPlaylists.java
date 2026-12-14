package net.foxglove.icraft.client.audio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * The player's own playlists of songs (B31). Saved on the client in <code>icraft_music-playlists.json</code> in the
 * game folder:
 * <pre>[ { "name": "Road trip", "songs": [ "ipod/music/Album/01 Song.mp3", "/mnt/nas/Music/Other/02 Song.flac" ] } ]</pre>
 * A song is stored by {@link #idOf(Path)}: relative to the game folder when it is inside it, else absolute (a NAS
 * folder). A song whose file is missing stays in the list (the NAS may only be offline); the iPod just does not show it.
 * Every problem with the file is logged and ignored: losing the playlists must never break playback.
 * Named SongPlaylists because radio/Playlists (.m3u/.pls) and the computer's MPRIS playlists already exist.
 */
public final class SongPlaylists {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int MAX_PLAYLISTS = 100;
    public static final int MAX_SONGS = 1000;
    public static final int MAX_NAME_LENGTH = 32;

    /** One playlist as it is saved: its name and its songs in order. */
    public record Playlist(String name, List<String> songs) {}

    /** What {@link #add} did. */
    public enum AddResult { ADDED, ALREADY_IN, FULL, NOT_FOUND }

    private static List<Playlist> playlists;
    private static int generation; // grows with every change, so an open iPod screen sees that the lists are new

    private SongPlaylists() {}

    // Kept in the game folder, never in the library (which may be a read-only network share)
    private static Path gameDir() {
        return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize();
    }

    private static Path file() {
        return gameDir().resolve("icraft_music-playlists.json");
    }

    /**
     * How a song is written into the file: relative to the game folder with '/' when it is inside it (so the list
     * survives moving the whole game folder), else the absolute path. Not LocalMusic.key(): a song in a NAS folder can
     * have the same key as a local one.
     */
    public static String idOf(Path song) {
        Path abs = song.toAbsolutePath().normalize();
        Path game = gameDir();
        if (abs.startsWith(game)) return game.relativize(abs).toString().replace('\\', '/');
        return abs.toString();
    }

    private static List<Playlist> load() {
        if (playlists != null) return playlists;
        playlists = new ArrayList<>();
        Path file = file();
        if (Files.isRegularFile(file)) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                Playlist[] read = GSON.fromJson(in, Playlist[].class);
                if (read != null) {
                    for (Playlist p : read) {
                        // a hand-edited file may miss a field or repeat a name: such an entry is left out
                        if (p == null || p.name() == null || p.name().isBlank() || find(p.name()) >= 0) continue;
                        List<String> songs = new ArrayList<>();
                        if (p.songs() != null) {
                            for (String s : p.songs()) {
                                if (s != null && !s.isBlank() && !songs.contains(s)) songs.add(s);
                            }
                        }
                        playlists.add(new Playlist(p.name(), songs));
                    }
                }
            } catch (IOException | RuntimeException e) {
                // the next change would write over the file: keep a copy first, so playlists lost to a typo in a
                // hand edit can be brought back
                Path copy = file.resolveSibling(file.getFileName() + ".broken");
                LOGGER.warn("Could not read the playlists file {}; starting without it (a copy is kept as {})", file, copy, e);
                try {
                    Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException | RuntimeException copyFailed) {
                    LOGGER.warn("Could not keep a copy of the playlists file as {}", copy, copyFailed);
                }
                playlists = new ArrayList<>();
            }
        }
        return playlists;
    }

    private static void changed() {
        generation++;
        Path file = file();
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (Writer out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(playlists, out);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not save the playlists to {}", file, e);
        }
    }

    // index of the playlist with this name in the loaded list, or -1 (names are compared without case)
    private static int find(String name) {
        for (int i = 0; i < playlists.size(); i++) {
            if (playlists.get(i).name().equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    /** The name with spaces at both ends removed, or null if it is empty or too long. */
    public static String cleanName(String name) {
        String n = name == null ? "" : name.strip();
        return n.isEmpty() || n.length() > MAX_NAME_LENGTH ? null : n;
    }

    /** Whether a playlist with this name exists (without case). */
    public static boolean exists(String name) {
        load();
        return find(name.strip()) >= 0;
    }

    /** All playlists in order (copies). */
    public static List<Playlist> all() {
        List<Playlist> copy = new ArrayList<>();
        for (Playlist p : load()) copy.add(new Playlist(p.name(), List.copyOf(p.songs())));
        return copy;
    }

    /** Makes a new, empty playlist at the end. False if the name is empty, too long or taken, or there are too many. */
    public static boolean create(String name) {
        String n = cleanName(name);
        List<Playlist> list = load();
        if (n == null || find(n) >= 0 || list.size() >= MAX_PLAYLISTS) return false;
        list.add(new Playlist(n, new ArrayList<>()));
        changed();
        return true;
    }

    /** Gives a playlist a new name. False if it is not there or the new name is empty, too long or another's. */
    public static boolean rename(String oldName, String newName) {
        String n = cleanName(newName);
        List<Playlist> list = load();
        int i = find(oldName);
        if (n == null || i < 0) return false;
        int other = find(n);
        if (other >= 0 && other != i) return false; // the same one may change only the case of its letters
        list.set(i, new Playlist(n, list.get(i).songs()));
        changed();
        return true;
    }

    /** Removes a playlist (not its songs: they are only references to the player's files). */
    public static void delete(String name) {
        load();
        int i = find(name);
        if (i < 0) return;
        playlists.remove(i);
        changed();
    }

    /** Adds a song at the end of a playlist. */
    public static AddResult add(String name, Path song) {
        load();
        int i = find(name);
        if (i < 0) return AddResult.NOT_FOUND;
        List<String> songs = playlists.get(i).songs();
        String id = idOf(song);
        if (songs.contains(id)) return AddResult.ALREADY_IN;
        if (songs.size() >= MAX_SONGS) return AddResult.FULL;
        songs.add(id);
        changed();
        return AddResult.ADDED;
    }

    /** Removes the song at this index of the saved list (the index in {@link Playlist#songs()}, not a shown row). */
    public static void remove(String name, int songIndex) {
        load();
        int i = find(name);
        if (i < 0) return;
        List<String> songs = playlists.get(i).songs();
        if (songIndex < 0 || songIndex >= songs.size()) return;
        songs.remove(songIndex);
        changed();
    }

    /**
     * Swaps the song at {@code songIndex} with the one at {@code otherIndex} (both indices of the saved list). The
     * iPod passes the neighbour that is shown, so a hidden missing song in between does not make a move look like
     * nothing happened.
     */
    public static void swap(String name, int songIndex, int otherIndex) {
        load();
        int i = find(name);
        if (i < 0) return;
        List<String> songs = playlists.get(i).songs();
        if (songIndex < 0 || otherIndex < 0 || songIndex >= songs.size() || otherIndex >= songs.size()
                || songIndex == otherIndex) return;
        String a = songs.get(songIndex);
        songs.set(songIndex, songs.get(otherIndex));
        songs.set(otherIndex, a);
        changed();
    }

    /** A number that changes whenever a playlist changes. */
    public static int generation() {
        return generation;
    }
}
