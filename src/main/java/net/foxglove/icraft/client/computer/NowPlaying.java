package net.foxglove.icraft.client.computer;

import org.jetbrains.annotations.Nullable;

/**
 * What a music app on the computer reports about its current track (B21). Plain data, no Minecraft classes, so the
 * backends can be tested on their own. Empty strings mean "the app did not say".
 *
 * @param positionSeconds where the track was when it was read (-1 = unknown)
 * @param readAtNanos     {@link System#nanoTime()} at that moment, to move the position on while it plays
 * @param lengthSeconds   the track's length (-1 = unknown, e.g. a live stream in a browser)
 * @param trackId         the app's id for the track, needed to jump to a position (null = none)
 * @param volume          the app's own volume, 0 to 1 (-1 = it does not say)
 */
public record NowPlaying(String title, String artist, String album, @Nullable String artUrl, Status status,
                         double positionSeconds, long readAtNanos, double lengthSeconds, @Nullable String trackId,
                         boolean canSeek, boolean canNext, boolean canPrevious, double volume) {

    public enum Status { PLAYING, PAUSED, STOPPED }

    /** The position now: the one read, plus the time since then while it plays; clamped to the length. */
    public double positionNow() {
        if (positionSeconds < 0) return -1;
        double now = positionSeconds;
        if (status == Status.PLAYING) now += (System.nanoTime() - readAtNanos) / 1e9;
        return lengthSeconds > 0 ? Math.min(now, lengthSeconds) : now;
    }
}
