package net.foxglove.icraft;

import net.foxglove.icraft.engine.BassBoost;
import net.foxglove.icraft.engine.RepeatMode;
import net.foxglove.icraft.engine.WorldSounds;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client-side configuration, registered as {@code ModConfig.Type.CLIENT} in {@link iCraft}.
 * Written to {@code config/icraft_music-client.toml}; loaded on physical clients only,
 * never on dedicated servers.
 */
public class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    // Note: the .comment(...) below is NOT a code comment — its text is written verbatim
    // into the generated .toml file above the "volume" entry.
    public static final ModConfigSpec.DoubleValue VOLUME = BUILDER
            .comment("iPod volume, from 0.0 (silent) to 1.0 (full)")
            .defineInRange("volume", 1.0, 0.0, 1.0);

    public static final ModConfigSpec.BooleanValue SHUFFLE = BUILDER
            .comment("Play the tracks of a list in random order")
            .define("shuffle", false);

    public static final ModConfigSpec.EnumValue<RepeatMode> REPEAT = BUILDER
            .comment("What happens when a track ends: OFF (stop after the last), LIST (start over) or ONE (same track again)")
            .defineEnum("repeat", RepeatMode.OFF);

    public static final ModConfigSpec.EnumValue<BassBoost> BASS_BOOST = BUILDER
            .comment("How much the bass is turned up in what you hear: OFF, LOW, MEDIUM or HIGH (also in the iPod's Settings)")
            .defineEnum("bassBoost", BassBoost.OFF);

    public static final ModConfigSpec.EnumValue<WorldSounds> WORLD_SOUNDS = BUILDER
            .comment("How loud blocks, steps, mobs, weather and ambience stay while iCraft music plays on you:",
                    "NORMAL, QUIETER (70 %), QUIET (50 %) or VERY_QUIET (30 %) (also in the iPod's Settings)")
            .defineEnum("worldSounds", WorldSounds.QUIETER);

    public static final ModConfigSpec.BooleanValue DOWNLOAD_SHARED_FILES = BUILDER
            .comment("Download the music files that other players share at a docking station on a server (private",
                    "servers only), so you can hear them. Switch off to only see the music notes.")
            .define("downloadSharedFiles", true);

    public static final ModConfigSpec.BooleanValue DOCK_DISPLAY = BUILDER
            .comment("Show what a playing docking station plays in a small label above it (also in the iPod's Settings)")
            .define("dockDisplay", true);

    public static final ModConfigSpec.BooleanValue SHOW_HEADPHONES = BUILDER
            .comment("Show headphones on players while music plays on them (also in the iPod's Settings)")
            .define("showHeadphones", true);

    public static final ModConfigSpec.BooleanValue WALLPAPER = BUILDER
            .comment("Draw your own picture from <game folder>/ipod/wallpaper/ behind the iPod's display and in its",
                    "fullscreen view (set with the Wallpaper button in the fullscreen view)")
            .define("wallpaper", false);

    public static final ModConfigSpec.ConfigValue<String> WALLPAPER_FILE = BUILDER
            .comment("The picture in <game folder>/ipod/wallpaper/ (a file name, .png, .jpg or .jpeg); chosen in the",
                    "iPod's fullscreen view. Empty or missing = the first picture there")
            .define("wallpaperFile", "");

    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> EXTRA_MUSIC_FOLDERS = BUILDER
            .comment("Extra folders to read music from, in addition to <game folder>/ipod/music (for example a mounted",
                    "network share). Absolute paths, or relative to the game folder. A share must be mounted first",
                    "(smb:// addresses do not work; use the mount path, e.g. /mnt/nas-music or //nas/music on Windows). Albums are folders that directly",
                    "contain audio files; Artist/Album folders are shown as 'Artist - Album'. The mod never writes there.")
            .defineListAllowEmpty("extraMusicFolders", java.util.List.of(), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> EXTRA_AUDIOBOOK_FOLDERS = BUILDER
            .comment("Extra folders to read audiobooks from, in addition to <game folder>/ipod/audiobooks.",
                    "One folder per book (also Author/Book).")
            .defineListAllowEmpty("extraAudiobookFolders", java.util.List.of(), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> EXTRA_PODCAST_FOLDERS = BUILDER
            .comment("Extra folders to read podcasts from, in addition to <game folder>/ipod/podcasts.",
                    "One folder per show.")
            .defineListAllowEmpty("extraPodcastFolders", java.util.List.of(), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> RADIO_STATIONS = BUILDER
            .comment("Internet radio stations for the iPod's Radio menu, as \"Name | address\" or \"address #Name\" (http or https), for example",
                    "\"Cool FM | https://stream.example.com/cool.mp3\". Shown after the stations in <game folder>/ipod/radio/.",
                    "MP3, AAC and Ogg Vorbis streams work; .pls and .m3u addresses are opened and their first stream used.")
            .defineListAllowEmpty("radioStations", java.util.List.of(), () -> "", o -> o instanceof String);

    public static final ModConfigSpec.BooleanValue SILENCE_BACKGROUND_MUSIC = BUILDER
            .comment("Stop the game's own background music while an iPod or a dock plays music for you")
            .define("silenceBackgroundMusic", true);

    public static final ModConfigSpec.BooleanValue STEREO_SPEAKERS = BUILDER
            .comment("Speakers on the left and right of a docking station (seen from its front) play the left and",
                    "right channel. Off: every speaker plays both channels mixed together.")
            .define("stereoSpeakers", true);

    public static final ModConfigSpec.BooleanValue PAUSE_APP_ON_LEAVE = BUILDER
            .comment("While the iPod controls a music app on your computer (Computer in the fullscreen view), leaving the",
                    "world or closing the game pauses that app. Switch off to let it play on (also in the iPod's Settings)")
            .define("pauseAppOnLeave", true);

    // The full spec, handed to {@code ModContainer.registerConfig(...)} in the mod constructor.
    public static final ModConfigSpec SPEC = BUILDER.build();
}
