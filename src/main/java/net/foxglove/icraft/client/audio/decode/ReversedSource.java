package net.foxglove.icraft.client.audio.decode;

import java.io.IOException;

/**
 * Plays another source backwards (B38, the rainbow speaker): frame {@code f} of this source is frame
 * {@code length - 1 - f} of the inner one. It decodes the second just before the current point, turns it around and
 * hands it out, then the second before that, and so on. So the inner source must know its length and seek exactly
 * (a disc's Ogg file in memory does both). No Minecraft imports, so it can be tested on its own.
 */
public final class ReversedSource implements PcmSource {
    private static final int BLOCK_SECONDS = 1;

    private final PcmSource inner;
    private final int channels;
    private final long length;
    private final int blockCapacity;   // frames per block
    private final short[] raw;         // one block as the inner source gives it
    private final short[] block;       // the same block back to front
    private long blockStart;           // the frame of this source that block[0] is
    private int blockFrames;           // frames in block
    private int blockPos;              // the next frame of block that read hands out

    public ReversedSource(PcmSource inner) throws IOException {
        long len = inner.lengthFrames();
        if (inner.isLive() || len <= 0) throw new IOException("Cannot play this backwards: its length is unknown");
        this.inner = inner;
        this.channels = inner.channels();
        this.length = len;
        this.blockCapacity = Math.max(1, inner.sampleRate() * BLOCK_SECONDS);
        this.raw = new short[blockCapacity * channels];
        this.block = new short[blockCapacity * channels];
    }

    @Override
    public int sampleRate() {
        return inner.sampleRate();
    }

    @Override
    public int channels() {
        return channels;
    }

    @Override
    public long lengthFrames() {
        return length;
    }

    @Override
    public synchronized int read(short[] out, int maxFrames) throws IOException {
        int total = 0;
        while (total < maxFrames) {
            if (blockPos >= blockFrames && !loadBlock()) break; // the start of the inner file = our end
            int n = Math.min(maxFrames - total, blockFrames - blockPos);
            System.arraycopy(block, blockPos * channels, out, total * channels, n * channels);
            blockPos += n;
            total += n;
        }
        return total;
    }

    // Decodes the block that follows the current one in our order (= the second before it in the inner file)
    private boolean loadBlock() throws IOException {
        long next = blockStart + blockFrames;
        if (next >= length) return false;
        long innerEnd = length - next; // exclusive
        int n = (int) Math.min(blockCapacity, innerEnd);
        inner.seek(innerEnd - n);
        int got = inner.read(raw, n);
        // a file shorter than its stated length: the missing frames stay silent, so the positions still add up
        if (got < n) java.util.Arrays.fill(raw, Math.max(0, got) * channels, n * channels, (short) 0);
        for (int i = 0; i < n; i++) {
            System.arraycopy(raw, (n - 1 - i) * channels, block, i * channels, channels);
        }
        blockStart = next;
        blockFrames = n;
        blockPos = 0;
        return true;
    }

    @Override
    public synchronized void seek(long frame) throws IOException {
        blockStart = Math.min(Math.max(0, frame), length);
        blockFrames = 0;
        blockPos = 0;
    }

    @Override
    public void close() throws IOException {
        inner.close();
    }
}
