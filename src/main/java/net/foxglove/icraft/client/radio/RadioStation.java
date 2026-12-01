package net.foxglove.icraft.client.radio;

import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.List;

/**
 * One radio station in the iPod's Radio menu.
 *
 * @param name  what the menu shows
 * @param urls  the stream address, then mirrors that are tried if it does not answer (at least one)
 * @param cover a picture for the station, or null
 */
public record RadioStation(String name, List<String> urls, @Nullable Path cover) {
    public RadioStation {
        urls = List.copyOf(urls);
    }

    /** The address a dock is told to play (the first one; listeners connect to it themselves). */
    public String url() {
        return urls.getFirst();
    }
}
