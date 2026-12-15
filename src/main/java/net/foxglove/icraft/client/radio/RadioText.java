package net.foxglove.icraft.client.radio;

import net.foxglove.icraft.engine.radio.LiveRadio;
import net.foxglove.icraft.engine.radio.RadioException;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** The texts the screens, the HUD and the dock label show for a radio station (B20). */
public final class RadioText {
    private RadioText() {}

    /** The line under the station's name: the song title the station sends, or what the station is doing. */
    public static Component subtitle(@Nullable LiveRadio radio) {
        if (radio == null) return Component.translatable("screen.icraft_music.radio.live");
        return switch (radio.status()) {
            case CONNECTING -> Component.translatable("screen.icraft_music.radio.connecting");
            case BUFFERING -> Component.translatable("screen.icraft_music.radio.buffering");
            case RECONNECTING -> Component.translatable("screen.icraft_music.radio.reconnecting");
            case FAILED -> Component.translatable("screen.icraft_music.radio.failed");
            case PLAYING -> radio.title().isEmpty()
                    ? Component.translatable("screen.icraft_music.radio.live")
                    : Component.literal(radio.title());
        };
    }

    /** The message when a station cannot be played: why, from the error (or "not reachable" if it does not say). */
    public static Component failed(String station, @Nullable Throwable error) {
        RadioException radio = find(error);
        String reason = radio != null && radio.reason() != RadioException.Reason.FORMAT_CHANGED
                ? radio.reason().key() : "unreachable";
        return Component.translatable("message.icraft_music.radio." + reason, station);
    }

    /** The RadioException inside an error (a failed sound arrives wrapped in other exceptions), or null. */
    @Nullable
    public static RadioException find(@Nullable Throwable error) {
        for (Throwable e = error; e != null; e = e.getCause()) {
            if (e instanceof RadioException radio) return radio;
            if (e.getCause() == e) break;
        }
        return null;
    }
}
