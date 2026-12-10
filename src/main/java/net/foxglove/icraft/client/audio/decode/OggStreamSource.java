package net.foxglove.icraft.client.audio.decode;

import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisComment;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * A live Ogg Vorbis stream (internet radio) through stb_vorbis's "pushdata" mode: we hand it the stream page by page
 * as it arrives, it hands back PCM. No length, no seeking.
 * <p>
 * Icecast starts a new Ogg stream (with new headers) at every song change. stb_vorbis cannot follow that, so we read
 * the Ogg pages ourselves and open a fresh decoder when a page says "a new stream begins here".
 * <p>
 * Such stations send no ICY title blocks: the song title is in each new stream's Vorbis comments (ARTIST, TITLE),
 * which we hand to {@code onTitle}.
 */
public final class OggStreamSource extends BlockSource {
    private static final int MAX_PAGE = 27 + 255 + 255 * 255;  // the largest page Ogg allows
    private static final int BUFFER = 1024 * 1024;              // headers (with their code books) fit easily
    private static final int MAX_SEARCH = 256 * 1024;           // bytes searched for the next page before giving up
    private static final int FLAG_FIRST_PAGE = 0x02;            // "beginning of stream"

    private final DataInputStream in;
    private final ByteBuffer data = BufferUtils.createByteBuffer(BUFFER); // pages the decoder has not used yet
    private int filled;
    private final byte[] page = new byte[MAX_PAGE];
    private int pageLength;
    private int pageFlags;

    private long handle; // the stb_vorbis decoder, 0 = none
    private int sampleRate;
    private int channels;
    private short[] pcm = new short[0];
    private final Consumer<String> onTitle; // gets "Artist - Title" (or "") at every new stream; null = not wanted

    /**
     * Takes ownership of {@code in}: it is closed if opening fails, and by {@link #close()}. Each song's title goes to
     * {@code onTitle} (may be null).
     */
    public OggStreamSource(InputStream in, Consumer<String> onTitle) throws IOException {
        this.in = new DataInputStream(in);
        this.onTitle = onTitle;
        try {
            if (!readPage()) throw new IOException("The stream contains no Ogg pages");
            openDecoder();
        } catch (IOException | RuntimeException e) {
            close();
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

    // Reads the next Ogg page into 'page'. Returns false at the end of the stream.
    // A page: "OggS", version, flags, 8 bytes position, 4 bytes stream number, 4 bytes page number, 4 bytes CRC,
    // the number of segments, one length byte per segment, then the segments.
    private boolean readPage() throws IOException {
        try {
            int searched = 0;
            in.readFully(page, 0, 4);
            while (page[0] != 'O' || page[1] != 'g' || page[2] != 'g' || page[3] != 'S') {
                if (++searched > MAX_SEARCH) throw new IOException("Lost the Ogg pages in the stream");
                System.arraycopy(page, 1, page, 0, 3);
                page[3] = (byte) in.readUnsignedByte();
            }
            in.readFully(page, 4, 23);
            pageFlags = page[5] & 0xFF;
            int segments = page[26] & 0xFF;
            in.readFully(page, 27, segments);
            int body = 0;
            for (int i = 0; i < segments; i++) body += page[27 + i] & 0xFF;
            in.readFully(page, 27 + segments, body);
            pageLength = 27 + segments + body;
            if ((pageFlags & FLAG_FIRST_PAGE) != 0 && startsWith(27 + segments, "OpusHead")) {
                throw new IOException("Ogg Opus streams are not supported, only Ogg Vorbis");
            }
            return true;
        } catch (EOFException e) {
            return false;
        }
    }

    private boolean startsWith(int offset, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.US_ASCII);
        if (offset + bytes.length > pageLength) return false;
        for (int i = 0; i < bytes.length; i++) {
            if (page[offset + i] != bytes[i]) return false;
        }
        return true;
    }

    // Appends the page just read to the data waiting for the decoder
    private void appendPage() throws IOException {
        if (filled + pageLength > BUFFER) throw new IOException("The Ogg stream sent more than the decoder can take");
        data.limit(BUFFER).position(filled);
        data.put(page, 0, pageLength);
        filled += pageLength;
    }

    // The decoder used this many bytes from the front: move the rest to the start
    private void consume(int bytes) {
        data.limit(filled).position(bytes);
        data.compact();
        filled -= bytes;
    }

    // The data waiting for the decoder, as stb_vorbis wants it (position 0, limit = the end of the data)
    private ByteBuffer waiting() {
        return data.limit(filled).position(0);
    }

    // Opens a decoder on the page in 'page' (the first page of a stream) and as many further pages as its headers need
    private void openDecoder() throws IOException {
        closeDecoder();
        filled = 0;
        appendPage();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer used = stack.mallocInt(1);
            IntBuffer error = stack.mallocInt(1);
            while (true) {
                handle = STBVorbis.stb_vorbis_open_pushdata(waiting(), used, error, null);
                if (handle != 0L) {
                    consume(used.get(0));
                    break;
                }
                if (error.get(0) != STBVorbis.VORBIS_need_more_data) {
                    throw new IOException("Not an Ogg Vorbis stream (stb_vorbis error " + error.get(0) + ")");
                }
                if (!readPage()) throw new IOException("The stream ended inside its headers");
                appendPage();
            }
            STBVorbisInfo info = STBVorbis.stb_vorbis_get_info(handle, STBVorbisInfo.malloc(stack));
            int rate = info.sample_rate();
            int ch = info.channels();
            if (ch < 1 || ch > 2) throw new IOException("Only mono or stereo streams are supported");
            if (sampleRate == 0) {
                sampleRate = rate;
                channels = ch;
            } else if (rate != sampleRate || ch != channels) {
                throw new FormatChangedException(rate, ch); // the sound engine cannot change the format now
            }
            if (onTitle != null) onTitle.accept(titleOf(STBVorbis.stb_vorbis_get_comment(handle, STBVorbisComment.malloc(stack))));
        }
    }

    // "Artist - Title" from the Vorbis comments (each one "NAME=value", UTF-8), just the one that is there, or ""
    private static String titleOf(STBVorbisComment comments) {
        String artist = "";
        String title = "";
        PointerBuffer list = comments.comment_list_length() > 0 ? comments.comment_list() : null;
        for (int i = 0; list != null && i < comments.comment_list_length(); i++) {
            String comment = MemoryUtil.memUTF8Safe(list.get(i));
            if (comment == null) continue;
            int eq = comment.indexOf('=');
            if (eq < 0) continue;
            String name = comment.substring(0, eq).toUpperCase(Locale.ROOT);
            if (name.equals("ARTIST") && artist.isEmpty()) artist = comment.substring(eq + 1).strip();
            if (name.equals("TITLE") && title.isEmpty()) title = comment.substring(eq + 1).strip();
        }
        if (artist.isEmpty() || title.isEmpty()) return artist + title;
        return artist + " - " + title;
    }

    @Override
    protected boolean fillBlock() throws IOException {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer ch = stack.mallocInt(1);
            PointerBuffer output = stack.mallocPointer(1);
            IntBuffer samples = stack.mallocInt(1);
            while (true) {
                int used = filled == 0 ? 0
                        : STBVorbis.stb_vorbis_decode_frame_pushdata(handle, waiting(), ch, output, samples);
                if (used == 0) { // needs more data
                    if (!readPage()) return false;
                    if ((pageFlags & FLAG_FIRST_PAGE) != 0) {
                        openDecoder(); // the next song: a new stream with new headers
                    } else {
                        appendPage();
                    }
                    continue;
                }
                consume(used);
                int n = samples.get(0);
                if (n == 0) continue; // a header packet, or the decoder found its place again
                toShorts(output.get(0), n);
                setBlock(pcm, n);
                return true;
            }
        }
    }

    // stb_vorbis gives one array of floats per channel; the engine wants interleaved 16-bit samples
    private void toShorts(long channelPointers, int frames) {
        if (pcm.length < frames * channels) pcm = new short[frames * channels];
        PointerBuffer perChannel = MemoryUtil.memPointerBuffer(channelPointers, channels);
        for (int c = 0; c < channels; c++) {
            FloatBuffer samples = MemoryUtil.memFloatBuffer(perChannel.get(c), frames);
            for (int i = 0; i < frames; i++) {
                float v = samples.get(i);
                int s = (int) (v * 32767.0F);
                pcm[i * channels + c] = (short) Math.max(-32768, Math.min(32767, s));
            }
        }
    }

    @Override
    public void seek(long frame) throws IOException {
        throw new IOException("A live stream cannot seek");
    }

    private void closeDecoder() {
        if (handle != 0L) {
            STBVorbis.stb_vorbis_close(handle);
            handle = 0L;
        }
    }

    @Override
    public void close() throws IOException {
        closeDecoder();
        in.close();
    }
}
