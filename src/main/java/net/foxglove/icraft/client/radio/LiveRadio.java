package net.foxglove.icraft.client.radio;

import net.foxglove.icraft.client.audio.decode.AdtsSource;
import net.foxglove.icraft.client.audio.decode.FormatChangedException;
import net.foxglove.icraft.client.audio.decode.Mp3Source;
import net.foxglove.icraft.client.audio.decode.OggStreamSource;
import net.foxglove.icraft.client.audio.decode.PcmSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One radio station playing: one connection, one decoding thread, and a ring buffer of about 20 seconds of sound
 * that one or more speakers read from (a "tap" each), so all speakers of a dock hear the same moment.
 * <p>
 * The sound engine reads our audio on its own thread, which must never wait for the internet. So the thread here
 * reads and decodes the stream into the buffer, and a tap only copies what is there. If the buffer runs dry (the
 * internet is slow), the tap hands out silence instead of making the engine wait.
 * <p>
 * When the connection breaks off, the thread connects again by itself (after 1, 2, 4, 8 and 16 seconds) while the
 * speakers play silence; after that it gives up. Nothing here knows about Minecraft, so it can be tested alone.
 */
public final class LiveRadio {
    private static final Logger LOGGER = LoggerFactory.getLogger(LiveRadio.class);

    public enum Status { CONNECTING, PLAYING, BUFFERING, RECONNECTING, FAILED }

    private static final int RING_SECONDS = 20;
    private static final double START_SECONDS = 4;       // buffered before the speakers start
    private static final double LEAD_SECONDS = 10;       // a new reader starts up to this far back: a margin for slow moments
    private static final long START_TIMEOUT_MS = 12_000;  // ...or after this long with whatever has arrived
    private static final int[] RETRY_SECONDS = {1, 2, 4, 8, 16};
    private static final long STABLE_MS = 60_000;         // playing this long resets the retries
    private static final long IDLE_CLOSE_MS = 30_000;     // nobody read for this long: nobody listens, stop
    private static final long BUFFERING_SHOWN_MS = 2_000; // "Buffering" stays on screen this long after a gap
    private static final int CHUNK_FRAMES = 4096;
    private static final Set<String> MP3 = Set.of("audio/mpeg", "audio/mp3", "audio/x-mpeg", "audio/mpeg3");
    private static final Set<String> AAC = Set.of("audio/aac", "audio/aacp", "audio/x-aac", "audio/x-aacp");
    private static final Set<String> OGG = Set.of("application/ogg", "audio/ogg", "audio/x-ogg", "audio/vorbis");

    private final String name;
    private final List<String> urls;
    private final boolean publicOnly;

    // everything below is guarded by 'lock' (the decoding thread writes, the taps read)
    private final Object lock = new Object();
    private short[] ring;  // interleaved samples; null until the format is known
    private int ringFrames;
    private int sampleRate;
    private int channels;
    private long written;  // frames written since the start (the ring keeps the last ringFrames of them)
    private boolean ended; // the thread has stopped: no more audio will come
    private final List<Tap> taps = new ArrayList<>();
    private long lastRead = System.currentTimeMillis();
    private long underrunAt;

    private volatile boolean closed;
    private volatile Status status = Status.CONNECTING;
    private volatile String title = "";
    private volatile RadioException failure;
    private volatile IcyConnection connection;

    private LiveRadio(String name, List<String> urls, boolean publicOnly) {
        this.name = name;
        this.urls = List.copyOf(urls);
        this.publicOnly = publicOnly;
    }

    /**
     * Starts connecting to a station in the background and returns at once.
     *
     * @param urls       the station's address and its mirrors, tried in order
     * @param publicOnly refuse addresses in a local network (a dock's radio, see {@link IcyConnection})
     */
    public static LiveRadio start(String name, List<String> urls, boolean publicOnly) {
        LiveRadio radio = new LiveRadio(name, urls, publicOnly);
        Thread thread = new Thread(radio::run, "iCraft radio");
        thread.setDaemon(true); // never keeps the game from closing
        thread.start();
        return radio;
    }

    public String name() {
        return name;
    }

    /** What the station is doing right now (for the screen). */
    public Status status() {
        if (status == Status.PLAYING) {
            synchronized (lock) {
                if (System.currentTimeMillis() - underrunAt < BUFFERING_SHOWN_MS) return Status.BUFFERING;
            }
        }
        return status;
    }

    /** The song title the station sent last, or "". */
    public String title() {
        return title;
    }

    /** Why the station stopped for good, or null while it plays (or tries to). */
    public RadioException failure() {
        return failure;
    }

    /**
     * Waits until a few seconds are buffered (at most {@link #START_TIMEOUT_MS}) and returns a new reader of the
     * sound. Call it on a background thread, never on the render or sound thread.
     *
     * @throws RadioException if the station could not be reached or played at all
     */
    public PcmSource openTap() throws IOException {
        synchronized (lock) {
            long deadline = System.currentTimeMillis() + START_TIMEOUT_MS;
            while (!closed && !ended && (ring == null || written < (long) (START_SECONDS * sampleRate))) {
                long wait = deadline - System.currentTimeMillis();
                if (wait <= 0) break;
                try {
                    lock.wait(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while waiting for the station");
                }
            }
            if (ring == null || written == 0) {
                if (failure != null) throw failure;
                throw new RadioException(RadioException.Reason.UNREACHABLE, closed ? "The station was stopped" : "No sound arrived in time");
            }
            // all speakers of one dock start at the same moment: a new tap joins the others. The first one starts
            // a few seconds back (as far as there is sound), so a slow moment of the internet is not heard.
            long start = Math.max(0, written - (long) (LEAD_SECONDS * sampleRate));
            for (Tap other : taps) start = Math.min(start, other.position);
            Tap tap = new Tap(Math.max(start, written - ringFrames));
            taps.add(tap);
            lastRead = System.currentTimeMillis();
            return tap;
        }
    }

    /** Stops the station: closes the connection and lets the thread end. The taps then run out and end. */
    public void close() {
        closed = true;
        IcyConnection c = connection;
        if (c != null) c.close(); // a read that waits for data ends at once
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    // ---- the decoding thread ----

    private void run() {
        int retries = 0;
        boolean everPlayed = false;
        try {
            while (!closed) {
                long playingSince = 0;
                PcmSource source = null;
                try {
                    status = everPlayed ? Status.RECONNECTING : Status.CONNECTING;
                    IcyConnection c = connectAny();
                    connection = c;
                    if (closed) {
                        c.close();
                        break;
                    }
                    InputStream audio = c.metaInt() > 0 ? new IcyMetadataStream(c.body(), c.metaInt(), t -> title = t) : c.body();
                    source = openDecoder(c.contentType(), audio, t -> title = IcyMetadataStream.cleanTitle(t));
                    synchronized (lock) {
                        if (ring == null) {
                            sampleRate = source.sampleRate();
                            channels = source.channels();
                            ringFrames = sampleRate * RING_SECONDS;
                            ring = new short[ringFrames * channels];
                        } else if (source.sampleRate() != sampleRate || source.channels() != channels) {
                            // the speakers were set up for the old format: this session ends, the player starts a new one
                            throw new FormatChangedException(source.sampleRate(), source.channels());
                        }
                    }
                    status = Status.PLAYING;
                    everPlayed = true;
                    playingSince = System.currentTimeMillis();
                    LOGGER.info("Radio {}: playing ({} Hz, {} channels, {})", name, sampleRate, channels,
                            c.contentType().isEmpty() ? "type not given" : c.contentType());
                    pump(source);
                    if (!closed) LOGGER.info("Radio {}: the stream ended, connecting again", name);
                } catch (RadioException e) {
                    if (closed) break;
                    // a station that never played, or one that refuses us, is not tried again and again
                    if (!everPlayed || e.reason() != RadioException.Reason.UNREACHABLE) {
                        failure = e;
                        break;
                    }
                    LOGGER.info("Radio {}: {}", name, e.getMessage());
                } catch (FormatChangedException e) {
                    if (!closed) failure = new RadioException(RadioException.Reason.FORMAT_CHANGED, e.getMessage(), e);
                    break;
                } catch (IOException | RuntimeException e) {
                    if (closed) break;
                    if (!everPlayed) {
                        failure = brokeOff(e)
                                ? new RadioException(RadioException.Reason.UNREACHABLE, "The connection broke off: " + e.getMessage(), e)
                                : new RadioException(RadioException.Reason.UNSUPPORTED, "Could not decode the stream: " + e.getMessage(), e);
                        break;
                    }
                    LOGGER.info("Radio {}: the stream broke off ({})", name, e.toString());
                } finally {
                    closeSource(source); // here, on this thread: a decoder must not be closed while it decodes
                    IcyConnection c = connection;
                    if (c != null) c.close();
                    connection = null;
                }
                if (closed) break;
                if (playingSince > 0 && System.currentTimeMillis() - playingSince > STABLE_MS) retries = 0;
                if (retries >= RETRY_SECONDS.length) {
                    failure = new RadioException(RadioException.Reason.UNREACHABLE, "The station did not come back");
                    break;
                }
                status = Status.RECONNECTING;
                if (!sleep(RETRY_SECONDS[retries++] * 1000L)) break;
            }
        } finally {
            if (failure != null) {
                status = Status.FAILED;
                if (failure.reason() == RadioException.Reason.FORMAT_CHANGED) {
                    LOGGER.info("Radio {}: {}; it is opened again", name, failure.getMessage());
                } else {
                    LOGGER.warn("Radio {}: {}", name, failure.getMessage());
                }
            }
            synchronized (lock) {
                ended = true;
                lock.notifyAll();
            }
        }
    }

    // A network problem (the connection broke off or went quiet), as opposed to data we cannot decode
    private static boolean brokeOff(Throwable e) {
        return e instanceof java.net.SocketException || e instanceof java.net.SocketTimeoutException
                || e instanceof java.io.EOFException;
    }

    // The station's address, then its mirrors: the first that answers. The error kept is the most telling one.
    private IcyConnection connectAny() throws RadioException {
        RadioException best = null;
        for (String url : urls) {
            if (closed) break;
            try {
                return IcyConnection.open(url, publicOnly);
            } catch (RadioException e) {
                if (best == null || best.reason() == RadioException.Reason.UNREACHABLE) best = e;
            }
        }
        throw best != null ? best : new RadioException(RadioException.Reason.NOT_A_STREAM, "The station has no address");
    }

    // Picks the decoder from the type the station names, or else from the first bytes of the stream. Ogg streams carry
    // their titles inside (Vorbis comments): those go to onTitle.
    static PcmSource openDecoder(String contentType, InputStream raw, Consumer<String> onTitle) throws IOException {
        BufferedInputStream in = new BufferedInputStream(raw, 64 * 1024);
        in.mark(256);
        byte[] head = in.readNBytes(128);
        in.reset();
        if (head.length < 4) throw new RadioException(RadioException.Reason.NOT_A_STREAM, "The station sent no audio");

        String ascii = new String(head, StandardCharsets.ISO_8859_1);
        if (ascii.startsWith("OggS") && ascii.contains("OpusHead") || contentType.equals("audio/opus")) {
            throw new RadioException(RadioException.Reason.UNSUPPORTED, "Opus streams are not supported");
        }
        int b0 = head[0] & 0xFF, b1 = head[1] & 0xFF;
        boolean ogg = OGG.contains(contentType) || (!MP3.contains(contentType) && !AAC.contains(contentType) && ascii.startsWith("OggS"));
        boolean aac = AAC.contains(contentType) || (contentType.isEmpty() || contentType.equals("application/octet-stream"))
                && b0 == 0xFF && (b1 & 0xF6) == 0xF0;
        boolean mp3 = MP3.contains(contentType) || (contentType.isEmpty() || contentType.equals("application/octet-stream"))
                && (ascii.startsWith("ID3") || (b0 == 0xFF && (b1 & 0xE0) == 0xE0));
        if (ogg) return new OggStreamSource(in, onTitle);
        if (aac) return new AdtsSource(in);
        if (mp3) return new Mp3Source(in);
        throw new RadioException(RadioException.Reason.UNSUPPORTED,
                "Unsupported stream type " + (contentType.isEmpty() ? "(none given)" : contentType));
    }

    // Decodes into the ring until the stream ends (returns) or breaks (throws)
    private void pump(PcmSource source) throws IOException {
        short[] chunk = new short[CHUNK_FRAMES * channels];
        while (!closed) {
            int n = source.read(chunk, CHUNK_FRAMES);
            if (n <= 0) return;
            synchronized (lock) {
                int at = (int) (written % ringFrames);
                int first = Math.min(n, ringFrames - at); // up to the end of the ring, then from its start
                System.arraycopy(chunk, 0, ring, at * channels, first * channels);
                if (first < n) System.arraycopy(chunk, first * channels, ring, 0, (n - first) * channels);
                written += n;
                lock.notifyAll();
                if (System.currentTimeMillis() - lastRead > IDLE_CLOSE_MS) {
                    LOGGER.info("Radio {}: nobody is listening any more, stopping", name);
                    closed = true;
                }
            }
        }
    }

    // Waits between two connection attempts; false if the station was stopped meanwhile
    private boolean sleep(long ms) {
        long until = System.currentTimeMillis() + ms;
        synchronized (lock) {
            while (!closed) {
                long wait = until - System.currentTimeMillis();
                if (wait <= 0) return true;
                try {
                    lock.wait(wait);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return false;
    }

    private static void closeSource(PcmSource source) {
        if (source == null) return;
        try {
            source.close();
        } catch (IOException ignored) {
            // nothing more to do
        }
    }

    /** One reader of the station's sound (one speaker, or the player's ears). */
    private final class Tap implements PcmSource {
        private long position; // the next frame to hand out
        private boolean tapClosed;

        Tap(long position) {
            this.position = position;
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
        public boolean isLive() {
            return true;
        }

        /**
         * Copies what is buffered. Never waits: if too little is there, the rest is silence (unless the station has
         * ended, then it hands out the rest and after that 0, the end).
         */
        @Override
        public int read(short[] out, int maxFrames) {
            synchronized (lock) {
                if (tapClosed) return 0;
                lastRead = System.currentTimeMillis();
                if (position < written - ringFrames) position = written - ringFrames; // fell behind (paused): catch up
                int n = (int) Math.min(maxFrames, written - position);
                int at = (int) (position % ringFrames);
                int first = Math.min(n, ringFrames - at);
                System.arraycopy(ring, at * channels, out, 0, first * channels);
                if (first < n) System.arraycopy(ring, 0, out, first * channels, (n - first) * channels);
                position += n;
                if (n == maxFrames) return n;
                if (ended || closed) return n; // nothing more will come: the stream ends after this
                java.util.Arrays.fill(out, n * channels, maxFrames * channels, (short) 0); // a gap: silence
                underrunAt = System.currentTimeMillis();
                return maxFrames;
            }
        }

        @Override
        public void seek(long frame) throws IOException {
            throw new IOException("A live stream cannot seek");
        }

        /** The last tap to close stops the station. */
        @Override
        public void close() {
            boolean last;
            synchronized (lock) {
                if (tapClosed) return;
                tapClosed = true;
                taps.remove(this);
                last = taps.isEmpty();
            }
            if (last) LiveRadio.this.close();
        }
    }
}
