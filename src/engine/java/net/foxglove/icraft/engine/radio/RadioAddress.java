package net.foxglove.icraft.engine.radio;

import java.util.Locale;

/**
 * The rules for a radio station's address and name (B20), the same on the client and the server. No Minecraft
 * classes in here, so the radio code can use it in tests outside the game.
 */
public final class RadioAddress {
    public static final int MAX_NAME = 48;
    public static final int MAX_URL = 512;

    private RadioAddress() {}

    /** True for an http:// or https:// address of at most {@link #MAX_URL} characters, without spaces or control characters. */
    public static boolean isValidUrl(String url) {
        if (url == null || url.length() > MAX_URL) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false;
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c <= ' ' || c == 0x7F) return false;
        }
        return true;
    }

    /** The name, cut to {@link #MAX_NAME} characters, with control characters replaced by spaces. */
    public static String cleanName(String name) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length() && out.length() < MAX_NAME; i++) {
            char c = name.charAt(i);
            out.append(Character.isISOControl(c) ? ' ' : c);
        }
        return out.toString().strip();
    }
}
