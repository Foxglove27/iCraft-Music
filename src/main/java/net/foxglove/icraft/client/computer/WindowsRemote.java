package net.foxglove.icraft.client.computer;

import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The Windows media controls (B21, 0.9.1): SMTC, the "System Media Transport Controls" that Windows' media keys and
 * its volume pop-up use. Spotify, browser tabs, the Media Player and most other players report there. Java cannot
 * reach SMTC, so this class starts one hidden Windows PowerShell 5.1 running {@code windows-media.ps1} (shipped in the
 * jar, copied into the game folder) and talks to it through its input and output: one request per line in, the answer
 * lines out (the protocol is described at the top of the script). No Minecraft classes, so it can be tested on its own
 * with a stand-in for PowerShell.
 *
 * <p>Windows tells no app volume and no playlists: {@link NowPlaying#volume()} is always -1 (the bar says "set it in
 * the app", Mute pauses), {@link #playlists} is null. There is no track id either, so a jump on the time bar is sent
 * as a position.
 *
 * <p>Thread-safe: every request holds the object's lock, so the shutdown hook may use the worker's instance.
 */
public final class WindowsRemote implements MediaRemote {
    static final String SCRIPT_RESOURCE = "windows-media.ps1";
    static final String SCRIPT_FILE = "icraft_music-windows-media.ps1";
    private static final long READY_MS = 20_000;  // PowerShell's first start can be slow (antivirus scans)
    private static final long ANSWER_MS = 5_000;
    private static final int KEEP_COVERS = 20;
    private static final int COVER_TRIES = 3;     // an app may report its cover a moment after the title
    private static final long COVER_RETRY_NANOS = TimeUnit.SECONDS.toNanos(2);
    private static final String EOF = "\u0000eof"; // put into the queue when the helper's output ends
    // a Spotify address, e.g. spotify:playlist:37i9dQZF1DX...
    private static final Pattern SPOTIFY_URI = Pattern.compile("spotify:(playlist|album|artist|track|show|episode):([A-Za-z0-9]+)");
    // Windows opens an address like a double-click, which for file: or a program's own scheme can start a program,
    // so only these get through (the script checks the same)
    private static final Pattern OPENABLE = Pattern.compile("(?i)(spotify|https?):\\S+");

    // what is known about one track's cover: the file address ("" = none yet), how often the app had none, when to ask again
    private record Cover(String url, int misses, long retryAt) {}

    private record Answer(List<String[]> lines, String result) {}

    private final Process process;
    private final BufferedWriter toHelper;
    private final LinkedBlockingQueue<String> fromHelper = new LinkedBlockingQueue<>();
    private final Path coverFolder;
    private final Map<String, Cover> covers = new HashMap<>();             // track key -> cover (worker thread)
    private final Map<String, NowPlaying.Status> lastStatus = new HashMap<>(); // app id -> its last clear status
    private int sequence;           // guarded by this
    private volatile boolean closed;

    /** Starts the helper for the game in this folder. Throws if PowerShell cannot be started or does not get ready. */
    public WindowsRemote(Path gameDirectory) throws IOException, InterruptedException {
        this(command(installScript(gameDirectory)), gameDirectory.resolve("icraft_music-computer-covers"));
    }

    /** Starts any program that speaks the script's protocol (the tests use a stand-in). */
    WindowsRemote(List<String> command, Path coverFolder) throws IOException, InterruptedException {
        this.coverFolder = coverFolder;
        process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        toHelper = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        Thread reader = new Thread(() -> readLines(process.getInputStream()), "iCraft computer helper");
        reader.setDaemon(true);
        reader.start();
        try {
            // the helper says "0 end ready <version>" when it can talk to Windows, else "0 end error <message>"
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(READY_MS);
            String[] fields;
            do {
                fields = next(deadline);
            } while (!fields[0].equals("0") || fields.length < 3 || !fields[1].equals("end"));
            if (!fields[2].equals("ready")) {
                throw new IOException("The Windows media helper could not start: " + field(fields, 3));
            }
        } catch (IOException | InterruptedException | RuntimeException e) {
            process.destroyForcibly();
            throw e;
        }
    }

    // ---- starting PowerShell ----

    /** Copies the script from the jar into the game folder (only when it is missing or different) and returns it. */
    static Path installScript(Path gameDirectory) throws IOException {
        byte[] script;
        try (InputStream in = WindowsRemote.class.getResourceAsStream(SCRIPT_RESOURCE)) {
            if (in == null) throw new IOException(SCRIPT_RESOURCE + " is missing from the mod");
            script = in.readAllBytes();
        }
        Path file = gameDirectory.resolve(SCRIPT_FILE);
        if (!Files.isRegularFile(file) || !Arrays.equals(Files.readAllBytes(file), script)) {
            Path part = gameDirectory.resolve(SCRIPT_FILE + ".part");
            Files.write(part, script);
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return file;
    }

    // Windows PowerShell 5.1 by its full path (PowerShell 7 cannot load Windows' media types); the script runs as a
    // readable file, and "Bypass" applies to this one process only (a policy set by an administrator still wins)
    static List<String> command(Path script) {
        String root = System.getenv("SystemRoot");
        Path exe = root == null ? null : Path.of(root, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        String powershell = exe != null && Files.isRegularFile(exe) ? exe.toString() : "powershell.exe";
        return List.of(powershell, "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-File", script.toString());
    }

    // reader thread: every line the helper writes goes into the queue; EOF when it ends
    private void readLines(InputStream in) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) fromHelper.add(line);
        } catch (IOException e) {
            // the helper has ended
        } finally {
            fromHelper.add(EOF);
        }
    }

    // ---- the protocol ----

    // Sends one request and collects its answer lines up to "<seq> end ok|error ...". Lines of an earlier request
    // that timed out carry an older number and are skipped.
    private synchronized Answer request(String command, String... args) throws IOException, InterruptedException {
        if (closed || !process.isAlive()) throw new IOException("The Windows media helper has ended");
        String seq = Integer.toString(++sequence);
        StringBuilder line = new StringBuilder(seq).append('\t').append(command);
        for (String arg : args) line.append('\t').append(escape(arg));
        toHelper.write(line.append('\n').toString()); // one write, so a "quit" from close() never lands in the middle
        toHelper.flush();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ANSWER_MS);
        List<String[]> lines = new ArrayList<>();
        while (true) {
            String[] fields = next(deadline);
            if (!fields[0].equals(seq)) continue;
            if (fields.length >= 3 && fields[1].equals("end")) {
                if (fields[2].equals("ok")) return new Answer(lines, field(fields, 3));
                throw new IOException("Windows media helper, " + command + ": " + field(fields, 3));
            }
            lines.add(fields);
        }
    }

    // the next line, split into its fields; throws when the deadline passes or the helper has ended
    private String[] next(long deadline) throws IOException, InterruptedException {
        long wait = deadline - System.nanoTime();
        String line = wait > 0 ? fromHelper.poll(wait, TimeUnit.NANOSECONDS) : fromHelper.poll();
        if (line == null) throw new IOException("The Windows media helper did not answer in time");
        if (line.equals(EOF)) {
            fromHelper.add(EOF); // stays there for whoever asks next
            throw new IOException("The Windows media helper has ended");
        }
        String[] fields = line.split("\t", -1);
        for (int i = 0; i < fields.length; i++) fields[i] = unescape(fields[i]);
        return fields;
    }

    private static String field(String[] fields, int index) {
        return index < fields.length ? fields[index] : "";
    }

    static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "\\r").replace("\n", "\\n");
    }

    static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                out.append(switch (n) {
                    case 't' -> '\t';
                    case 'r' -> '\r';
                    case 'n' -> '\n';
                    default -> n;
                });
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String number(double d) {
        return String.format(Locale.ROOT, "%.3f", d);
    }

    // ---- reading the apps ----

    @Override
    public List<MediaApp> poll() throws IOException, InterruptedException {
        Answer answer = request("poll");
        long readAt = System.nanoTime();
        List<MediaApp> apps = new ArrayList<>();
        // <seq> app <id> <name> <title> <artist> <album> <status> <position> <length> <canSeek> <canNext> <canPrevious>
        for (String[] f : answer.lines()) {
            if (f.length < 13 || !f[1].equals("app")) continue;
            String id = f[2];
            String title = f[4], artist = f[5], album = f[6];
            NowPlaying now = new NowPlaying(title, artist, album, coverFor(id, title, artist, album), status(id, f[7]),
                    parse(f[8]), readAt, parse(f[9]), null, f[10].equals("1"), f[11].equals("1"), f[12].equals("1"), -1);
            apps.add(new MediaApp(id, f[3].isBlank() ? id : f[3], now));
        }
        lastStatus.keySet().retainAll(apps.stream().map(MediaApp::id).toList());
        return apps;
    }

    // Playing and Paused as they are; "Changing" (between two tracks) keeps the status from before, so a track change
    // never looks like a stop or a new start; Closed, Opened and Stopped count as stopped
    private NowPlaying.Status status(String id, String text) {
        NowPlaying.Status status = switch (text) {
            case "Playing" -> NowPlaying.Status.PLAYING;
            case "Paused" -> NowPlaying.Status.PAUSED;
            case "Changing" -> lastStatus.getOrDefault(id, NowPlaying.Status.PAUSED);
            default -> NowPlaying.Status.STOPPED;
        };
        lastStatus.put(id, status);
        return status;
    }

    private static double parse(String s) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    // The cover as a file address: asked for once per track (title, artist and album), written by the helper into
    // icraft_music-computer-covers/smtc-<hash>.thumb; an app without one yet is asked again twice, 2 s apart.
    @Nullable
    private String coverFor(String id, String title, String artist, String album) throws InterruptedException {
        if (title.isEmpty() && artist.isEmpty() && album.isEmpty()) return null;
        String key = id + '\n' + title + '\n' + artist + '\n' + album;
        Cover known = covers.get(key);
        if (known != null && (!known.url().isEmpty() || known.misses() >= COVER_TRIES || System.nanoTime() - known.retryAt() < 0)) {
            return known.url().isEmpty() ? null : known.url();
        }
        if (covers.size() > 500) covers.clear(); // a long session: start over rather than grow
        Path file = coverFolder.resolve("smtc-" + hash(key) + ".thumb");
        String url = "";
        try {
            if (!Files.isRegularFile(file)) {
                Files.createDirectories(coverFolder);
                if (request("cover", id, file.toString()).result().equals("ok")) cleanUp();
            }
            if (Files.isRegularFile(file)) url = file.toUri().toString();
        } catch (IOException e) {
            // a timeout or an app that just closed: try again with the next look
        }
        int misses = known == null ? 1 : known.misses() + 1;
        covers.put(key, new Cover(url, url.isEmpty() ? misses : 0, System.nanoTime() + COVER_RETRY_NANOS));
        return url.isEmpty() ? null : url;
    }

    private static String hash(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has SHA-1
        }
    }

    // keeps the newest 20 covers written here (the downloaded ones, *.img, are ComputerCovers' own)
    private void cleanUp() {
        List<Path> files;
        try (Stream<Path> list = Files.list(coverFolder)) {
            files = list.filter(p -> p.getFileName().toString().endsWith(".thumb"))
                    .sorted(Comparator.comparingLong(WindowsRemote::modified).reversed()).toList();
        } catch (IOException e) {
            return;
        }
        for (int i = KEEP_COVERS; i < files.size(); i++) {
            Path old = files.get(i);
            try {
                Files.deleteIfExists(old);
            } catch (IOException e) {
                continue; // in use: next time
            }
            String url = old.toUri().toString();
            covers.values().removeIf(c -> c.url().equals(url));
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    // ---- the buttons ----

    @Override
    public void playPause(String appId) throws IOException, InterruptedException {
        request("playpause", appId);
    }

    @Override
    public void pause(String appId) throws IOException, InterruptedException {
        request("pause", appId);
    }

    @Override
    public void play(String appId) throws IOException, InterruptedException {
        request("play", appId);
    }

    @Override
    public void next(String appId) throws IOException, InterruptedException {
        request("next", appId);
    }

    @Override
    public void previous(String appId) throws IOException, InterruptedException {
        request("previous", appId);
    }

    @Override
    public void seek(String appId, double offsetSeconds) throws IOException, InterruptedException {
        request("seek", appId, number(offsetSeconds));
    }

    /** Windows has no track ids ({@link NowPlaying#trackId()} is null), so this jumps within whatever plays. */
    @Override
    public void setPosition(String appId, String trackId, double seconds) throws IOException, InterruptedException {
        request("position", appId, number(seconds));
    }

    @Override
    public void setVolume(String appId, double volume) {
        throw new UnsupportedOperationException("Windows tells no app volume");
    }

    @Override
    @Nullable
    public List<Playlist> playlists(String appId) {
        return null; // Windows does not list an app's playlists
    }

    @Override
    @Nullable
    public String activePlaylist(String appId) {
        return null;
    }

    @Override
    public void playPlaylist(String appId, String playlistId) {
        throw new UnsupportedOperationException("Windows does not list an app's playlists");
    }

    @Override
    public void openUri(String appId, String uri) throws IOException, InterruptedException {
        String address = windowsAddress(uri);
        if (!OPENABLE.matcher(address).matches()) {
            throw new IOException("Windows only opens spotify:, http: and https: addresses, not " + address);
        }
        request("open", address);
    }

    /**
     * The address to open on Windows. A {@code spotify:} address only shows the playlist there, so it becomes the web
     * link with {@code ?autoplay=true}, which Spotify plays (found in the probe, 2026-12-07); anything else stays.
     */
    static String windowsAddress(String uri) {
        Matcher spotify = SPOTIFY_URI.matcher(uri);
        if (spotify.matches()) return "https://open.spotify.com/" + spotify.group(1) + "/" + spotify.group(2) + "?autoplay=true";
        return uri;
    }

    /** PowerShell needs a second or two to start, too long for the shutdown hook: it uses this open one instead. */
    @Override
    public boolean slowToOpen() {
        return true;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            toHelper.write("q\tquit\n");
            toHelper.flush();
        } catch (IOException e) {
            // it has ended already
        }
        try {
            if (!process.waitFor(500, TimeUnit.MILLISECONDS)) process.destroyForcibly();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
}
