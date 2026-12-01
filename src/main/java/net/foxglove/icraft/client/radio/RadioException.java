package net.foxglove.icraft.client.radio;

import java.io.IOException;
import java.util.Locale;

/** Why a radio station could not be played. The reason picks the message the player sees. */
public class RadioException extends IOException {
    public enum Reason {
        /** The station did not answer (wrong address, offline, no internet), or the stream broke off for good. */
        UNREACHABLE,
        /** The address points into a local network, which is not allowed for a dock's radio (see LiveRadio). */
        NOT_ALLOWED,
        /** The station sends a format we cannot decode (Opus, HLS playlists, ...). */
        UNSUPPORTED,
        /** The address answers, but not with audio (a web page, an error page). */
        NOT_A_STREAM,
        /**
         * The station switched to another sample rate or number of channels. Not an error for the player: the
         * station is simply opened again with the new format.
         */
        FORMAT_CHANGED;

        /** The end of the message's lang key, e.g. {@code not_allowed}. */
        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Reason reason;

    public RadioException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public RadioException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
