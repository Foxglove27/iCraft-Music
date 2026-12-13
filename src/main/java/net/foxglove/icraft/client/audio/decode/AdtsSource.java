package net.foxglove.icraft.client.audio.decode;

import net.foxglove.icraft.client.audio.decode.jaad.AACException;
import net.foxglove.icraft.client.audio.decode.jaad.Decoder;
import net.foxglove.icraft.client.audio.decode.jaad.SampleBuffer;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * AAC in ADTS frames, the way internet radio sends it ({@code audio/aac}, {@code audio/aacp}). A live stream: no
 * length, no seeking. We find the frames ourselves (a 7-byte header in front of each); JAAD (see THIRD_PARTY.md)
 * only decodes them. JAAD has an ADTS reader of its own, but it does not notice when it loses the frames.
 */
public final class AdtsSource extends BlockSource {
    private static final int MAX_BAD_FRAMES = 50;
    private static final int MAX_SEARCH = 64 * 1024; // bytes searched for the next frame before giving up
    private static final int[] RATES = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};

    private final InputStream in;
    private Decoder decoder;
    private final SampleBuffer buffer = new SampleBuffer();
    private short[] pcm = new short[0];
    private final byte[] header = new byte[7];
    private byte[] frame = new byte[0];

    private int sampleRate;
    private int channels;
    private int badInARow;
    private int lastFrameLength = 1024;
    private boolean firstPending; // the first block is decoded in the constructor to learn the real format

    /** Takes ownership of {@code in}: it is closed if opening fails, and by {@link #close()}. */
    public AdtsSource(InputStream in) throws IOException {
        this.in = in;
        try {
            if (!decodeNext()) throw new IOException("The stream contains no AAC frames");
            firstPending = true;
            if (channels < 1 || channels > 2) throw new IOException("Only mono or stereo streams are supported");
        } catch (IOException | RuntimeException e) {
            in.close();
            throw e;
        }
    }

    @Override
    public boolean isLive() {
        return true;
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    @Override
    public int channels() {
        return channels;
    }

    @Override
    public long lengthFrames() {
        return -1;
    }

    @Override
    protected boolean fillBlock() throws IOException {
        if (firstPending) {
            firstPending = false;
            return true; // already decoded by the constructor
        }
        return decodeNext();
    }

    // Reads the next ADTS frame: its payload into 'frame', returning its length, or -1 at the end of the stream.
    // The header is: 12 bits sync (all 1), 1 bit MPEG version, 2 bits layer (0), 1 bit "no CRC", 2 bits profile,
    // 4 bits sample rate index, 1 bit private, 3 bits channels, 4 bits flags, 13 bits frame length (with the header).
    private int readFrame() throws IOException {
        int searched = 0;
        int previous = -1;
        while (true) {
            int b1 = in.read();
            if (b1 < 0) return -1;
            if (previous != 0xFF || (b1 & 0xF6) != 0xF0) { // not a sync word (or layer is not 0): keep looking
                previous = b1;
                if (++searched > MAX_SEARCH) throw new IOException("Lost the AAC frames in the stream");
                continue;
            }
            previous = -1;
            header[0] = (byte) 0xFF;
            header[1] = (byte) b1;
            if (!readFully(header, 2, 5)) return -1;
            boolean crc = (b1 & 0x01) == 0;
            int length = ((header[3] & 0x03) << 11) | ((header[4] & 0xFF) << 3) | ((header[5] & 0xE0) >> 5);
            int headerLength = crc ? 9 : 7;
            int rateIndex = (header[2] >> 2) & 0x0F;
            if (length <= headerLength || rateIndex >= RATES.length) { // a false sync inside the audio data
                searched += 7;
                continue;
            }
            if (crc && !skip(2)) return -1;
            int payload = length - headerLength;
            if (frame.length < payload) frame = new byte[payload];
            if (!readFully(frame, 0, payload)) return -1;
            if (decoder == null) decoder = newDecoder();
            return payload;
        }
    }

    // The two bytes of "AudioSpecificConfig" JAAD needs, built from the first frame's header:
    // 5 bits object type (the ADTS profile + 1), 4 bits sample rate index, 4 bits channel configuration
    private Decoder newDecoder() throws IOException {
        int objectType = ((header[2] >> 6) & 0x03) + 1;
        int rateIndex = (header[2] >> 2) & 0x0F;
        int channelConfig = ((header[2] & 0x01) << 2) | ((header[3] >> 6) & 0x03);
        byte[] config = {(byte) ((objectType << 3) | (rateIndex >> 1)), (byte) (((rateIndex & 1) << 7) | (channelConfig << 3))};
        try {
            return new Decoder(config);
        } catch (AACException e) {
            throw new IOException("Unsupported AAC stream: " + e.getMessage(), e);
        }
    }

    private boolean readFully(byte[] into, int offset, int length) throws IOException {
        while (length > 0) {
            int n = in.read(into, offset, length);
            if (n < 0) return false;
            offset += n;
            length -= n;
        }
        return true;
    }

    private boolean skip(int bytes) throws IOException {
        for (int i = 0; i < bytes; i++) {
            if (in.read() < 0) return false;
        }
        return true;
    }

    /** Decodes the next AAC frame into the block. Returns false at the end of the stream. */
    private boolean decodeNext() throws IOException {
        while (true) {
            int length = readFrame();
            if (length < 0) return false;
            byte[] data = length == frame.length ? frame : Arrays.copyOf(frame, length);
            try {
                buffer.setBigEndian(false);
                decoder.decodeFrame(data, buffer);
            } catch (AACException | RuntimeException e) {
                // a damaged frame becomes silence of the same length
                if (++badInARow > MAX_BAD_FRAMES) throw new IOException("Too many damaged AAC frames", e);
                if (channels > 0) {
                    if (pcm.length < lastFrameLength * channels) pcm = new short[lastFrameLength * channels];
                    Arrays.fill(pcm, 0, lastFrameLength * channels, (short) 0);
                    setBlock(pcm, lastFrameLength);
                    return true;
                }
                continue; // damaged before the format is known
            }
            badInARow = 0;

            int rate = buffer.getSampleRate();
            int ch = buffer.getChannels();
            if (sampleRate == 0) {
                sampleRate = rate;
                channels = ch;
            } else if (rate != sampleRate || ch != channels) {
                throw new FormatChangedException(rate, ch); // the sound engine cannot change the format now
            }
            byte[] bytes = buffer.getData();
            int samples = bytes.length / 2;
            int frames = channels > 0 ? samples / channels : 0;
            if (frames == 0) continue;
            lastFrameLength = frames;
            if (pcm.length < samples) pcm = new short[samples];
            for (int i = 0; i < samples; i++) {
                pcm[i] = (short) ((bytes[2 * i] & 0xFF) | (bytes[2 * i + 1] << 8));
            }
            setBlock(pcm, frames);
            return true;
        }
    }

    @Override
    public void seek(long frame) throws IOException {
        throw new IOException("A live stream cannot seek");
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
