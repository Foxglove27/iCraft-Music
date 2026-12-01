package net.foxglove.icraft.client.audio.decode;

import java.io.IOException;

/**
 * A live stream switched to another sample rate or number of channels (some stations do that between songs). The
 * sound engine was told the format when the stream opened and cannot change it, so the stream has to be opened again.
 */
public class FormatChangedException extends IOException {
    public FormatChangedException(int sampleRate, int channels) {
        super("The stream changed its format (" + sampleRate + " Hz, " + channels + " channels)");
    }
}
