package net.foxglove.icraft.engine.decode;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * With file sharing on, listeners decode files that other players sent, so a broken or hostile file must fail with an
 * IOException (the player gets "could not play"), quickly, and never with a crash or a hang. These files only have the
 * right first bytes followed by noise. Each seed is a different noise.
 */
class BrokenFilesTest {
    private static final Duration LIMIT = Duration.ofSeconds(5);

    @TempDir
    Path dir;

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void flac(int seed) throws IOException {
        Path file = withHeader("fLaC", seed);
        assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> new FlacSource(file).close()));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void wav(int seed) throws IOException {
        Path file = withHeader("RIFF\u0000\u0010\u0000\u0000WAVE", seed);
        assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> new WavSource(file).close()));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void mp4(int seed) throws IOException {
        Path file = withHeader("\u0000\u0000\u0000\u0018ftypM4A ", seed);
        assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> Mp4File.open(file)));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5})
    void ogg(int seed) throws IOException {
        Path file = withHeader("OggS", seed);
        assertTimeoutPreemptively(LIMIT, () -> assertThrows(IOException.class, () -> new OggSource(file).close()));
    }

    private Path withHeader(String header, int seed) throws IOException {
        byte[] start = header.getBytes(StandardCharsets.ISO_8859_1);
        byte[] bytes = new byte[64 * 1024];
        new Random(seed).nextBytes(bytes);
        System.arraycopy(start, 0, bytes, 0, start.length);
        Path file = dir.resolve("broken-" + seed);
        Files.write(file, bytes);
        return file;
    }
}
