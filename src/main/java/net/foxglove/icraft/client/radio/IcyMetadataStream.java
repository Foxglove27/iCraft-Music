package net.foxglove.icraft.client.radio;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Takes the song titles out of a SHOUTcast/Icecast stream. When we ask for them ({@code Icy-MetaData: 1}), the
 * station puts a small text block after every {@code metaInt} bytes of audio: one length byte (times 16), then text
 * like {@code StreamTitle='Artist - Song';}. The decoder must never see these blocks, so this stream removes them
 * and hands the title to {@code onTitle}.
 */
final class IcyMetadataStream extends FilterInputStream {
    private static final int MAX_TITLE = 120;

    private final int metaInt;
    private final Consumer<String> onTitle;
    private int untilMeta; // audio bytes left before the next text block

    IcyMetadataStream(InputStream in, int metaInt, Consumer<String> onTitle) {
        super(in);
        this.metaInt = metaInt;
        this.onTitle = onTitle;
        this.untilMeta = metaInt;
    }

    @Override
    public int read() throws IOException {
        if (untilMeta == 0 && !readMetadata()) return -1;
        int b = in.read();
        if (b >= 0) untilMeta--;
        return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (untilMeta == 0 && !readMetadata()) return -1;
        int n = in.read(b, off, Math.min(len, untilMeta)); // never read past the next text block
        if (n > 0) untilMeta -= n;
        return n;
    }

    @Override
    public long skip(long n) throws IOException {
        long skipped = 0;
        while (skipped < n && read() >= 0) skipped++;
        return skipped;
    }

    @Override
    public int available() throws IOException {
        return Math.min(in.available(), untilMeta);
    }

    @Override
    public boolean markSupported() {
        return false;
    }

    // Reads one text block (usually empty: a single 0 byte). Returns false at the end of the stream.
    private boolean readMetadata() throws IOException {
        int lengthByte = in.read();
        if (lengthByte < 0) return false;
        int length = lengthByte * 16; // at most 4080 bytes
        byte[] text = in.readNBytes(length);
        if (text.length < length) return false;
        untilMeta = metaInt;
        if (length > 0) {
            String title = titleOf(decode(text));
            if (title != null) onTitle.accept(title);
        }
        return true;
    }

    // Stations send UTF-8 or Latin-1 without saying which: UTF-8 if the bytes are valid UTF-8, else Latin-1
    private static String decode(byte[] bytes) {
        int end = bytes.length;
        while (end > 0 && bytes[end - 1] == 0) end--; // the block is padded with zeros
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, 0, end)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, 0, end, StandardCharsets.ISO_8859_1);
        }
    }

    /** The song title in a text block, cleaned up (no control characters, at most 120 characters), or null. */
    static String titleOf(String metadata) {
        int start = metadata.indexOf("StreamTitle='");
        if (start < 0) return null;
        start += "StreamTitle='".length();
        int end = metadata.indexOf("';", start);
        if (end < 0) end = metadata.lastIndexOf('\'');
        if (end < start) end = metadata.length();
        return cleanTitle(metadata.substring(start, end));
    }

    /** A title as the station sent it, cleaned up: no control characters, at most 120 characters. */
    static String cleanTitle(String raw) {
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < raw.length() && clean.length() < MAX_TITLE; i++) {
            char c = raw.charAt(i);
            clean.append(Character.isISOControl(c) ? ' ' : c);
        }
        return clean.toString().strip();
    }
}
