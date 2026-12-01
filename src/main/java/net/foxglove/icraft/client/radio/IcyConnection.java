package net.foxglove.icraft.client.radio;

import net.foxglove.icraft.net.share.PrivateAddress;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One connection to a radio station: a small HTTP client of our own. Java's own HTTP client refuses old SHOUTcast
 * servers, which answer {@code ICY 200 OK} instead of {@code HTTP/1.1 200 OK}. It follows redirects, opens a
 * playlist that the address points to, and asks for the song titles ({@code Icy-MetaData: 1}).
 * <p>
 * Safety: only http and https, time limits for connecting and reading, a size limit for the headers. With
 * {@code publicOnly} (a dock's radio, an address another player chose) it refuses addresses in the local network
 * at every step, so nobody can make other players' games call devices in their home network.
 */
public final class IcyConnection implements Closeable {
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final int MAX_HEADER_BYTES = 16 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private static final int MAX_PLAYLIST_BYTES = 64 * 1024;
    private static final int MAX_PLAYLIST_DEPTH = 2; // a playlist that points to a playlist, but no further
    private static final String USER_AGENT = "iCraft-Radio/1.0";
    private static final Set<String> PLAYLIST_TYPES = Set.of("audio/x-scpls", "audio/scpls", "application/pls+xml",
            "audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl");

    private final Socket socket;
    private final InputStream body;
    private final String contentType;
    private final int metaInt;
    private final String stationName;

    private IcyConnection(Socket socket, InputStream body, String contentType, int metaInt, String stationName) {
        this.socket = socket;
        this.body = body;
        this.contentType = contentType;
        this.metaInt = metaInt;
        this.stationName = stationName;
    }

    /** The audio data (with the title blocks still in it if {@link #metaInt()} is above 0). */
    public InputStream body() {
        return body;
    }

    /** The type the station says it sends, lower case without parameters ({@code audio/mpeg}), or "" if none. */
    public String contentType() {
        return contentType;
    }

    /** Bytes of audio between two title blocks, 0 = the station sends no titles. */
    public int metaInt() {
        return metaInt;
    }

    /** The station's own name ({@code icy-name}), or "". */
    public String stationName() {
        return stationName;
    }

    /** Closes the connection; a read that is waiting for data ends with an exception at once. */
    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // already closed
        }
    }

    /**
     * Connects to a station's address and returns the audio stream.
     *
     * @param publicOnly refuse addresses in a local network (for a dock's radio)
     */
    public static IcyConnection open(String url, boolean publicOnly) throws RadioException {
        return open(url, publicOnly, 0);
    }

    private static IcyConnection open(String url, boolean publicOnly, int depth) throws RadioException {
        String current = url;
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            URI uri = parse(current);
            Socket socket = connect(uri, publicOnly);
            try {
                InputStream in = new BufferedInputStream(socket.getInputStream(), 64 * 1024);
                sendRequest(socket.getOutputStream(), uri);
                int status = readStatus(in);
                Map<String, String> headers = readHeaders(in);

                if (status >= 300 && status < 400) { // moved: follow it
                    String location = headers.get("location");
                    if (location == null) throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Redirect without a location");
                    current = uri.resolve(location.strip()).toString();
                    socket.close();
                    continue;
                }
                if (status != 200) {
                    throw new RadioException(RadioException.Reason.NOT_A_STREAM, "The station answered HTTP " + status);
                }

                InputStream body = "chunked".equalsIgnoreCase(headers.getOrDefault("transfer-encoding", "").strip())
                        ? new ChunkedStream(in) : in;
                String type = headers.getOrDefault("content-type", "");
                int semicolon = type.indexOf(';');
                type = (semicolon >= 0 ? type.substring(0, semicolon) : type).strip().toLowerCase(Locale.ROOT);

                if (isPlaylist(type, uri)) {
                    String text = readText(body);
                    socket.close();
                    return openPlaylist(text, publicOnly, depth);
                }
                if (type.startsWith("text/html")) {
                    throw new RadioException(RadioException.Reason.NOT_A_STREAM, "The address is a web page, not a stream");
                }

                int metaInt = 0;
                String meta = headers.get("icy-metaint");
                if (meta != null) {
                    try {
                        metaInt = Integer.parseInt(meta.strip());
                    } catch (NumberFormatException e) {
                        metaInt = -1;
                    }
                    if (metaInt <= 0 || metaInt > 1 << 20) {
                        throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Unusable icy-metaint " + meta);
                    }
                }
                return new IcyConnection(socket, body, type, metaInt, headers.getOrDefault("icy-name", "").strip());
            } catch (RadioException e) {
                closeQuietly(socket);
                throw e;
            } catch (IOException | RuntimeException e) {
                closeQuietly(socket);
                throw new RadioException(RadioException.Reason.UNREACHABLE, "Connection to " + uri.getHost() + " failed: " + e.getMessage(), e);
            }
        }
        throw new RadioException(RadioException.Reason.UNREACHABLE, "Too many redirects");
    }

    // The address answered with a playlist: the first address in it that works
    private static IcyConnection openPlaylist(String text, boolean publicOnly, int depth) throws RadioException {
        if (depth >= MAX_PLAYLIST_DEPTH) throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Playlists nested too deep");
        List<String> urls = Playlists.urls(text);
        if (urls.isEmpty()) throw new RadioException(RadioException.Reason.NOT_A_STREAM, "The playlist holds no stream addresses");
        RadioException first = null;
        for (String url : urls) {
            try {
                return open(url, publicOnly, depth + 1);
            } catch (RadioException e) {
                if (first == null) first = e;
            }
        }
        throw first;
    }

    private static boolean isPlaylist(String type, URI uri) {
        if (PLAYLIST_TYPES.contains(type)) return true;
        String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
        boolean playlistName = path.endsWith(".pls") || path.endsWith(".m3u") || path.endsWith(".m3u8");
        return playlistName && !type.startsWith("audio/mpeg") && !type.startsWith("audio/aac") && !type.contains("ogg");
    }

    private static URI parse(String url) throws RadioException {
        if (!Playlists.isWebAddress(url)) {
            throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Not an http or https address: " + url);
        }
        try {
            URI uri = new URI(url);
            if (uri.getHost() == null) throw new RadioException(RadioException.Reason.NOT_A_STREAM, "No host in " + url);
            return uri;
        } catch (URISyntaxException e) {
            throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Not a valid address: " + url, e);
        }
    }

    // Looks up the host, checks the address (publicOnly) and connects to it; https gets its encryption layer.
    // We connect to exactly the address we checked, so a second lookup cannot sneak in another one.
    private static Socket connect(URI uri, boolean publicOnly) throws RadioException {
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() > 0 ? uri.getPort() : https ? 443 : 80;
        String host = uri.getHost();
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new RadioException(RadioException.Reason.UNREACHABLE, "Unknown host " + host, e);
        }
        RadioException last = null;
        for (InetAddress address : addresses) {
            if (publicOnly && !isPublic(address)) {
                last = new RadioException(RadioException.Reason.NOT_ALLOWED, host + " is in a local network");
                continue;
            }
            Socket plain = new Socket();
            try {
                plain.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MS);
                plain.setSoTimeout(READ_TIMEOUT_MS);
                if (!https) return plain;
                String name = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, name, port, true);
                SSLParameters params = ssl.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS"); // check that the certificate belongs to this host
                ssl.setSSLParameters(params);
                ssl.startHandshake();
                return ssl;
            } catch (IOException e) {
                closeQuietly(plain);
                last = new RadioException(RadioException.Reason.UNREACHABLE, "Could not connect to " + host + ": " + e.getMessage(), e);
            }
        }
        throw last != null ? last : new RadioException(RadioException.Reason.UNREACHABLE, "No address for " + host);
    }

    private static boolean isPublic(InetAddress address) {
        return !PrivateAddress.isPrivate(address) && !address.isAnyLocalAddress() && !address.isMulticastAddress();
    }

    private static void sendRequest(OutputStream out, URI uri) throws IOException {
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
        String host = uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "");
        String request = "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + host + "\r\n"
                + "User-Agent: " + USER_AGENT + "\r\n"
                + "Accept: */*\r\n"
                + "Icy-MetaData: 1\r\n"
                + "Connection: close\r\n"
                + "\r\n";
        out.write(request.getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
    }

    // "HTTP/1.1 200 OK", "HTTP/1.0 302 Found" or the SHOUTcast way, "ICY 200 OK": the number
    private static int readStatus(InputStream in) throws IOException {
        String line = readLine(in, new int[]{MAX_HEADER_BYTES});
        if (line == null) throw new IOException("The station closed the connection without answering");
        String[] parts = line.strip().split("\\s+");
        if (parts.length < 2 || !(parts[0].startsWith("HTTP/") || parts[0].equals("ICY"))) {
            throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Not an HTTP answer");
        }
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new RadioException(RadioException.Reason.NOT_A_STREAM, "Not an HTTP answer");
        }
    }

    // The header lines up to the empty line, names in lower case (the first one wins if a name repeats)
    private static Map<String, String> readHeaders(InputStream in) throws IOException {
        Map<String, String> headers = new HashMap<>();
        int[] budget = {MAX_HEADER_BYTES};
        while (true) {
            String line = readLine(in, budget);
            if (line == null) throw new IOException("The answer ended inside its headers");
            if (line.isEmpty()) return headers;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            headers.putIfAbsent(line.substring(0, colon).strip().toLowerCase(Locale.ROOT), line.substring(colon + 1).strip());
        }
    }

    // One line ending in \r\n or \n (without it), or null at the end of the stream. budget[0] = bytes still allowed.
    private static String readLine(InputStream in, int[] budget) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (true) {
            int b = in.read();
            if (b < 0) return line.size() == 0 ? null : line.toString(StandardCharsets.ISO_8859_1);
            if (--budget[0] < 0) throw new RadioException(RadioException.Reason.NOT_A_STREAM, "The answer's headers are too long");
            if (b == '\n') break;
            line.write(b);
        }
        String text = line.toString(StandardCharsets.ISO_8859_1);
        return text.endsWith("\r") ? text.substring(0, text.length() - 1) : text;
    }

    private static String readText(InputStream in) throws IOException {
        byte[] bytes = in.readNBytes(MAX_PLAYLIST_BYTES);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // nothing more to do
        }
    }

    /** "Transfer-Encoding: chunked": the data comes in pieces, each with its length (hex) on a line in front. */
    private static final class ChunkedStream extends InputStream {
        private final InputStream in;
        private long left;      // bytes left in this piece
        private boolean done;

        ChunkedStream(InputStream in) {
            this.in = in;
        }

        private boolean nextChunk() throws IOException {
            if (done) return false;
            if (left == 0) {
                String line = readLine(in, new int[]{1024});
                if (line != null && line.isEmpty()) line = readLine(in, new int[]{1024}); // the line end after a piece
                if (line == null) {
                    done = true;
                    return false;
                }
                int semicolon = line.indexOf(';');
                try {
                    left = Long.parseLong((semicolon >= 0 ? line.substring(0, semicolon) : line).strip(), 16);
                } catch (NumberFormatException e) {
                    throw new IOException("Damaged chunked data");
                }
                if (left == 0) {
                    done = true;
                    return false;
                }
            }
            return true;
        }

        @Override
        public int read() throws IOException {
            if (!nextChunk()) return -1;
            int b = in.read();
            if (b >= 0) left--;
            return b;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (!nextChunk()) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
