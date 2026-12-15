package net.foxglove.icraft.engine.share;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A queue entry can come from a server that is not trusted, and its hash and extension become a file name, so these
 * checks guard the listener's disk.
 */
class QueueEntryTest {
    private static final String HASH = "0123456789abcdef".repeat(4); // 64 lower-case hex digits

    @Test
    void safeOnlyForAHashAndAKnownExtension() {
        assertTrue(QueueEntry.isSafe(HASH, "ogg"));
        assertTrue(QueueEntry.isSafe(HASH, "m4b"));
        assertFalse(QueueEntry.isSafe(HASH.toUpperCase(), "ogg"));   // upper case
        assertFalse(QueueEntry.isSafe(HASH.substring(1), "ogg"));    // 63 digits
        assertFalse(QueueEntry.isSafe("../" + HASH.substring(3), "ogg"));
        assertFalse(QueueEntry.isSafe(HASH, "exe"));
        assertFalse(QueueEntry.isSafe(HASH, "ogg/../x"));
        assertFalse(QueueEntry.isSafe(null, "ogg"));
        assertFalse(QueueEntry.isSafe(HASH, null));
    }

    @Test
    void validatedRefusesWhatIsNotSafe() {
        assertTrue(QueueEntry.validated("nothex", "ogg", "t", "a", 0, -1, 100).isEmpty());
        assertTrue(QueueEntry.validated(HASH, "exe", "t", "a", 0, -1, 100).isEmpty());
    }

    @Test
    void validatedCleansTheTexts() {
        QueueEntry e = QueueEntry.validated(HASH, "ogg", "a\u0007b", "x".repeat(60), 0, -1, 100).orElseThrow();
        assertEquals("ab", e.title());
        assertEquals(QueueEntry.MAX_TEXT, e.album().length());
        assertEquals("", QueueEntry.validated(HASH, "ogg", null, null, 0, -1, 100).orElseThrow().title());
    }

    @Test
    void validatedClampsTheTimes() {
        // too short: at least one second
        assertEquals(QueueEntry.MIN_LENGTH_TICKS, entry(0, -1, 5).lengthTicks());
        // a start past the end of the file plays from the beginning
        assertEquals(0, entry(100, -1, 50).startTicks());
        // a chapter end closer than one second after its start is pushed out
        assertEquals(30, entry(10, 15, 100).endTicks());
        // negative starts and huge lengths are cut
        assertEquals(0, entry(-50, -1, 100).startTicks());
        assertEquals(QueueEntry.MAX_LENGTH_TICKS, entry(0, -1, Integer.MAX_VALUE).lengthTicks());
    }

    @Test
    void playTicks() {
        assertEquals(20, entry(10, 30, 100).playTicks()); // a chapter
        assertEquals(90, entry(10, -1, 100).playTicks()); // the rest of the file
    }

    private static QueueEntry entry(int start, int end, int length) {
        Optional<QueueEntry> e = QueueEntry.validated(HASH, "ogg", "t", "a", start, end, length);
        return e.orElseThrow();
    }
}
