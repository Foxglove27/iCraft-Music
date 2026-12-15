package net.foxglove.icraft.engine.radio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The checks a radio station's address and name pass before a dock or the iPod uses them. */
class RadioAddressTest {

    @Test
    void acceptsHttpAndHttps() {
        assertTrue(RadioAddress.isValidUrl("http://radio.example/stream"));
        assertTrue(RadioAddress.isValidUrl("HTTPS://radio.example/stream.mp3"));
    }

    @Test
    void refusesOtherSchemesAndBrokenText() {
        assertFalse(RadioAddress.isValidUrl(null));
        assertFalse(RadioAddress.isValidUrl("ftp://radio.example/stream"));
        assertFalse(RadioAddress.isValidUrl("file:///etc/passwd"));
        assertFalse(RadioAddress.isValidUrl("http://radio.example/a b"));     // space
        assertFalse(RadioAddress.isValidUrl("http://radio.example/a\nb"));    // control character
        assertFalse(RadioAddress.isValidUrl("http://radio.example/a\u007Fb")); // DEL
    }

    @Test
    void lengthLimit() {
        String base = "http://";
        assertTrue(RadioAddress.isValidUrl(base + "a".repeat(RadioAddress.MAX_URL - base.length())));
        assertFalse(RadioAddress.isValidUrl(base + "a".repeat(RadioAddress.MAX_URL - base.length() + 1)));
    }

    @Test
    void cleanNameReplacesControlCharactersAndCuts() {
        assertEquals("ab cd", RadioAddress.cleanName("  ab\u0001cd  "));
        assertEquals(RadioAddress.MAX_NAME, RadioAddress.cleanName("x".repeat(100)).length());
    }
}
