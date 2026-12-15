package net.foxglove.icraft.engine.radio;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the stream addresses out of a playlist: a .pls file ({@code File1=http://...}), an .m3u file (one address
 * per line, {@code #} lines are comments) or plain text with one address per line. Used for the station files in
 * {@code ipod/radio/} and for an address that answers with a playlist instead of audio.
 */
public final class Playlists {
    public static final int MAX_URLS = 20;
    private static final Pattern PLS_ENTRY = Pattern.compile("(?i)^file\\d+\\s*=\\s*(.+)$");

    private Playlists() {}

    /**
     * The http and https addresses in this playlist text, in order (at most {@link #MAX_URLS}).
     *
     * @throws RadioException for an HLS playlist ({@code #EXT-X-...}): its audio comes in short pieces, which we do
     *                        not support
     */
    public static List<String> urls(String text) throws RadioException {
        if (text.contains("#EXT-X-")) {
            throw new RadioException(RadioException.Reason.UNSUPPORTED, "HLS playlists are not supported");
        }
        List<String> urls = new ArrayList<>();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            Matcher pls = PLS_ENTRY.matcher(line);
            String candidate = pls.matches() ? pls.group(1).strip() : line;
            if (isWebAddress(candidate) && !urls.contains(candidate)) urls.add(candidate);
            if (urls.size() >= MAX_URLS) break;
        }
        return urls;
    }

    /** True for an http:// or https:// address without spaces (the only kind we connect to). */
    public static boolean isWebAddress(String text) {
        return net.foxglove.icraft.engine.radio.RadioAddress.isValidUrl(text); // the same rule the server checks
    }
}
