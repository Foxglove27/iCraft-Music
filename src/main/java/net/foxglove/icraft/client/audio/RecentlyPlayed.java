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
 * The albums, books and shows the player listened to last, newest first (B28). Saved on the client in
 * <code>icraft_music-recent.json</code> in the game folder:
 * <pre>[ { "folder": "/home/me/.minecraft/ipod/music/Album", "file": ".../Album/03 Song.mp3", "key": "music/Album/03 Song.mp3" } ]</pre>
 * One entry per album folder: playing another track of the same album moves it to the top and remembers that track.
 * Every problem with the file is logged and ignored: losing the list must never break playback.
 */
public final class RecentlyPlayed {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final int MAX = 20;

    /** One album, book or show: its folder, and the file and key of the item that was played last in it. */
    public record Entry(String folder, String file, String key) {}

    private static List<Entry> entries;
    private static int generation; // grows with every change, so an open iPod screen sees that the list is new

    private RecentlyPlayed() {}

    // Kept in the game folder, never in the library (which may be a read-only network share)
    private static Path file() {
        return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("icraft_music-recent.json");
    }

    private static List<Entry> load() {
        if (entries != null) return entries;
        entries =new ArrayList<>();
        Path file = file();
        if (Files.isRegularFile(file)) {
            try (Reader in =Files.newBufferedReader(file,StandardCharsets.UTF_8)) {
                Entry[] read = GSON.fromJson(in, Entry[].class);
                if (read != null) {
                    for (Entry e :  read) {
                        //a hand-edited file may miss a field: such an entry is left out
                        if (e != null && e.folder() != null && e.file() != null && e.key() != null) entries.add(e);
                    }
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not read the recently played file {}; starting without it", file, e);
                entries = new ArrayList<>();
            }
        }
        return entries;
    }
    private static void write() {
        Path file = file();
        Path tmp =file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (Writer out =Files.newBufferedWriter(tmp,StandardCharsets.UTF_8)) {
                GSON.toJson(entries, out);
            }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not save the recently played list to {}", file, e);
        }
    }

    /**
     * Remembers that this item (a song, chapter or episode; {@code key} is its progress key) was started: its album
     * moves to the top with this item as the one to continue from. Nothing happens if it is already the top entry
     * (a restart at another second, a revive), so the file is not written again for those.
     */
    public static void record(Path played, String key) {
        Path abs = played.toAbsolutePath();
        Path parent = abs.getParent();
        if (parent == null) return;
        Entry entry = new Entry(parent.toString(), abs.toString(), key);
        List<Entry> list = load();
        if (!list.isEmpty() && list.getFirst().equals(entry)) return;
        list.removeIf(e -> e.folder().equals(entry.folder()));
        list.addFirst(entry);
        while (list.size() > MAX) list.removeLast();
        generation++;
        write();
    }

    /** The list newest first (a copy). */
    public static List<Entry> entries() {
        return List.copyOf(load());
    }

    /** A number that changes whenever the list changes. */
    public static int generation() {
        return generation;
    }
}