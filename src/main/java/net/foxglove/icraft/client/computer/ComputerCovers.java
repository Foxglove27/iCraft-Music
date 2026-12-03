package net.foxglove.icraft.client.computer;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * The cover of what the computer plays (B21), as a picture file that {@code CoverArt} can show. Apps hand over an
 * address: a {@code file://} picture (Firefox, VLC) is used as it is; an {@code http(s)://} one (Spotify) is
 * downloaded once in the background into {@code <game dir>/icraft_music-computer-covers/}, where the last 20 stay.
 */
public final class ComputerCovers {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final int KEEP = 20;

    // address -> picture file; a missing entry = not asked yet, NONE = not there (yet, or it failed)
    private static final Map<String, Path> FOUND = new ConcurrentHashMap<>();
    private static final Path NONE = Path.of("");
    private static final ExecutorService DOWNLOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "iCraft computer covers");
        t.setDaemon(true);
        return t;
    });
    private static volatile HttpClient client;

    private ComputerCovers() {}

    /** The picture for this address, or null while it downloads or if there is none. Cheap: called every frame. */
    @Nullable
    public static Path get(@Nullable String artUrl) {
        if (artUrl == null || artUrl.isEmpty()) return null;
        Path known = FOUND.get(artUrl);
        if (known != null) return known == NONE ? null : known;
        FOUND.put(artUrl, NONE);
        if (artUrl.startsWith("file:")) {
            try {
                Path file = Path.of(URI.create(artUrl));
                if (Files.isRegularFile(file)) FOUND.put(artUrl, file);
                else FOUND.remove(artUrl); // the app may still be writing it: look again next time
            } catch (IllegalArgumentException | java.nio.file.FileSystemNotFoundException e) {
                // a strange address: no cover
            }
        } else if (artUrl.startsWith("http://") || artUrl.startsWith("https://")) {
            DOWNLOADER.execute(() -> download(artUrl));
        }
        return null;
    }

    private static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("icraft_music-computer-covers");
    }

    // background thread
    private static void download(String artUrl) {
        try {
            Path dir = folder();
            Path target = dir.resolve(nameFor(artUrl));
            if (!Files.isRegularFile(target)) {
                Files.createDirectories(dir);
                HttpRequest request = HttpRequest.newBuilder(URI.create(artUrl)).timeout(Duration.ofSeconds(5)).GET().build();
                HttpResponse<InputStream> response = client().send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream in = response.body()) {
                    String type = response.headers().firstValue("Content-Type").orElse("");
                    if (response.statusCode() != 200 || !type.startsWith("image/")) {
                        throw new IOException("HTTP " + response.statusCode() + ", " + type);
                    }
                    Path part = dir.resolve(target.getFileName() + ".part");
                    try (OutputStream out = Files.newOutputStream(part)) {
                        byte[] buffer = new byte[16384];
                        long total = 0;
                        for (int n; (n = in.read(buffer)) > 0; ) {
                            total += n;
                            if (total > MAX_BYTES) throw new IOException("larger than 2 MiB");
                            out.write(buffer, 0, n);
                        }
                    } catch (IOException e) {
                        Files.deleteIfExists(part);
                        throw e;
                    }
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                }
                cleanUp(dir);
            }
            FOUND.put(artUrl, target);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not download the cover {}: {}", artUrl, e.toString()); // once per address (FOUND)
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static HttpClient client() {
        HttpClient c = client;
        if (c == null) {
            c = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            client = c;
        }
        return c;
    }

    // the same address always gets the same file name
    private static String nameFor(String artUrl) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(artUrl.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash) + ".img";
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has SHA-1
        }
    }

    // keeps the newest KEEP pictures
    private static void cleanUp(Path dir) throws IOException {
        List<Path> files;
        try (Stream<Path> list = Files.list(dir)) {
            files = list.filter(p -> p.getFileName().toString().endsWith(".img"))
                    .sorted(Comparator.comparingLong(ComputerCovers::modified).reversed()).toList();
        }
        for (int i = KEEP; i < files.size(); i++) {
            Path old = files.get(i);
            Files.deleteIfExists(old);
            FOUND.values().removeIf(old::equals);
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
