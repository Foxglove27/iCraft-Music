package net.foxglove.icraft.engine.decode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A WAV file whose samples count up (0, 1, 2, ...) makes every position checkable: frame n holds the value n on the
 * left channel and -n on the right.
 */
class WavAndReversedTest {
    private static final int RATE = 8000;
    private static final int FRAMES = 20000; // 2.5 seconds, so ReversedSource needs three blocks

    @TempDir
    Path dir;

    @Test
    void wavReadsEveryFrame() throws IOException {
        try (WavSource wav = new WavSource(ramp())) {
            assertEquals(RATE, wav.sampleRate());
            assertEquals(2, wav.channels());
            assertEquals(FRAMES, wav.lengthFrames());
            short[] out = new short[FRAMES * 2];
            int got = readAll(wav, out);
            assertEquals(FRAMES, got);
            for (int i = 0; i < FRAMES; i++) {
                assertEquals((short) i, out[2 * i], "left " + i);
                assertEquals((short) -i, out[2 * i + 1], "right " + i);
            }
        }
    }

    @Test
    void wavSeeks() throws IOException {
        try (WavSource wav = new WavSource(ramp())) {
            wav.seek(12345);
            short[] out = new short[2];
            assertEquals(1, wav.read(out, 1));
            assertEquals((short) 12345, out[0]);
        }
    }

    @Test
    void reversedPlaysFromTheEnd() throws IOException {
        try (ReversedSource rev = new ReversedSource(new WavSource(ramp()))) {
            assertEquals(FRAMES, rev.lengthFrames());
            short[] out = new short[FRAMES * 2];
            assertEquals(FRAMES, readAll(rev, out));
            for (int i = 0; i < FRAMES; i++) {
                assertEquals((short) (FRAMES - 1 - i), out[2 * i], "frame " + i);
            }
        }
    }

    @Test
    void reversedSeeks() throws IOException {
        try (ReversedSource rev = new ReversedSource(new WavSource(ramp()))) {
            rev.seek(100); // 100 frames into the reversed song = frame FRAMES-101 of the file
            short[] out = new short[2];
            assertEquals(1, rev.read(out, 1));
            assertEquals((short) (FRAMES - 101), out[0]);
        }
    }

    // Reads until the source says it is at the end (0 frames)
    private static int readAll(PcmSource source, short[] out) throws IOException {
        int total = 0;
        short[] buf = new short[1000 * source.channels()];
        int n;
        while ((n = source.read(buf, 1000)) > 0) {
            System.arraycopy(buf, 0, out, total * source.channels(), n * source.channels());
            total += n;
        }
        return total;
    }

    private Path ramp() throws IOException {
        byte[] bytes = new byte[FRAMES * 4];
        for (int i = 0; i < FRAMES; i++) {
            short left = (short) i, right = (short) -i;
            bytes[4 * i] = (byte) left;
            bytes[4 * i + 1] = (byte) (left >> 8);
            bytes[4 * i + 2] = (byte) right;
            bytes[4 * i + 3] = (byte) (right >> 8);
        }
        AudioFormat format = new AudioFormat(RATE, 16, 2, true, false);
        Path file = dir.resolve("ramp.wav");
        try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(bytes), format, FRAMES)) {
            AudioSystem.write(in, AudioFileFormat.Type.WAVE, file.toFile());
        }
        return file;
    }
}
