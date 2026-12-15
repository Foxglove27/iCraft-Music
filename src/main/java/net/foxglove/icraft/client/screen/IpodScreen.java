package net.foxglove.icraft.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.foxglove.icraft.client.IpodMute;
import net.foxglove.icraft.client.DockControl;
import net.foxglove.icraft.client.IpodPlayer;
import net.foxglove.icraft.client.IpodSettings;
import net.foxglove.icraft.client.IpodVolume;
import net.foxglove.icraft.client.audio.AudiobookProgress;
import net.foxglove.icraft.client.audio.CoverArt;
import net.foxglove.icraft.client.audio.LibraryCache;
import net.foxglove.icraft.client.audio.LocalMusic;
import net.foxglove.icraft.client.audio.RecentlyPlayed;
import net.foxglove.icraft.client.audio.SongPlaylists;
import net.foxglove.icraft.client.audio.Wallpaper;
import net.foxglove.icraft.block.DockBlockEntity;
import net.foxglove.icraft.client.computer.ComputerRemote;
import net.foxglove.icraft.engine.computer.MediaApp;
import net.foxglove.icraft.engine.radio.RadioStation;
import net.foxglove.icraft.client.radio.RadioStations;
import net.foxglove.icraft.item.IpodColor;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.GlobalPos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxSong;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

public class IpodScreen extends Screen {
    // ---- Sizes ----
    // The layout below is counted in "artwork pixels" (from the flat picture the screen was first drawn from;
    // one is a fifth of a model unit): PX is how many GUI pixels one of them is. Change it to resize the iPod.
    // BODY_W x BODY_H is the iPod with a margin of two artwork pixels all round (the model's body is 40 x 60).
    private static final int PX = 4;

    private static final int BODY_W = 44 * PX;
    private static final int BODY_H = 64 * PX;

    // The display, measured from the iPod's top-left corner
    private static final int DISPLAY_X = 6 * PX;
    private static final int DISPLAY_Y = 6 * PX;
    private static final int DISPLAY_W = 32 * PX;
    private static final int DISPLAY_H = 23 * PX;
    private static final int HEADER_H = 5 * PX; // the light blue strip at the top of the display
    private static final int STATUS_ICON_Y = DISPLAY_Y + (HEADER_H - 5) / 2; // top of the play / pause symbol in the header

    // The click wheel
    private static final int WHEEL_X = 22 * PX; // centre of the wheel
    private static final int WHEEL_Y = 46 * PX;
    private static final int WHEEL_R = 13 * PX; // outer radius
    private static final int CENTER_R = 5 * PX; // radius of the middle button

    // ---- The 3D model (P18a, drawn by IpodModelView) ----
    // GUI pixels (before fitScale) per model unit (1/16 block). The model's body (x 4-12, y 2-14) then covers
    // artwork pixels 2-42 x 2-62, its screen the display and its wheel the wheel, so the constants above fit it.
    // Re-measure them if the model changes.
    private static final float MODEL_UNIT = 5 * PX;
    // How far in front of the dimmed background the model is drawn, so the background never hides it
    private static final float MODEL_Z = 200.0F;
    // The model's front (glass, wheel) is less than half a unit in front of its centre. The display's contents are
    // drawn just in front of it, in the same turn, so they stay on the screen while the iPod turns into place.
    private static final float DISPLAY_Z = 0.5F * MODEL_UNIT + 1.0F;
    // The middle of the (hidden) glass: model z 1.3125, moved 7.0625 forward by ipod_assembled, minus the centre 8.
    // It lies between the front of the model's screen (0.3625 units) and the front of the frontplate (0.4125).
    private static final float GLASS_Z = 0.375F * MODEL_UNIT;
    // How far the iPod is turned (degrees) when it starts to slide in; it ends facing the player
    private static final float TURN_DEGREES = 25.0F;

    // The list inside the display
    private static final int LIST_Y = DISPLAY_Y + HEADER_H;
    private static final int ROW_H = 12;
    private static final int ROWS = 5;
    private static final int PAD = 3;
    private static final int THUMB = 10; // size of the little album cover

    // The open/close animation lasts this many milliseconds
    private static final long ANIM_MS = 400;
    // A background inside the display (selected row, volume bar, empty cover) lies this far behind what is drawn on
    // it. In the same plane the two fight over the depth while the iPod turns, and the text flickers (MV1).
    private static final float BEHIND = -0.5F;

    // Two clicks on the middle button closer together than this count as a double-click
    private static final long DOUBLE_CLICK_MS = 350;

    // When the top of the iPod (above the display) was clicked last, for the double-click that opens the
    // fullscreen view (B23). -1 = no click is waiting.
    private long lastTopClick = -1;
    private boolean wallpaperShown; // the wallpaper was drawn this frame (the header text colour depends on it)

    // When a single click on the middle button is waiting to see if a second one follows,
    // this is the time (in milliseconds) when we give up waiting. -1 means nothing is waiting.
    private long pendingActivateAt = -1;

    // 'detail' is a small grey text after the name (for example the saved time in an audiobook chapter)
    // 'item' describes the file when the track can be shared through a dock (file sharing)
    private record Track(Component name, Runnable play, @Nullable String detail, @Nullable DockControl.FileItem item) {
        Track(Component name, Runnable play) {
            this(name, play, null, null);
        }
    }

    // An album or a book. 'startRow' is the row to highlight when it is opened (a book's last chapter).
    // 'detail' is a small grey text on the right of the row (the disc count "12/32" on the Music Discs row)
    private record AlbumView(Component name, @Nullable Path cover, @Nullable ItemStack icon, List<Track> tracks,
                             int startRow, @Nullable String detail) {
        AlbumView(Component name, @Nullable Path cover, @Nullable ItemStack icon, List<Track> tracks) {
            this(name, cover, icon, tracks, 0, null);
        }

        AlbumView(Component name, @Nullable Path cover, @Nullable ItemStack icon, List<Track> tracks, int startRow) {
            this(name, cover, icon, tracks, startRow, null);
        }
    }

    // Which list the display is showing. Menu goes up one level: TRACKS -> ALBUMS -> MENU,
    // CHAPTERS -> BOOKS -> MENU, SETTINGS -> MENU, a playlist's TRACKS -> PLAYLISTS -> MENU.
    // ACTIONS (the right-click menu) and NAME (typing a playlist's name) go back to the page they were opened on.
    private enum Page { MENU, ALBUMS, TRACKS, BOOKS, CHAPTERS, SETTINGS, SEARCH, CONFIRM_RESET, RECENT, PLAYLISTS,
        ACTIONS, NAME }

    // ids of the menu entries (the rows are Music, NAS (only with extra folders), Audiobooks, Podcasts, Settings)
    private static final int MENU_MUSIC = 0;
    private static final int MENU_BOOKS = 1;
    private static final int MENU_PODCASTS = 2;
    private static final int MENU_SETTINGS = 3;
    private static final int MENU_NAS = 4;
    // the entries of the NAS submenu
    // (8 was the Search row; search opens from the header's icon since B33)
    private static final int MENU_MANUAL = 9; // opens the iCraft Manual
    private static final int MENU_RECENT = 10; // Recently played (B28)
    private static final int MENU_PLAYLISTS = 11; // the player's own playlists (B31)
    private static final int NAS_MUSIC = 5;
    private static final int NAS_BOOKS = 6;
    private static final int NAS_PODCASTS = 7;
    private static final int SETTING_SHUFFLE = 0;
    // row 1 = Repeat: the last else in settingRow and in the Settings click, so it needs no constant
    private static final int SETTING_BASS = 2;
    private static final int SETTING_WORLD = 3;
    private static final int SETTING_STEREO = 4;
    private static final int SETTING_GAME_MUSIC = 5;
    private static final int SETTING_DOWNLOADS = 6;
    private static final int SETTING_DOCK_DISPLAY = 7;
    private static final int SETTING_HEADPHONES = 8;
    // no Wallpaper row: the fullscreen view's picker turns it on (a picture) and off ("None")
    private static final int SETTING_PAUSE_ON_LEAVE = 9; // leaving pauses the computer's app (B21)
    private static final int SETTING_RESET = 10; // opens the confirmation page
    private static final int SETTING_ROWS = 11;
    // the confirmation page for the reset: Cancel first, so a hasty click changes nothing
    private static final int CONFIRM_CANCEL = 0;
    private static final int CONFIRM_RESET_ROW = 1;

    private Page page = Page.MENU;

    @Nullable
    private final GlobalPos dock; // the dock this iPod sits in, or null when the player holds it
    private final boolean dockOwner; // only the player who docked the iPod controls the dock
    private final IpodColor color;       // this iPod's colour (the fullscreen view uses it as its accent)
    private final IpodColor wheelColor;  // its click wheel's colour
    private final IpodColor buttonColor; // its centre button's colour
    @Nullable
    private ItemStack modelStack; // a stand-in iPod with these colours, for drawing the model (IpodModelView.stack)
    private final List<AlbumView> albums = new ArrayList<>();
    private final List<AlbumView> nas = new ArrayList<>();

    // The ALBUMS and TRACKS pages show either the local music or the NAS music
    private enum AlbumSection { MUSIC, NAS }
    private AlbumSection albumSection = AlbumSection.MUSIC;
    // ---- search: an index of everything the lists show, filtered by the typed text ----
    // 'row' is -1 for the album/book/show itself, otherwise the track/chapter/episode row inside 'view'.
    record SearchEntry(AlbumView view, int row, boolean chapters, String label, String text, String compact,
                       String tag) {}
    private static final int SEARCH_MAX_RESULTS = 200;
    static final int SEARCH_MAX_LENGTH = 32; // also the fullscreen view's search box
    private final List<SearchEntry> searchIndex = new ArrayList<>();
    private List<SearchEntry> results = List.of();
    private String searchQuery = "";
    private boolean cameFromSearch; // the album page was opened from a search result: Menu goes back to the results
    private int searchSelected;
    // B33: search opens from the header's icon on any page; Menu (or Backspace with nothing typed) on the search page
    // goes back to that page. This is everything needed to show it again as it was.
    // 'openPlaylist' is the name of the playlist shown on the TRACKS page (null for an album), so it is found again
    // after a rebuild even if an album has the same name
    private record SearchReturn(Page page, int selected, @Nullable AlbumView open, int openedIndex,
                                boolean cameFromRecent, boolean inNas, AlbumSection albumSection,
                                BookSection bookSection, @Nullable String openPlaylist) {}
    @Nullable
    private SearchReturn searchReturn;
    // The header's search icon, '#' = a pixel: a magnifying glass
    private static final String[] SEARCH_ICON = {
            ".###...",
            "#...#..",
            "#...#..",
            "#...#..",
            ".###...",
            ".....#.",
            "......#"};
    private static final int SEARCH_ICON_W = 7;
    private static final int SEARCH_ICON_Y = DISPLAY_Y + (HEADER_H - SEARCH_ICON.length) / 2;

    // ---- Recently played (B28): the albums, books and shows from RecentlyPlayed, found in the lists above ----
    // 'row' is the track or chapter to start from; 'tag' is the search tag shown on the right (album, book, show)
    // Not private: the fullscreen view lists them too. AlbumView is private, so it reads name, cover and icon
    // through the three small methods below instead of view().
    record RecentRow(AlbumView view, int row, boolean chapters, String tag) {
        Component name() {
            return view.name();
        }

        @Nullable
        Path cover() {
            return view.cover();
        }

        @Nullable
        ItemStack icon() {
            return view.icon();
        }
    }
    private final List<RecentRow> recentRows =new ArrayList<>();
    private int recentSeen = -1;    // RecentlyPlayed.generation() when the rows were built
    private boolean cameFromRecent; // the list was opened from Recently played:Menu goes back there
    private int recentSelected;

    // ---- Playlists (B31): the player's own lists of songs from SongPlaylists ----
    // 'view' holds the library's own Track objects (same play action and FileItem as in the album), so a playlist
    // plays exactly like an album; 'stored' is, for every shown row, the song's index in the saved list (a song whose
    // file is missing is not shown but stays saved). Not private: the fullscreen view lists them too.
    record PlaylistRow(String name, AlbumView view, List<Integer> stored) {
        @Nullable
        Path cover() {
            return view.cover();
        }

        int size() {
            return view.tracks().size();
        }

        // a song's name, album and file, for the fullscreen view's song list (Track is private)
        Component songName(int row) {
            return view.tracks().get(row).name();
        }

        Component songAlbum(int row) {
            DockControl.FileItem item = view.tracks().get(row).item();
            return item == null ? Component.empty() : item.album();
        }

        @Nullable
        Path song(int row) {
            DockControl.FileItem item = view.tracks().get(row).item();
            return item == null ? null : item.file();
        }
    }
    private final List<PlaylistRow> playlistRows = new ArrayList<>();
    private final Map<String, Track> songsById = new HashMap<>(); // every song of the lists, by SongPlaylists.idOf
    private int playlistsSeen = -1; // SongPlaylists.generation() when the rows were built

    // ---- The right-click menu (ACTIONS) and the name page (NAME) ----
    // A row of the ACTIONS page and what choosing it does
    private record Action(Component label, Runnable run) {}
    private List<Action> actions = List.of();
    private Component actionsTitle = Component.empty();
    // where ACTIONS and NAME go back to: the page, its highlighted row and its scroll position when they were opened
    private Page backPage = Page.MENU;
    private int backSelected;
    private int backScroll;
    private String nameText = "";             // the name typed on the NAME page
    private Component nameButton = Component.empty(); // the NAME page's only row: "Create" or "Save"
    @Nullable
    private Component nameError;              // why the name was refused; shown in that row until the next key
    // what the NAME page does with the name: null when it worked, else the reason shown in the row
    private Function<String, Component> nameDone = name -> null;
    // a short message in the header ("Added to Road trip") until 'flashUntil'
    private Component flashText = Component.empty();
    private long flashUntil;
    private long flashStart;
    private static final long FLASH_MS = 3000;
    private static final long FLASH_END_MS = 1000; // a message too long for the header slides once, then stays this long at its end

    // ---- Radio (B20): the stations from RadioStations, read when the fullscreen view's Radio panel opens ----
    private List<RadioStation> stations = List.of();
    private List<Runnable> stationActions = List.of(); // what Next/Previous step through while a station plays here

    private final boolean nasEnabled = LocalMusic.hasNasFolders();
    private boolean inNas; // the MENU page shows the NAS submenu (Music, Audiobooks, Podcasts from the extra folders)

    private List<AlbumView> shownAlbums() {
        return albumSection == AlbumSection.NAS ? nas : albums;
    }

    // the menu entries in the order they are shown
    private List<Integer> menuIds() {
        if (inNas) {
            List<Integer> ids = new ArrayList<>();
            if (LocalMusic.hasNasFolders(LocalMusic.Section.MUSIC)) ids.add(NAS_MUSIC);
            if (LocalMusic.hasNasFolders(LocalMusic.Section.AUDIOBOOKS)) ids.add(NAS_BOOKS);
            if (LocalMusic.hasNasFolders(LocalMusic.Section.PODCASTS)) ids.add(NAS_PODCASTS);
            return ids;
        }
        return nasEnabled ? List.of(MENU_MUSIC, MENU_NAS, MENU_BOOKS, MENU_PODCASTS, MENU_RECENT, MENU_PLAYLISTS,
                MENU_SETTINGS, MENU_MANUAL)
                : List.of(MENU_MUSIC, MENU_BOOKS, MENU_PODCASTS, MENU_RECENT, MENU_PLAYLISTS, MENU_SETTINGS, MENU_MANUAL);
    }

    private int menuRowOf(int id) {
        return Math.max(0, menuIds().indexOf(id));
    }
    private final List<AlbumView> books = new ArrayList<>();
    private final List<AlbumView> podcasts = new ArrayList<>();
    private final List<AlbumView> nasBooks = new ArrayList<>();
    private final List<AlbumView> nasPodcasts = new ArrayList<>();

    // The BOOKS and CHAPTERS pages show either the audiobooks or the podcasts
    private enum BookSection { AUDIOBOOKS, PODCASTS, NAS_AUDIOBOOKS, NAS_PODCASTS }
    private BookSection bookSection = BookSection.AUDIOBOOKS;

    private List<AlbumView> shownBooks() {
        return switch (bookSection) {
            case PODCASTS -> podcasts;
            case NAS_AUDIOBOOKS -> nasBooks;
            case NAS_PODCASTS -> nasPodcasts;
            case AUDIOBOOKS -> books;
        };
    }

    private boolean isPodcastSection() {
        return bookSection == BookSection.PODCASTS || bookSection == BookSection.NAS_PODCASTS;
    }

    private boolean isNasBookSection() {
        return bookSection == BookSection.NAS_AUDIOBOOKS || bookSection == BookSection.NAS_PODCASTS;
    }
    @Nullable
    private AlbumView open;   // the album shown on the TRACKS page, or the book on the CHAPTERS page
    private int openedIndex;  // which album we opened, so Menu can jump back to it
    private int selected;     // the highlighted row in the current list
    private int scroll;       // index of the first row that is visible

    // The album whose list was last started from this screen, with the list handed to the player.
    // Lets the highlight follow the song when it changes (Next, Previous, autoplay, shuffle).
    @Nullable
    private AlbumView playedAlbum;
    @Nullable
    private List<Runnable> playedActions;
    private int lastPlayingSeen = -1;

    // Holding the left or right side of the wheel skips within the song; a quick click changes track
    private enum Hold { NONE, PREVIOUS, NEXT }
    private static final long HOLD_START_MS = 400;  // how long before skipping begins
    private static final long HOLD_STEP_MS = 400;   // time between skips while held
    private static final double HOLD_SKIP_SECONDS = 10;
    private Hold hold = Hold.NONE;
    private long holdStart;
    private long holdLastStep;
    private boolean holdSkipped;

    private long animStart;
    private boolean closing;
    private float closeFrom;

    private final List<ItemStack> discs;
    @Nullable
    private final UUID ipodId;
    private LibraryCache.Snapshot shown = LibraryCache.get(); // the scan the lists were built from

    public IpodScreen(List<ItemStack> discs, @Nullable GlobalPos dock, boolean dockOwner,
                      IpodColor color, IpodColor wheelColor, IpodColor buttonColor, @Nullable UUID ipod) {
        super(Component.translatable("screen.icraft_music.ipod"));
        this.color = color;
        this.wheelColor = wheelColor;
        this.buttonColor = buttonColor;
        this.dock = dock;
        this.dockOwner = dockOwner;
        this.discs = discs;
        this.ipodId = ipod;
        buildLists(shown);

        animStart = Util.getMillis();
    }

    // (Re)builds the album, book and podcast lists from a library scan
    private void buildLists(LibraryCache.Snapshot snapshot) {
        UUID ipod = ipodId;
        albums.clear();
        nas.clear();
        books.clear();
        podcasts.clear();
        nasBooks.clear();
        nasPodcasts.clear();
        if (!discs.isEmpty()) {
            List<Track> tracks = new ArrayList<>();
            for (ItemStack disc : discs) {
                tracks.add(new Track(discName(disc), () -> IpodPlayer.play(disc, ipod)));
            }
            albums.add(new AlbumView(Component.translatable("screen.icraft_music.ipod.discs"),
                    null, new ItemStack(Items.MUSIC_DISC_CAT), tracks, 0,
                    discs.size() + "/" + net.foxglove.icraft.item.IpodItem.MAX_DISCS));
        }

        for (LocalMusic.Album album : snapshot.albums()) {
            List<Track> tracks = new ArrayList<>();
            for (Path file : album.files()) {
                tracks.add(new Track(Component.literal(LocalMusic.displayName(file)),
                        () -> IpodPlayer.playFile(file, ipod),
                        null, // songs show no saved time and are not resumed
                        new DockControl.FileItem(file, Component.literal(LocalMusic.displayName(file)), album.name(),
                                album.cover(), 0, -1, null, LocalMusic.key(file), null)));
            }
            albums.add(new AlbumView(album.name(), album.cover(), null, tracks));
        }

        for (LocalMusic.Album album : snapshot.nas()) {
            List<Track> tracks = new ArrayList<>();
            for (Path file : album.files()) {
                // NAS songs can be shared at a dock like local ones (read-only; nothing is written into the share)
                tracks.add(new Track(Component.literal(LocalMusic.displayName(file)),
                        () -> IpodPlayer.playFile(file, ipod),
                        null,
                        new DockControl.FileItem(file, Component.literal(LocalMusic.displayName(file)), album.name(),
                                album.cover(), 0, -1, null, LocalMusic.key(file), null)));
            }
            nas.add(new AlbumView(album.name(), album.cover(), null, tracks));
        }

        buildBooks(snapshot.books(), books, ipod);
        buildBooks(snapshot.podcasts(), podcasts, ipod);
        buildBooks(snapshot.nasBooks(), nasBooks, ipod);
        buildBooks(snapshot.nasPodcasts(), nasPodcasts, ipod);
        buildSearchIndex();
        buildRecent();
        songsById.clear();
        for (List<AlbumView> list : List.of(albums, nas)) {
            for (AlbumView view : list) {
                for (Track track : view.tracks()) {
                    if (track.item() != null) songsById.putIfAbsent(SongPlaylists.idOf(track.item().file()), track);
                }
            }
        }
        buildPlaylists();
    }

    // Turns the saved playlists into rows: each song found in the lists above becomes a row, a missing one is skipped
    private void buildPlaylists() {
        playlistsSeen = SongPlaylists.generation();
        playlistRows.clear();
        for (SongPlaylists.Playlist playlist : SongPlaylists.all()) {
            List<Track> tracks = new ArrayList<>();
            List<Integer> stored = new ArrayList<>();
            Path cover = null;
            for (int i = 0; i < playlist.songs().size(); i++) {
                Track track = songsById.get(playlist.songs().get(i));
                if (track == null) continue;
                tracks.add(track);
                stored.add(i);
                if (cover == null && track.item() != null) cover = track.item().cover();
            }
            playlistRows.add(new PlaylistRow(playlist.name(),
                    new AlbumView(Component.literal(playlist.name()), cover, null, tracks, 0, String.valueOf(tracks.size())),
                    List.copyOf(stored)));
        }
    }

    // The name of the playlist this list is, or null for an album, book or show
    @Nullable
    private String playlistNameOf(@Nullable AlbumView view) {
        if (view == null) return null;
        for (PlaylistRow row : playlistRows) {
            if (row.view() == view) return row.name();
        }
        return null;
    }

    @Nullable
    private PlaylistRow playlistRow(String name) {
        for (PlaylistRow row : playlistRows) {
            if (row.name().equalsIgnoreCase(name)) return row;
        }
        return null;
    }

    private int playlistIndex(String name) {
        for (int i = 0; i < playlistRows.size(); i++) {
            if (playlistRows.get(i).name().equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    /**
     * The playlists changed (here, or in the fullscreen view): build the rows again and point the open list and the
     * played list at their new rows. {@code renamedFrom}/{@code renamedTo} follow a playlist that was just renamed.
     * The played list keeps following the song only if its songs are still the same, in the same order (the queue
     * that plays is the old one).
     */
    private void refreshPlaylists(@Nullable String renamedFrom, @Nullable String renamedTo) {
        String openList = playlistNameOf(open);
        String playedList = playlistNameOf(playedAlbum);
        AlbumView oldPlayed = playedAlbum;
        buildPlaylists();
        if (renamedFrom != null && renamedTo != null) {
            if (renamedFrom.equalsIgnoreCase(openList)) openList = renamedTo;
            if (renamedFrom.equalsIgnoreCase(playedList)) playedList = renamedTo;
        }
        if (playedList != null) {
            PlaylistRow again = playlistRow(playedList);
            playedAlbum = again != null && oldPlayed != null && again.view().tracks().equals(oldPlayed.tracks())
                    ? again.view() : null;
        }
        if (openList != null) {
            PlaylistRow again = playlistRow(openList);
            if (again != null) {
                open = again.view();
            } else { // deleted: back to the playlists
                open = null;
                if (page == Page.TRACKS) goTo(Page.PLAYLISTS, 0);
                if ((page == Page.ACTIONS || page == Page.NAME) && backPage == Page.TRACKS) {
                    backPage = Page.PLAYLISTS;
                    backSelected = 0;
                    backScroll = 0;
                }
            }
        }
    }

    // Turns the saved Recently played entries into rows. An entry whose file is still in the library continues
    // from that track; one whose file is gone but whose folder is still there starts the list from its top;
    // one that is not found at all (deleted, or a NAS that is offline) is not shown, but stays in the file.
    private void buildRecent() {
        recentSeen = RecentlyPlayed.generation();
        recentRows.clear();
        // one pass over every file in the lists: "file + key" and "folder" -> where it is shown
        Map<String, RecentRow> byItem = new HashMap<>();
        Map<String, RecentRow> byFolder = new HashMap<>();
        List<List<AlbumView>> lists = List.of(albums, nas, books, nasBooks, podcasts, nasPodcasts);
        String[] tags = {"album", "album", "book", "book", "show", "show"};
        for (int l = 0; l < lists.size(); l++) {
            boolean chapters = l >= 2;
            for (AlbumView view : lists.get(l)) {
                for (int i = 0; i < view.tracks().size(); i++) {
                    DockControl.FileItem item = view.tracks().get(i).item();
                    if (item == null) continue; // a music disc: never in the list
                    Path file = item.file().toAbsolutePath();
                    byItem.putIfAbsent(file + "\n" + item.progressKey(), new RecentRow(view, i, chapters, tags[l]));
                    if (file.getParent() != null) {
                        byFolder.putIfAbsent(file.getParent().toString(),
                                new RecentRow(view, chapters ? view.startRow() : 0, chapters, tags[l]));
                    }
                }
            }
        }
        for (RecentlyPlayed.Entry entry : RecentlyPlayed.entries()) {
            RecentRow row = byItem.get(entry.file() + "\n" + entry.key());
            if (row == null) row = byFolder.get(entry.folder());
            if (row == null) continue;
            RecentRow found = row;
            // two folders can make one list (loose files in ipod/music and in the old ipod_music are both Singles)
            if (recentRows.stream().noneMatch(r -> r.view() == found.view())) recentRows.add(found);
        }
    }

    // The chapter a book or show goes on with now (finishing a chapter moves the book on), else the given row
    private static int bookResumeRow(AlbumView book, int fallback) {
        DockControl.FileItem first = book.tracks().isEmpty() ? null : book.tracks().getFirst().item();
        String last = first == null || first.progressBook() == null ? null : AudiobookProgress.lastChapter(first.progressBook());
        for (int i = 0; i < book.tracks().size(); i++) {
            DockControl.FileItem item = book.tracks().get(i).item();
            if (item != null && item.progressKey().equals(last)) return i;
        }
        return fallback;
    }

    // Lower case, no accents, only letters and digits separated by single spaces ("AVĪCI" -> "avici", "AC+DC" -> "ac dc")
    private static String normalize(String text) {
        String s = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return s.toLowerCase(Locale.ROOT).replace("ß", "ss").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private void buildSearchIndex() {
        searchIndex.clear();
        for (AlbumView view : albums) indexList(view, view.icon() != null ? "disc" : "album", view.icon() != null ? "disc" : "song", false);
        for (AlbumView view : nas) indexList(view, "album", "song", false);
        for (AlbumView view : books) indexList(view, "book", "chapter", true);
        for (AlbumView view : nasBooks) indexList(view, "book", "chapter", true);
        for (AlbumView view : podcasts) indexList(view, "show", "episode", true);
        for (AlbumView view : nasPodcasts) indexList(view, "show", "episode", true);
        updateResults();
    }

    private void indexList(AlbumView view, String albumTag, String trackTag, boolean chapters) {
        String album = view.name().getString();
        searchIndex.add(new SearchEntry(view, -1, chapters, album, normalize(album), normalize(album).replace(" ", ""), albumTag));
        for (int i = 0; i < view.tracks().size(); i++) {
            String track = view.tracks().get(i).name().getString();
            String label = album + " - " + track;
            String text = normalize(label);
            searchIndex.add(new SearchEntry(view, i, chapters, label, text, text.replace(" ", ""), trackTag));
        }
    }

    private void updateResults() {
        results = searchFor(searchQuery);
    }

    // Finds the entries that contain every typed word (best: every word starts a word); albums before tracks.
    // Also used by the fullscreen view's search bar (same package).
    List<SearchEntry> searchFor(String query) {
        String q = normalize(query);
        if (q.isEmpty()) return List.of();
        String[] words = q.split(" ");
        String compactQuery = q.replace(" ", "");
        List<SearchEntry> prefix = new ArrayList<>();
        List<SearchEntry> contains = new ArrayList<>();
        for (SearchEntry e : searchIndex) {
            String padded = " " + e.text();
            boolean allPrefix = true, allContain = true;
            for (String w : words) {
                if (!padded.contains(" " + w)) allPrefix = false;
                if (!e.text().contains(w)) allContain = false;
            }
            if (allPrefix) prefix.add(e);
            else if (allContain || e.compact().contains(compactQuery)) contains.add(e);
        }
        List<SearchEntry> all = new ArrayList<>(prefix.size() + contains.size());
        for (List<SearchEntry> group : List.of(prefix, contains)) {
            for (SearchEntry e : group) if (e.row() < 0) all.add(e);
            for (SearchEntry e : group) if (e.row() >= 0) all.add(e);
        }
        return all.size() > SEARCH_MAX_RESULTS ? new ArrayList<>(all.subList(0, SEARCH_MAX_RESULTS)) : all;
    }

    // The fullscreen view's search: plays the result. An album, book or show plays from its start (a book from its
    // resume row); a track or chapter plays from its row. The iPod is left on that list, so going back shows it.
    void playSearchResult(SearchEntry entry) {
        cameFromSearch = false;
        cameFromRecent = false;
        open = entry.view();
        goTo(entry.chapters() ? Page.CHAPTERS : Page.TRACKS,
                entry.row() >= 0 ? entry.row() : entry.chapters() ? open.startRow() : 0);
        playFromOpen();
    }

    // The Recently played rows, for the fullscreen view. This screen's tick() does not run while the fullscreen
    // view is open, so the rows are rebuilt here if something new started since.
    List<RecentRow> recentList() {
        if (RecentlyPlayed.generation() != recentSeen) buildRecent();
        return recentRows;
    }

    // Opens a Recently played row's album, book or show and plays from where it was left (a book from the chapter
    // it goes on with now). Used by the Recently played page and the fullscreen view; the iPod is left on that list.
    void playRecent(RecentRow recent) {
        cameFromSearch = false;
        cameFromRecent = false;
        open = recent.view();
        goTo(recent.chapters() ? Page.CHAPTERS : Page.TRACKS, recent.chapters() ? bookResumeRow(open, recent.row()) : recent.row());
        playFromOpen();
    }

    // ---- Playlists for the fullscreen view (B31). This screen's tick() does not run while it is open, so the rows
    // are rebuilt here if a playlist changed since. ----
    List<PlaylistRow> playlistList() {
        if (SongPlaylists.generation() != playlistsSeen) refreshPlaylists(null, null);
        return playlistRows;
    }

    // The name of the playlist that plays now (started from this iPod: in the ears, at its dock, or as a shared list),
    // or null
    @Nullable
    String playingPlaylist() {
        String name = playlistNameOf(playedAlbum);
        if (name == null) return null;
        boolean playing = playedActions != null ? IpodPlayer.isQueue(playedActions) : DockControl.isFilesActive();
        return playing ? name : null;
    }

    // Opens a playlist on the iPod and plays it from one of its songs ('index' = the shown row)
    void playPlaylistFrom(PlaylistRow row, int index) {
        AlbumView view = playlistViewOf(row.name());
        if (view == null || index < 0 || index >= view.tracks().size()) return;
        cameFromSearch = false;
        cameFromRecent = false;
        open = view;
        openedIndex = Math.max(0, playlistIndex(row.name()));
        goTo(Page.TRACKS, index);
        playFromOpen();
    }

    // The song of a search result, or null for an album, book, show, chapter or disc (only songs go into playlists)
    @Nullable
    static Path songOf(SearchEntry entry) {
        if (entry.chapters() || entry.row() < 0) return null;
        DockControl.FileItem item = entry.view().tracks().get(entry.row()).item();
        return item == null ? null : item.file();
    }

    // Adds a song (from the search results or a playlist) to a playlist; returns what to show ("Added to ...")
    Component addSongTo(Path song, String playlist) {
        return addSong(playlist, song);
    }

    // What a name typed in the fullscreen view did: what to show, and whether it worked (if not, the name box
    // stays open with the reason)
    record NameResult(Component message, boolean ok) {}

    // Makes a new playlist with a song in it
    NameResult createPlaylistWith(Path song, String name) {
        Component problem = nameProblem(name, null);
        if (problem != null) return new NameResult(problem, false);
        if (!SongPlaylists.create(name)) {
            return new NameResult(Component.translatable("screen.icraft_music.ipod.playlist.too_many"), false);
        }
        return new NameResult(addSong(SongPlaylists.cleanName(name), song), true);
    }

    // ---- Editing a playlist from the fullscreen view (B31): the same steps as the ACTIONS page ----

    NameResult renamePlaylist(String playlist, String name) {
        Component problem = nameProblem(name, playlist);
        if (problem != null) return new NameResult(problem, false);
        String clean = SongPlaylists.cleanName(name);
        if (!SongPlaylists.rename(playlist, clean)) {
            return new NameResult(Component.translatable("screen.icraft_music.ipod.playlist.gone", playlist), false);
        }
        refreshPlaylists(playlist, clean);
        return new NameResult(Component.empty(), true);
    }

    Component deletePlaylist(String playlist) {
        SongPlaylists.delete(playlist);
        refreshPlaylists(null, null);
        return Component.translatable("screen.icraft_music.ipod.playlist.deleted", playlist);
    }

    // Moves the song on shown row 'row' one row up (-1) or down (+1), past the shown neighbour (a hidden missing
    // song does not swallow the move)
    void moveSong(String playlist, int row, int step) {
        PlaylistRow list = playlistRow(playlist);
        int other = row + step;
        if (list == null || row < 0 || other < 0 || row >= list.size() || other >= list.size()) return;
        SongPlaylists.swap(playlist, list.stored().get(row), list.stored().get(other));
        refreshPlaylists(null, null);
    }

    void removeSong(String playlist, int row) {
        PlaylistRow list = playlistRow(playlist);
        if (list == null || row < 0 || row >= list.size()) return;
        SongPlaylists.remove(playlist, list.stored().get(row));
        refreshPlaylists(null, null);
    }

    // The fullscreen view's Radio panel opens (IpodFullscreenScreen): read the stations again (the folder and the
    // config may have changed). The list stays here because playStation needs this iPod and its dock.
    List<RadioStation> radioStations() {
        RadioStations.refresh();
        stations = RadioStations.all();
        List<Runnable> actions = new ArrayList<>();
        UUID ipod = ipodId;
        for (RadioStation station : stations) {
            actions.add(() -> IpodPlayer.playRadio(station, ipod));
        }
        stationActions = actions;
        return stations;
    }

    // A station was picked (a row of radioStations()). At the player's own dock (when the server allows it)
    // everybody near it hears it; otherwise it plays for this player only: in the ears, or on their dock's speakers
    void playStation(int index) {
        if (index < 0 || index >= stations.size()) return;
        if (dock != null && dockOwner && DockControl.canPlayRadio()) {
            DockControl.playRadio(dock, stations.get(index));
            return;
        }
        IpodPlayer.setQueueDock(dockOwner ? dock : null);
        IpodPlayer.playQueue(stationActions, index, true); // in order: shuffle and repeat do not apply to stations
    }

    // An app in the fullscreen view's Computer panel (B21): this iPod controls it from now on (Computer mode on, the
    // iPod's own music stops)
    void pickComputerApp(MediaApp app) {
        ComputerRemote.activate(ipodId, app.id(), dockOwner ? dock : null); // at the player's own dock, others see it
    }

    // What the empty Computer panel says
    static String computerEmptyKey() {
        return switch (ComputerRemote.state()) {
            case LOOKING -> "screen.icraft_music.computer.looking";
            case UNSUPPORTED -> "screen.icraft_music.computer.unsupported";
            case UNAVAILABLE -> "screen.icraft_music.computer.unavailable";
            // inside a Flatpak launcher (e.g. Prism from Flathub) the sandbox hides the music apps
            case READY -> ComputerRemote.flatpakId() != null ? "screen.icraft_music.computer.flatpak"
                    : "screen.icraft_music.computer.none";
        };
    }

    // Once per game start: in a Flatpak with no app found, the chat gets the command that lets the launcher see the
    // music apps (a click copies it), since it is too long for the iPod's small display
    private static boolean flatpakHintSent;

    static void sendFlatpakHint() {
        String id = ComputerRemote.flatpakId();
        Minecraft mc = Minecraft.getInstance();
        if (flatpakHintSent || id == null || mc.player == null) return;
        flatpakHintSent = true;
        // the quotes keep zsh from reading * as a file pattern; bash accepts them too
        String command = "flatpak override --user --talk-name='org.mpris.MediaPlayer2.*' " + id;
        Component line = Component.literal(command).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Component.translatable("chat.icraft_music.flatpak.copy"))));
        mc.player.displayClientMessage(Component.translatable("chat.icraft_music.flatpak.intro"), false);
        mc.player.displayClientMessage(line, false);
        mc.player.displayClientMessage(Component.translatable("chat.icraft_music.flatpak.restart"), false);
    }

    private void searchChanged() {
        updateResults();
        selected = 0;
        scroll = 0;
    }

    // The header's search icon (B33): opens the search page and remembers this page for the way back
    private void openSearch() {
        if (page == Page.ACTIONS || page == Page.NAME) back(); // a right-click menu is closed first
        if (page == Page.SEARCH) return;
        if ((page == Page.TRACKS || page == Page.CHAPTERS) && cameFromSearch) {
            menu(); // a list opened from a result: back to those results, which already know where to return
            return;
        }
        searchReturn = new SearchReturn(page, selected, open, openedIndex, cameFromRecent, inNas, albumSection,
                bookSection, playlistNameOf(open));
        goTo(Page.SEARCH, 0);
    }

    // Menu on the search page: back to the page the search was opened from, or the main menu
    private void closeSearch() {
        SearchReturn back = searchReturn;
        searchReturn = null;
        cameFromSearch = false;
        if (back == null) {
            goTo(Page.MENU, 0);
            return;
        }
        inNas = back.inNas();
        albumSection = back.albumSection();
        bookSection = back.bookSection();
        openedIndex = back.openedIndex();
        cameFromRecent = back.cameFromRecent();
        open = back.open();
        if (back.page() == Page.TRACKS || back.page() == Page.CHAPTERS) {
            // a library scan may have rebuilt the lists meanwhile: then look the album (or playlist) up again by its name
            AlbumView again = open != null && isListed(open) ? open
                    : back.openPlaylist() != null ? playlistViewOf(back.openPlaylist())
                    : open != null ? findByName(open.name()) : null;
            if (again == null) {
                open = null;
                inNas = false;
                cameFromRecent = false;
                if (back.openPlaylist() != null) {
                    goTo(Page.PLAYLISTS, 0);
                } else {
                    goTo(Page.MENU, 0);
                }
                return;
            }
            open = again;
        }
        goTo(back.page(), back.selected());
    }

    // whether this album, book, show or playlist is still one of the current lists' (and not left over from an older
    // scan)
    private boolean isListed(AlbumView view) {
        for (List<AlbumView> list : List.of(albums, nas, books, podcasts, nasBooks, nasPodcasts)) {
            for (AlbumView shown : list) {
                if (shown == view) return true;
            }
        }
        return playlistNameOf(view) != null;
    }

    @Nullable
    private AlbumView playlistViewOf(String name) {
        PlaylistRow row = playlistRow(name);
        return row == null ? null : row.view();
    }


    // Turns books (or podcast shows) into list entries whose rows play a chapter (or episode)
    private static void buildBooks(List<LocalMusic.Book> library, List<AlbumView> into, @Nullable UUID ipod) {
        for (LocalMusic.Book book : library) {
            List<Track> chapters = new ArrayList<>();
            List<LocalMusic.Chapter> list = book.chapters();
            String last = AudiobookProgress.lastChapter(book.key());
            int startRow = 0;
            for (int i = 0; i < list.size(); i++) {
                LocalMusic.Chapter chapter = list.get(i);
                String nextKey = i + 1 < list.size() ? list.get(i + 1).key() : null;
                double saved = AudiobookProgress.get(book.key(), chapter.key());
                chapters.add(new Track(chapter.title(),
                        () -> IpodPlayer.playChapter(chapter, book.key(), nextKey, ipod),
                        saved >= 1 ? formatTime(saved) : null,
                        new DockControl.FileItem(chapter.file(), chapter.title(), book.name(), book.cover(),
                                chapter.startSeconds(), chapter.endSeconds(), book.key(), chapter.key(), nextKey)));
                if (chapter.key().equals(last)) startRow = i;
            }
            into.add(new AlbumView(book.name(), book.cover(), null, chapters, startRow));
        }
    }

    private static String formatTime(double seconds) {
        int total = (int) seconds;
        int h = total / 3600, m = (total / 60) % 60, sec = total % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    private static Component discName(ItemStack disc) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            return JukeboxSong.fromStack(mc.level.registryAccess(), disc)
                    .map(holder -> holder.value().description())
                    .orElse(disc.getHoverName());
        }
        return disc.getHoverName();
    }

    // =====================================================================
    // Animation
    // =====================================================================

    // 0 = the iPod is off the bottom of the screen, 1 = it is in place
    private float progress() {
        float t = Mth.clamp((Util.getMillis() - animStart) / (float) ANIM_MS, 0.0F, 1.0F);
        if (closing) {
            return closeFrom * (1.0F - t * t * t);   // speeds up as it leaves
        }
        float inv = 1.0F - t;
        return 1.0F - inv * inv * inv;               // slows down as it arrives
    }

    // True once the iPod has arrived: only then do we accept clicks
    private boolean settled() {
        return !closing && progress() >= 1.0F;
    }

    // Shrinks the iPod if the window is too small to show it fully
    private float fitScale() {
        return Math.min(1.0F, (this.height - 16) / (float) BODY_H);
    }

    // Esc (and anything else that closes the screen) starts the closing animation instead
    @Override
    public void onClose() {
        if (closing) return;
        closeFrom = progress();
        closing = true;
        animStart = Util.getMillis();
    }

    // A newer library scan finished: rebuild the lists if something changed, keeping the open album where possible
    private void refreshLibrary() {
        LibraryCache.Snapshot latest = LibraryCache.get();
        if (latest.generation() == shown.generation()) return;
        boolean changed = !latest.sameContentAs(shown);
        shown = latest;
        if (!changed) return;
        if (page == Page.ACTIONS || page == Page.NAME) back(); // its rows may point at rows that moved

        Component openName = open != null ? open.name() : null;
        Component playedName = playedAlbum != null ? playedAlbum.name() : null;
        String openList = playlistNameOf(open); // a playlist is found again by its name, never as an album
        String playedList = playlistNameOf(playedAlbum);
        buildLists(latest);
        playedAlbum = playedName == null ? null : playedList != null ? playlistViewOf(playedList) : findByName(playedName);
        if (page == Page.TRACKS || page == Page.CHAPTERS) {
            AlbumView again = openName == null ? null : openList != null ? playlistViewOf(openList) : findByName(openName);
            if (again != null) {
                open = again;
            } else {
                open = null;
                inNas = false;
                cameFromSearch = false;
                cameFromRecent =false;
                goTo(openList != null ? Page.PLAYLISTS : Page.MENU, 0);
            }
        }
        selected = Mth.clamp(selected, 0, Math.max(0, listSize() - 1));
    }

    @Nullable
    private AlbumView findByName(Component name) {
        for (List<AlbumView> list : List.of(albums, nas, books, podcasts, nasBooks, nasPodcasts)) {
            for (AlbumView view : list) {
                if (view.name().getString().equals(name.getString())) return view;
            }
        }
        return null;
    }

    @Override
    public void tick() {
        refreshLibrary();
        if (RecentlyPlayed.generation() != recentSeen) buildRecent(); // something new started:its album moves up
        if (SongPlaylists.generation() != playlistsSeen) { // changed in the fullscreen view
            if (page == Page.ACTIONS || page == Page.NAME) back(); // its rows may point at rows that moved
            refreshPlaylists(null, null);
        }
        // A single click on the middle button has waited long enough: no second click came, so do it now
        if (pendingActivateAt >= 0 && Util.getMillis() >= pendingActivateAt) {
            pendingActivateAt = -1;
            activate();
        }

        // The song changed by itself or through Next/Previous: move the highlight to it
        // the dock plays the discs: the highlight follows the disc it is on
        if (page == Page.TRACKS && dock != null && open != null && open.icon() != null && DockControl.isActive()) {
            int disc = DockControl.currentDisc();
            if (disc >= 0 && disc != lastPlayingSeen) {
                lastPlayingSeen = disc;
                selected = disc;
            }
        } else if ((page == Page.TRACKS || page == Page.CHAPTERS) && open == playedAlbum && DockControl.isFilesActive()) {
            int shown = DockControl.currentIndexInAlbum(); // the dock plays the shared list: follow it
            if (shown >= 0 && shown != lastPlayingSeen) {
                lastPlayingSeen = shown;
                selected = shown;
            }
        } else if ((page == Page.TRACKS || page == Page.CHAPTERS) && open == playedAlbum && playedActions != null
                && IpodPlayer.isQueue(playedActions)) {
            int playing = IpodPlayer.playingQueueIndex();
            if (playing >= 0 && playing != lastPlayingSeen) {
                lastPlayingSeen = playing;
                selected = playing; // keepSelectionVisible scrolls it into view when drawing
            }
        }

        // Left or right held down: skip ahead or back within the song
        if (hold != Hold.NONE && IpodPlayer.canSkipSeconds()) {
            long now = Util.getMillis();
            if (now - holdStart >= HOLD_START_MS && now - holdLastStep >= HOLD_STEP_MS) {
                holdLastStep = now;
                holdSkipped = true; // also when paused: a hold never changes track
                IpodPlayer.skipSeconds(hold == Hold.NEXT ? HOLD_SKIP_SECONDS : -HOLD_SKIP_SECONDS);
            }
        }

        if (closing && progress() <= 0.0F) {
            super.onClose(); // the animation has finished, so really close the screen
        }
    }

    // =====================================================================
    // Drawing
    // =====================================================================

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // No blur, so the world stays visible. Just a light dim that fades in as the iPod arrives.
        int alpha = (int) (progress() * 90);
        g.fill(0, 0, this.width, this.height, alpha << 24);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g, mouseX, mouseY, partialTick);

        float p = progress();
        float fit = fitScale();
        float scale = fit * (0.85F + 0.15F * p);                               // grows as it arrives
        float slide = (1.0F - p) * (this.height * 0.5F + BODY_H * 0.5F * fit); // starts below the screen

        // Everything between pushPose and popPose is drawn in "iPod coordinates":
        // (0, 0) is the iPod's top-left corner, and the whole animation is applied to it at once.
        g.pose().pushPose();
        g.pose().translate(this.width / 2.0F, this.height / 2.0F + slide, 0.0F);
        g.pose().mulPose(Axis.ZP.rotationDegrees((1.0F - p) * -8.0F));          // tilts as if picked up
        g.pose().scale(scale, scale, 1.0F);
        g.pose().translate(-BODY_W / 2.0F, -BODY_H / 2.0F, 0.0F);

        // 1) the iPod's 3D model; it turns into place as it arrives, and the display is drawn in the same turn, so
        // it stays on the model's screen
        g.pose().translate(BODY_W / 2.0F, BODY_H / 2.0F, MODEL_Z);
        g.pose().scale(1.0F, 1.0F, scale); // the scale above left z alone; a turn needs the same scale on all axes
        g.pose().mulPose(Axis.YP.rotationDegrees((1.0F - p) * TURN_DEGREES));
        if (modelStack == null) modelStack = IpodModelView.stack(color, wheelColor, buttonColor);
        IpodModelView.draw(g, modelStack, MODEL_UNIT);
        g.pose().translate(-BODY_W / 2.0F, -BODY_H / 2.0F, DISPLAY_Z);

        // 2) the contents of the display. The model's render type switched the depth test off when it finished;
        // the display needs it on, so the frontplate (in front) hides the wallpaper's extra edge (see drawDisplay)
        RenderSystem.enableDepthTest();
        drawDisplay(g);
        RenderSystem.disableDepthTest(); // back as the model left it

        g.pose().popPose();

        // 3) a hint while the mouse is over the top of the iPod: double-click there for the fullscreen view
        if (settled() && onTop(localX(mouseX), localY(mouseY))) {
            g.renderTooltip(this.font, Component.translatable("screen.icraft_music.fullscreen.hint"), mouseX, mouseY);
        }
    }

    private void drawDisplay(GuiGraphics g) {
        int left = DISPLAY_X + PAD;
        int right = DISPLAY_X + DISPLAY_W - PAD;
        int count = listSize();
        keepSelectionVisible();

        // Your own picture over the whole screen (B22), under everything else on it. It is drawn where the glass
        // would be, one pixel larger all round: the frontplate in front hides that edge, and no line of the model's
        // screen can show past the picture's edge
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, GLASS_Z - DISPLAY_Z);
        wallpaperShown = IpodSettings.wallpaper()
                && Wallpaper.draw(g, DISPLAY_X - 1, DISPLAY_Y - 1, DISPLAY_W + 2, DISPLAY_H + 2, 0x90);
        g.pose().popPose();
        if (wallpaperShown) {
            int r = DISPLAY_X + DISPLAY_W;
            // the picture goes on behind the header; a thin line in the iPod's colour marks where the header ends
            g.fill(DISPLAY_X, LIST_Y - 1, r, LIST_Y, IpodFullscreenScreen.readableAccent(color.tint()));
        }
        int headerText = headerTextColor();

        // Header: dark text on the light blue strip, plus a play/pause symbol
        Component title = switch (page) {
            case MENU -> Component.translatable(inNas ? "screen.icraft_music.ipod.nas" : "screen.icraft_music.ipod.menu");
            case ALBUMS -> Component.translatable(albumSection == AlbumSection.NAS
                    ? "screen.icraft_music.ipod.nas" : "screen.icraft_music.ipod.albums");
            case BOOKS -> Component.translatable(isPodcastSection()
                    ? "screen.icraft_music.ipod.podcast_list" : "screen.icraft_music.ipod.books");
            case SETTINGS -> Component.translatable("screen.icraft_music.ipod.settings");
            case CONFIRM_RESET -> Component.translatable("screen.icraft_music.ipod.reset_title");
            case RECENT -> Component.translatable("screen.icraft_music.ipod.recent");
            case PLAYLISTS -> Component.translatable("screen.icraft_music.ipod.playlists");
            case ACTIONS -> actionsTitle;
            // "Name: _" until something is typed, then the name with a blinking cursor, like the search
            case NAME -> Component.literal((nameText.isEmpty()
                    ? Component.translatable("screen.icraft_music.ipod.playlist.name").getString() + " " : nameText)
                    + ((Util.getMillis() / 500) % 2 == 0 ? "_" : " "));
            case SEARCH -> Component.literal(searchQuery.isEmpty() ? Component.translatable("screen.icraft_music.ipod.search").getString()
                    : searchQuery + ((Util.getMillis() / 500) % 2 == 0 ? "_" : " "));
            case TRACKS, CHAPTERS -> {
                assert open != null;
                yield open.name();
            }
        };
        // while this iPod is muted for the player, "Muted" stands next to the status symbol
        String muted = mutedText();
        int iconX = searchIconX();
        int titleRoom = iconX - 3 - left;
        boolean flashing = Util.getMillis() < flashUntil;
        if (flashing) title = flashText; // "Added to ..." for a moment
        String shownTitle = (page == Page.SEARCH && !searchQuery.isEmpty() || page == Page.NAME) && Util.getMillis() >= flashUntil
                ? this.font.plainSubstrByWidth(title.getString(), titleRoom, true) // the end of a long query or name
                : fit(title.getString(), titleRoom);
        if (!muted.isEmpty()) {
            g.drawString(this.font, muted, right - 8 - this.font.width(muted), DISPLAY_Y + (HEADER_H - 8) / 2, headerText, wallpaperShown);
        }
        int flashOverflow = flashing ? this.font.width(title.getString()) - titleRoom : 0;
        if (flashOverflow > 0) {
            // a message too wide for the header slides through it once (RT6), and stays until it has been read
            flashUntil = Math.max(flashUntil, flashStart + Marquee.cycleMs(flashOverflow) + FLASH_END_MS);
            Marquee.scissor(g, left, DISPLAY_Y, left + titleRoom, DISPLAY_Y + HEADER_H);
            g.drawString(this.font, title.getString(), left - Marquee.offsetOnce(flashStart, flashOverflow),
                    DISPLAY_Y + (HEADER_H - 8) / 2, headerText, wallpaperShown);
            g.disableScissor();
        } else {
            g.drawString(this.font, shownTitle, left, DISPLAY_Y + (HEADER_H - 8) / 2, headerText, wallpaperShown);
        }
        if (LibraryCache.get().scanning() && page != Page.TRACKS && page != Page.CHAPTERS && page != Page.SETTINGS
                && page != Page.CONFIRM_RESET && page != Page.ACTIONS && page != Page.NAME) {
            // a library scan is running: animated dots after the title
            String dots = ".".repeat(1 + (int) ((Util.getMillis() / 400) % 3));
            g.drawString(this.font, dots, left + this.font.width(shownTitle) + 2, DISPLAY_Y + (HEADER_H - 8) / 2, headerText, wallpaperShown);
        }
        drawStatusIcon(g, right - 5);
        if (wallpaperShown) drawSearchIcon(g, iconX + 1, SEARCH_ICON_Y + 1, 0xFF3F3F3F); // a shadow, like the text's
        drawSearchIcon(g, iconX, SEARCH_ICON_Y, headerText);

        // Nothing to show (only the album and book lists can be empty)
        if (count == 0) {
            g.drawWordWrap(this.font, Component.translatable(page == Page.SEARCH
                            ? (searchQuery.isEmpty() ? "screen.icraft_music.ipod.search_hint" : "screen.icraft_music.ipod.no_results")
                            : LibraryCache.get().scanning() ? "screen.icraft_music.ipod.scanning"
                            : page == Page.RECENT ? "screen.icraft_music.ipod.no_recent"
                            : page == Page.PLAYLISTS ? "screen.icraft_music.ipod.no_playlists"
                            : page == Page.TRACKS && playlistNameOf(open) != null ? "screen.icraft_music.ipod.playlist_empty"
                            : page == Page.ALBUMS && albumSection == AlbumSection.NAS ? "screen.icraft_music.ipod.no_nas"
                            : page != Page.BOOKS ? "screen.icraft_music.ipod.empty"
                            : isPodcastSection() ? "screen.icraft_music.ipod.no_podcasts"
                            : "screen.icraft_music.ipod.no_books"),
                    left, LIST_Y + 3, right - left, 0xFFFFFFFF);
        }

        // The rows
        for (int row = 0; row < ROWS; row++) {
            int index = scroll + row;
            if (index >= count) break;

            int rowY = LIST_Y + row * ROW_H;
            boolean isSelected = index == selected;
            if (isSelected) {
                fillBehind(g, DISPLAY_X + 1, rowY, DISPLAY_X + DISPLAY_W - 1, rowY + ROW_H - 1, 0xEE3A3A3A);
            }

            int textX = left;
            int right2 = right; // where the name has to end
            Component name;
            switch (page) {
                case ALBUMS, BOOKS, PLAYLISTS -> {
                    AlbumView album = page == Page.ALBUMS ? shownAlbums().get(index)
                            : page == Page.BOOKS ? shownBooks().get(index) : playlistRows.get(index).view();
                    drawCover(g, album, left, rowY + 1);
                    textX = left + THUMB + 3;
                    name = album.name();
                    if (album.detail() != null) { // right-aligned in grey, like a track's time
                        int detailW = this.font.width(album.detail());
                        g.drawString(this.font, album.detail(), right - detailW, rowY + 2,
                                isSelected ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                        right2 = right - detailW - 3;
                    }
                }
                case TRACKS, CHAPTERS -> {
                    assert open != null;
                    Track track = open.tracks().get(index);
                    name = track.name();
                    String detail = track.detail(); // the saved time; the playing row shows the live one
                    if (track.item() != null && track.item().progressBook() != null) {
                        // read the saved time now, not when the list was built, so it never shows an old value
                        double saved = AudiobookProgress.get(track.item().progressBook(), track.item().progressKey());
                        detail = saved >= 1 ? formatTime(saved) : null;
                    }
                    if (track.item() != null) {
                        double live = IpodPlayer.itemSeconds(track.item().progressKey());
                        if (live >= 1) detail = formatTime(live);
                    }
                    if (detail != null) { // right-aligned in grey
                        int detailW = this.font.width(detail);
                        g.drawString(this.font, detail, right - detailW, rowY + 2,
                                isSelected ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                        right2 = right - detailW - 3;
                    }
                }
                case RECENT -> {
                    RecentRow recent =recentRows.get(index);
                    drawCover(g, recent.view(), left, rowY + 1);
                    textX = left + THUMB + 3;
                    name =recent.view().name();
                    String tag = Component.translatable("screen.icraft_music.ipod.result_" + recent.tag()).getString();
                    int tagW = this.font.width(tag);
                    g.drawString(this.font, tag, right - tagW, rowY + 2, isSelected ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                    right2 =right - tagW - 3;
                }
                case SETTINGS -> name = settingRow(index);
                case ACTIONS -> name = actions.get(index).label();
                case NAME -> name = nameError != null ? nameError : nameButton;
                case CONFIRM_RESET -> name = Component.translatable(index == CONFIRM_CANCEL
                        ? "screen.icraft_music.ipod.reset_cancel" : "screen.icraft_music.ipod.reset_do");
                case SEARCH -> {
                    SearchEntry entry = results.get(index);
                    name = Component.literal(entry.label());
                    String tag = Component.translatable("screen.icraft_music.ipod.result_" + entry.tag()).getString();
                    int tagW = this.font.width(tag);
                    g.drawString(this.font, tag, right - tagW, rowY + 2, isSelected ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                    right2 = right - tagW - 3;
                }
                default -> name = menuRow(menuIds().get(index));
            }

            int color = 0xFFFFFFFF;
            String full = name.getString();
            int available = right2 - textX;
            if (isSelected && this.font.width(full) > available) {
                // too long: slide the whole title through the row (clipped), pausing at both ends
                int offset = marqueeOffset(this.font.width(full) - available, index);
                Marquee.scissor(g, textX, rowY, right2, rowY + ROW_H);
                g.drawString(this.font, full, textX - offset, rowY + 2, color, false);
                g.disableScissor();
            } else {
                g.drawString(this.font, fit(full, available), textX, rowY + 2, color, !isSelected);
            }
        }

        // Volume bar along the bottom of the display
        int barY = LIST_Y + ROWS * ROW_H + 1;
        int barW = right - left;
        fillBehind(g, left, barY, left + barW, barY + 2, 0x66000000);
        float volume = IpodVolume.shown(); // in Computer mode the app's; -1 = it cannot be set from here (grey)
        g.fill(left, barY, left + (int) (barW * Math.max(0, volume)), barY + 2, volume < 0 ? 0x66888888 : 0xFFFFFFFF);
    }

    // ---- scrolling of a selected title that does not fit ----
    private int marqueeKey = -1;
    private long marqueeStart;

    // How far (in pixels) the title is moved left now; restarts when the selection or page changes
    private int marqueeOffset(int overflow, int index) {
        int key = java.util.Objects.hash(page, index, open == null ? 0 : System.identityHashCode(open));
        long now = Util.getMillis();
        if (key != marqueeKey) {
            marqueeKey = key;
            marqueeStart = now;
        }
        return Marquee.offset(marqueeStart, overflow);
    }

    // A small triangle while playing, two bars while paused, nothing when idle
    private void drawStatusIcon(GuiGraphics g, int x) {
        if (!IpodPlayer.isPlaying()) return;
        if (wallpaperShown) drawStatusShape(g, x + 1, STATUS_ICON_Y + 1, 0xFF3F3F3F); // a shadow, like the text's
        drawStatusShape(g, x, STATUS_ICON_Y, headerTextColor());
    }

    // "Muted" while this iPod is muted for the player, else empty
    private String mutedText() {
        return IpodMute.silences(ipodId) ? Component.translatable("screen.icraft_music.ipod.muted").getString() : "";
    }

    // Left edge of the header's search icon (B33): left of "Muted" and the play/pause symbol, so it moves with them
    private int searchIconX() {
        String muted = mutedText();
        int right = DISPLAY_X + DISPLAY_W - PAD;
        return right - 8 - (muted.isEmpty() ? 0 : this.font.width(muted) + 4) - SEARCH_ICON_W;
    }

    // A click on the search icon counts a little around it too: the icon is only 7 pixels wide
    private boolean onSearchIcon(double x, double y) {
        int iconX = searchIconX();
        return x >= iconX - 2 && x < iconX + SEARCH_ICON_W + 2 && y >= DISPLAY_Y && y < LIST_Y;
    }

    private static void drawSearchIcon(GuiGraphics g, int x, int y, int color) {
        for (int row = 0; row < SEARCH_ICON.length; row++) {
            for (int col = 0; col < SEARCH_ICON[row].length(); col++) {
                if (SEARCH_ICON[row].charAt(col) == '#') g.fill(x + col, y + row, x + col + 1, y + row + 1, color);
            }
        }
    }

    private void drawStatusShape(GuiGraphics g, int x, int y, int color) {
        if (IpodPlayer.isPaused()) {
            g.fill(x, y, x + 2, y + 5, color);
            g.fill(x + 3, y, x + 5, y + 5, color);
        } else {
            for (int i = 0; i < 5; i++) {
                int width = Math.min(i, 4 - i) + 1;
                g.fill(x, y + i, x + width, y + i + 1, color);
            }
        }
    }

    // g.fill a little behind the display's plane (see BEHIND)
    private static void fillBehind(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, BEHIND);
        g.fill(x1, y1, x2, y2, color);
        g.pose().popPose();
    }

    private void drawCover(GuiGraphics g, AlbumView album, int x, int y) {
        ResourceLocation texture = album.cover() != null ? CoverArt.get(album.cover()) : null;
        if (texture != null) {
            g.blit(texture, x, y, IpodScreen.THUMB, IpodScreen.THUMB, 0, 0, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE);
            return;
        }

        fillBehind(g, x, y, x + IpodScreen.THUMB, y + IpodScreen.THUMB, 0xFF3A3A3A);
        if (album.icon() != null) {
            float scale = IpodScreen.THUMB / 16.0F;
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1.0F);
            g.renderItem(album.icon(), 0, 0);
            g.pose().popPose();
        } else {
            String name = album.name().getString();
            String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
            g.drawCenteredString(this.font, initial, x + IpodScreen.THUMB / 2, y + IpodScreen.THUMB / 2 - 4, 0xAAAAAA);
        }
    }

    // The header's text colour: the screen's dark blue, or white (drawn with a shadow) over a wallpaper
    private int headerTextColor() {
        return wallpaperShown ? 0xFFFFFFFF : 0xFF0A2A66;
    }

    // Cuts text short with "..." so it fits in the given width
    private String fit(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) return text;
        return this.font.plainSubstrByWidth(text, maxWidth - this.font.width("...")) + "...";
    }

    // =====================================================================
    // The list: what is selected and what pressing things does
    // =====================================================================

    private int listSize() {
        return switch (page) {
            case MENU -> menuIds().size();
            case SETTINGS -> SETTING_ROWS;
            case CONFIRM_RESET -> 2;
            case SEARCH -> results.size();
            case RECENT -> recentRows.size();
            case PLAYLISTS -> playlistRows.size();
            case ACTIONS -> actions.size();
            case NAME -> 1;
            case ALBUMS -> shownAlbums().size();
            case BOOKS -> shownBooks().size();
            case TRACKS, CHAPTERS -> {
                assert open != null;
                yield open.tracks().size();
            }
        };
    }

    private static Component menuRow(int index) {
        return Component.translatable(switch (index) {
            case MENU_MUSIC -> "screen.icraft_music.ipod.music";
            case MENU_NAS -> "screen.icraft_music.ipod.nas";
            case MENU_MANUAL -> "screen.icraft_music.ipod.manual";
            case MENU_RECENT -> "screen.icraft_music.ipod.recent";
            case MENU_PLAYLISTS -> "screen.icraft_music.ipod.playlists";
            case NAS_MUSIC -> "screen.icraft_music.ipod.music";
            case NAS_BOOKS -> "screen.icraft_music.ipod.audiobooks";
            case NAS_PODCASTS -> "screen.icraft_music.ipod.podcasts";
            case MENU_BOOKS -> "screen.icraft_music.ipod.audiobooks";
            case MENU_PODCASTS -> "screen.icraft_music.ipod.podcasts";
            default -> "screen.icraft_music.ipod.settings";
        });
    }

    // "Shuffle: Off", "Repeat: List"...
    private static Component settingRow(int index) {
        if (index == SETTING_SHUFFLE) {
            return Component.translatable("screen.icraft_music.ipod.setting",
                    Component.translatable("screen.icraft_music.ipod.shuffle"),
                    Component.translatable(IpodSettings.shuffle() ? "screen.icraft_music.ipod.on" : "screen.icraft_music.ipod.off"));
        }
        if (index == SETTING_BASS) {
            return Component.translatable("screen.icraft_music.ipod.setting",
                    Component.translatable("screen.icraft_music.ipod.bass"),
                    Component.translatable("screen.icraft_music.ipod.bass." + IpodSettings.bassBoost().name().toLowerCase(Locale.ROOT)));
        }
        if (index == SETTING_STEREO || index == SETTING_GAME_MUSIC || index == SETTING_DOWNLOADS
                || index == SETTING_DOCK_DISPLAY || index == SETTING_HEADPHONES || index == SETTING_PAUSE_ON_LEAVE) {
            boolean on = index == SETTING_STEREO ? IpodSettings.stereoSpeakers()
                    : index == SETTING_PAUSE_ON_LEAVE ? IpodSettings.pauseAppOnLeave()
                    : index == SETTING_GAME_MUSIC ? IpodSettings.silenceBackgroundMusic()
                    : index == SETTING_DOWNLOADS ? IpodSettings.downloadSharedFiles()
                    : index == SETTING_HEADPHONES ? IpodSettings.showHeadphones() : IpodSettings.dockDisplay();
            return Component.translatable("screen.icraft_music.ipod.setting",
                    Component.translatable(index == SETTING_STEREO ? "screen.icraft_music.ipod.stereo"
                            : index == SETTING_PAUSE_ON_LEAVE ? "screen.icraft_music.ipod.pause_on_leave"
                            : index == SETTING_GAME_MUSIC ? "screen.icraft_music.ipod.game_music"
                            : index == SETTING_DOWNLOADS ? "screen.icraft_music.ipod.downloads"
                            : index == SETTING_HEADPHONES ? "screen.icraft_music.ipod.headphones" : "screen.icraft_music.ipod.dock_display"),
                    Component.translatable(on ? "screen.icraft_music.ipod.on" : "screen.icraft_music.ipod.off"));
        }
        if (index == SETTING_RESET) return Component.translatable("screen.icraft_music.ipod.reset");
        if (index == SETTING_WORLD) {
            return Component.translatable("screen.icraft_music.ipod.setting",
                    Component.translatable("screen.icraft_music.ipod.world"),
                    Component.translatable("screen.icraft_music.ipod.world." + IpodSettings.worldSounds().name().toLowerCase(Locale.ROOT)));
        }
        return Component.translatable("screen.icraft_music.ipod.setting",
                Component.translatable("screen.icraft_music.ipod.repeat"),
                Component.translatable("screen.icraft_music.ipod.repeat." + IpodSettings.repeat().name().toLowerCase(Locale.ROOT)));
    }

    private void goTo(Page next, int row) {
        page = next;
        selected = row;
        scroll = 0;
    }

    // Keeps the highlighted row inside the 4 visible rows
    private void keepSelectionVisible() {
        int count = listSize();
        selected = Mth.clamp(selected, 0, Math.max(0, count - 1));
        if (selected < scroll) scroll = selected;
        if (selected >= scroll + ROWS) scroll = selected - ROWS + 1;
        scroll = Mth.clamp(scroll, 0, Math.max(0, count - ROWS));
    }

    private void move(int step) {
        selected = Mth.clamp(selected + step, 0, Math.max(0, listSize() - 1));
    }

    // The middle button (or Enter, or clicking a row): open the page / album, play the track, change the setting
    private void activate() {
        if (listSize() == 0) return;
        switch (page) {
            case MENU -> {
                int id = menuIds().get(selected);
                if (id == MENU_MANUAL) { // the full manual; Esc there comes back to this menu
                    assert this.minecraft != null;
                    this.minecraft.setScreen(new ManualScreen(this));
                    return;
                }
                if (id == MENU_NAS) { // open the NAS submenu
                    inNas = true;
                    goTo(Page.MENU, 0);
                    return;
                }
                goTo(switch (id) {
                    case MENU_MUSIC, NAS_MUSIC -> {
                        albumSection = id == NAS_MUSIC ? AlbumSection.NAS : AlbumSection.MUSIC;
                        yield Page.ALBUMS;
                    }
                    case MENU_BOOKS, MENU_PODCASTS, NAS_BOOKS, NAS_PODCASTS -> {
                        bookSection = switch (id) {
                            case MENU_PODCASTS -> BookSection.PODCASTS;
                            case NAS_BOOKS -> BookSection.NAS_AUDIOBOOKS;
                            case NAS_PODCASTS -> BookSection.NAS_PODCASTS;
                            default -> BookSection.AUDIOBOOKS;
                        };
                        yield Page.BOOKS;
                    }
                    case MENU_RECENT -> Page.RECENT;
                    case MENU_PLAYLISTS -> Page.PLAYLISTS;
                    default -> Page.SETTINGS;
                }, 0);
            }
            case ALBUMS -> {
                openedIndex = selected;
                open = shownAlbums().get(selected);
                goTo(Page.TRACKS, 0);
            }
            case BOOKS -> {
                openedIndex = selected;
                open = shownBooks().get(selected);
                goTo(Page.CHAPTERS, open.startRow());
            }
            case PLAYLISTS -> { // open the playlist like an album
                openedIndex = selected;
                cameFromRecent = false;
                cameFromSearch = false;
                open = playlistRows.get(selected).view();
                goTo(Page.TRACKS, 0);
            }
            case ACTIONS -> actions.get(selected).run().run();
            case NAME -> {
                Component refused = nameDone.apply(nameText);
                if (refused != null) nameError = refused;
            }
            case TRACKS, CHAPTERS -> playFromOpen();
            case SEARCH -> {
                SearchEntry entry = results.get(selected);
                cameFromSearch = true;
                cameFromRecent = false;
                searchSelected = selected;
                open = entry.view();
                Page target = entry.chapters() ? Page.CHAPTERS : Page.TRACKS;
                if (entry.row() < 0) {
                    goTo(target, entry.chapters() ? open.startRow() : 0); // the album/book/show: open its list
                } else {
                    goTo(target, entry.row()); // a track: open its album with this row selected and start from it
                    playFromOpen();
                }
            }
            case RECENT -> { // open the album, book or show and play from where it was left
                recentSelected = selected;
                playRecent(recentRows.get(selected));
                cameFromRecent = true; // after playRecent, which clears it: Menu goes back to Recently played
            }
            case SETTINGS -> {
                if (selected == SETTING_SHUFFLE) {
                    IpodSettings.toggleShuffle();
                } else if (selected == SETTING_BASS) {
                    IpodSettings.cycleBassBoost();
                } else if (selected == SETTING_WORLD) {
                    IpodSettings.cycleWorldSounds();
                } else if (selected == SETTING_STEREO) {
                    IpodSettings.toggleStereoSpeakers();
                } else if (selected == SETTING_GAME_MUSIC) {
                    IpodSettings.toggleSilenceBackgroundMusic();
                } else if (selected == SETTING_DOWNLOADS) {
                    IpodSettings.toggleDownloadSharedFiles();
                } else if (selected == SETTING_DOCK_DISPLAY) {
                    IpodSettings.toggleDockDisplay();
                } else if (selected == SETTING_HEADPHONES) {
                    IpodSettings.toggleShowHeadphones();
                } else if (selected == SETTING_PAUSE_ON_LEAVE) {
                    IpodSettings.togglePauseAppOnLeave();
                } else if (selected == SETTING_RESET) {
                    goTo(Page.CONFIRM_RESET, CONFIRM_CANCEL); // ask first
                } else {
                    IpodSettings.cycleRepeat();
                }
            }
            case CONFIRM_RESET -> {
                if (selected == CONFIRM_RESET_ROW) IpodSettings.resetToDefaults();
                goTo(Page.SETTINGS, SETTING_RESET);
            }
        }
    }

    // Starts the open album/book from the selected row (the discs of a docked iPod go through the dock)
    private void playFromOpen() {
        if (page == Page.TRACKS && dock != null) {
            assert open != null;
            if (open.icon() != null) {
                // the discs of a docked iPod: the dock (the server) plays them for everybody near it
                lastPlayingSeen = selected;
                DockControl.play(dock, selected);
                return;
            }
        }
        if (dock != null && dockOwner && DockControl.canShareFiles()) {
            assert open != null;
            if (open.tracks().stream().allMatch(t -> t.item() != null)) {
                // file sharing is on: the dock plays the list for everybody near it, the files go to the server
                playedAlbum = open;
                playedActions = null;
                lastPlayingSeen = selected;
                DockControl.playFiles(dock, open.tracks().stream().map(Track::item).toList(), selected, page == Page.CHAPTERS);
                return;
            }
        }
        assert open != null;
        List<Runnable> actions = open.tracks().stream().map(Track::play).toList();
        playedAlbum = open;
        playedActions = actions;
        lastPlayingSeen = selected;
        IpodPlayer.setQueueDock(dockOwner ? dock : null); // only the owner's files play through the dock
        List<DockControl.FileItem> items = open.tracks().stream().allMatch(t -> t.item() != null)
                ? open.tracks().stream().map(Track::item).toList() : null; // own files: docking the iPod can share them
        IpodPlayer.playQueue(actions, items, selected, page == Page.CHAPTERS);
    }

    // =====================================================================
    // Playlists (B31): the right-click menu and the name page
    // =====================================================================

    // A right-click on a row: a song (in an album or a search result) can go into a playlist; a playlist can be
    // renamed or deleted; a song inside a playlist can be moved or removed. Anything else has no menu.
    private void rightClick(int index) {
        selected = index;
        switch (page) {
            case TRACKS -> {
                assert open != null;
                Track track = open.tracks().get(index);
                String list = playlistNameOf(open);
                if (list != null) {
                    songInPlaylistActions(list, index);
                } else if (open.icon() == null && track.item() != null) { // a song (discs have no file)
                    addToPlaylistActions(track);
                }
            }
            case SEARCH -> {
                SearchEntry entry = results.get(index);
                if (!entry.chapters() && entry.row() >= 0) {
                    Track track = entry.view().tracks().get(entry.row());
                    if (track.item() != null) addToPlaylistActions(track); // songs only, never discs or chapters
                }
            }
            case PLAYLISTS -> playlistActions(playlistRows.get(index).name());
            default -> { } // no menu on the other pages
        }
    }

    // Shows the ACTIONS page. Opened from a list it remembers that list for the way back; opened from ACTIONS or
    // NAME (one menu leading to another) it keeps the way back it already has.
    private void showActions(Component title, List<Action> rows) {
        if (page != Page.ACTIONS && page != Page.NAME) {
            backPage = page;
            backSelected = selected;
            backScroll = scroll;
        }
        actionsTitle = title;
        actions = List.copyOf(rows);
        goTo(Page.ACTIONS, 0);
    }

    // Leaves ACTIONS or NAME: back to the list they were opened from, as it was
    private void back() {
        goTo(backPage, backSelected);
        scroll = backScroll;
    }

    // Someone else's dock (TP5): its wheel does not control that dock. It still works on the player's own music while
    // that plays; otherwise a press would wake the player's own paused song, so it only says whose iPod this is.
    private boolean refuseControls() {
        if (dock == null || dockOwner || IpodPlayer.isListening()
                || ComputerRemote.isActive() && !ComputerRemote.isPaused()) return false;
        Minecraft mc = Minecraft.getInstance();
        String owner = mc.level != null && mc.level.getBlockEntity(dock.pos()) instanceof DockBlockEntity d
                ? d.getOwnerName() : "?";
        flash(Component.translatable("message.icraft_music.dock.not_yours", owner));
        return true;
    }

    // Shows a short message in the header for a moment
    private void flash(Component text) {
        flashText = text;
        flashStart = Util.getMillis();
        flashUntil = flashStart + FLASH_MS;
    }

    // The NAME page: 'start' is the name already in the box (renaming), 'button' the row's text, 'done' what
    // happens with the name (null = it worked and it has moved on, else the reason why not)
    private void askName(String start, Component button, Function<String, Component> done) {
        if (page != Page.ACTIONS && page != Page.NAME) {
            backPage = page;
            backSelected = selected;
            backScroll = scroll;
        }
        nameText = start;
        nameButton = button;
        nameError = null;
        nameDone = done;
        goTo(Page.NAME, 0);
    }

    // The checks every name goes through. 'keep' is the playlist being renamed (it may keep its own name).
    @Nullable
    private static Component nameProblem(String name, @Nullable String keep) {
        String clean = SongPlaylists.cleanName(name);
        if (clean == null) return Component.translatable("screen.icraft_music.ipod.playlist.name_empty");
        if (!clean.equalsIgnoreCase(keep) && SongPlaylists.exists(clean)) {
            return Component.translatable("screen.icraft_music.ipod.playlist.name_taken");
        }
        return null;
    }

    // "New playlist..." and one "Add to <name>" row per playlist, for a song
    private void addToPlaylistActions(Track song) {
        assert song.item() != null;
        Path file = song.item().file();
        List<Action> rows = new ArrayList<>();
        rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.new"),
                () -> askName("", Component.translatable("screen.icraft_music.ipod.playlist.create"), name -> {
                    Component problem = nameProblem(name, null);
                    if (problem != null) return problem;
                    if (!SongPlaylists.create(name)) return Component.translatable("screen.icraft_music.ipod.playlist.too_many");
                    Component result = addSong(SongPlaylists.cleanName(name), file);
                    back();
                    flash(result);
                    return null;
                })));
        for (PlaylistRow playlist : playlistRows) {
            rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.add_to", playlist.name()), () -> {
                Component result = addSong(playlist.name(), file);
                back();
                flash(result);
            }));
        }
        showActions(song.name(), rows);
    }

    // Adds a song to a playlist and says what happened ("Added to ...", "Already in ...", "... is full")
    private Component addSong(String playlist, Path file) {
        SongPlaylists.AddResult result = SongPlaylists.add(playlist, file);
        refreshPlaylists(null, null);
        return Component.translatable(switch (result) {
            case ADDED -> "screen.icraft_music.ipod.playlist.added";
            case ALREADY_IN -> "screen.icraft_music.ipod.playlist.already_in";
            case FULL -> "screen.icraft_music.ipod.playlist.full";
            case NOT_FOUND -> "screen.icraft_music.ipod.playlist.gone";
        }, playlist);
    }

    // Rename and Delete, for a playlist on the PLAYLISTS page
    private void playlistActions(String playlist) {
        List<Action> rows = new ArrayList<>();
        rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.rename"),
                () -> askName(playlist, Component.translatable("screen.icraft_music.ipod.playlist.save"), name -> {
                    Component problem = nameProblem(name, playlist);
                    if (problem != null) return problem;
                    String clean = SongPlaylists.cleanName(name);
                    if (!SongPlaylists.rename(playlist, clean)) return Component.translatable("screen.icraft_music.ipod.playlist.gone", playlist);
                    refreshPlaylists(playlist, clean);
                    back();
                    selected = Math.max(0, playlistIndex(clean)); // the list keeps its place, but stay on it anyway
                    return null;
                })));
        rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.delete"), () -> {
            // ask first, with Cancel as the first row, like the settings' Reset
            List<Action> confirm = List.of(
                    new Action(Component.translatable("screen.icraft_music.ipod.reset_cancel"), this::back),
                    new Action(Component.translatable("screen.icraft_music.ipod.playlist.delete_confirm", playlist), () -> {
                        SongPlaylists.delete(playlist);
                        refreshPlaylists(null, null);
                        back();
                        flash(Component.translatable("screen.icraft_music.ipod.playlist.deleted", playlist));
                    }));
            showActions(Component.literal(playlist), confirm);
        }));
        showActions(Component.literal(playlist), rows);
    }

    // Move up, Move down, Remove and Add to another playlist, for a song inside a playlist ('row' is the shown row)
    private void songInPlaylistActions(String playlist, int row) {
        PlaylistRow list = playlistRow(playlist);
        if (list == null || row < 0 || row >= list.size()) return;
        Track song = list.view().tracks().get(row);
        int stored = list.stored().get(row);
        List<Action> rows = new ArrayList<>();
        if (row > 0) {
            rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.move_up"), () -> {
                SongPlaylists.swap(playlist, stored, list.stored().get(row - 1)); // with the song shown above it
                refreshPlaylists(null, null);
                backSelected = row - 1; // the highlight goes with the song
                back();
            }));
        }
        if (row < list.size() - 1) {
            rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.move_down"), () -> {
                SongPlaylists.swap(playlist, stored, list.stored().get(row + 1));
                refreshPlaylists(null, null);
                backSelected = row + 1;
                back();
            }));
        }
        rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.remove"), () -> {
            SongPlaylists.remove(playlist, stored);
            refreshPlaylists(null, null);
            back(); // keepSelectionVisible keeps the highlight inside the shorter list
        }));
        rows.add(new Action(Component.translatable("screen.icraft_music.ipod.playlist.add_other"),
                () -> addToPlaylistActions(song)));
        showActions(song.name(), rows);
    }

    // The Menu button: one level up. The row we came from stays highlighted.
    private void menu() {
        switch (page) {
            case TRACKS, CHAPTERS -> {
                if (cameFromSearch) { // back to the results the album was opened from
                    cameFromSearch = false;
                    goTo(Page.SEARCH, searchSelected);
                } else if (cameFromRecent) { // back to Recently played, on this album (it has moved to the top)
                    cameFromRecent = false;
                    int back = recentSelected;
                    for (int i =0; i < recentRows.size(); i++) {
                        if (recentRows.get(i).view() == open) back = i;
                    }
                    goTo(Page.RECENT, back);
                } else if (playlistNameOf(open) != null) { // back to the playlists, on this one
                    goTo(Page.PLAYLISTS, Math.max(0, playlistIndex(playlistNameOf(open))));
                } else {
                    goTo(page == Page.TRACKS ? Page.ALBUMS : Page.BOOKS, openedIndex);
                }
            }
            case PLAYLISTS -> goTo(Page.MENU, menuRowOf(MENU_PLAYLISTS));
            case ACTIONS, NAME -> back(); // the Menu button cancels
            case SEARCH -> closeSearch();
            case RECENT -> goTo(Page.MENU, menuRowOf(MENU_RECENT));
            case ALBUMS -> {
                inNas = albumSection == AlbumSection.NAS;
                goTo(Page.MENU, menuRowOf(inNas ? NAS_MUSIC : MENU_MUSIC));
            }
            case BOOKS -> {
                inNas = isNasBookSection();
                goTo(Page.MENU, menuRowOf(switch (bookSection) {
                    case PODCASTS -> MENU_PODCASTS;
                    case NAS_AUDIOBOOKS -> NAS_BOOKS;
                    case NAS_PODCASTS -> NAS_PODCASTS;
                    case AUDIOBOOKS -> MENU_BOOKS;
                }));
            }
            case SETTINGS -> goTo(Page.MENU, menuRowOf(MENU_SETTINGS));
            case CONFIRM_RESET -> goTo(Page.SETTINGS, SETTING_RESET); // the Menu button cancels
            case MENU -> {
                if (inNas) { // back from the NAS submenu to the main menu
                    inNas = false;
                    goTo(Page.MENU, menuRowOf(MENU_NAS));
                }
            }
        }
    }

    // =====================================================================
    // Mouse and keyboard
    // =====================================================================

    // Turn a mouse position on the screen into iPod coordinates (0,0 = the iPod's top-left).
    // Only correct once the animation has finished, which is the only time we use it.
    private double localX(double mouseX) {
        return (mouseX - this.width / 2.0) / fitScale() + BODY_W / 2.0;
    }

    private double localY(double mouseY) {
        return (mouseY - this.height / 2.0) / fitScale() + BODY_H / 2.0;
    }

    // The iPod's body above the display (in iPod coordinates): double-clicked, it opens the fullscreen view. It starts
    // at the model's own edge, inside the two-artwork-pixel margin around it (the old flat skin reached the margin).
    private static boolean onTop(double x, double y) {
        int margin = 2 * PX;
        return x >= margin && x < BODY_W - margin && y >= margin && y < DISPLAY_Y;
    }

    // Opens the fullscreen view. This screen stays the parent, so Esc there comes back here without the
    // slide-in: the animation only depends on 'animStart', which is set once in the constructor.
    private void openFullscreen() {
        assert this.minecraft != null;
        this.minecraft.setScreen(new IpodFullscreenScreen(this, color));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && settled()) {
            // a right-click on a row opens its menu (B31: add to a playlist, edit a playlist)
            double x = localX(mouseX);
            double y = localY(mouseY);
            if (x >= DISPLAY_X && x < DISPLAY_X + DISPLAY_W && y >= LIST_Y && y < LIST_Y + ROWS * ROW_H) {
                int index = scroll + (int) ((y - LIST_Y) / ROW_H);
                if (index < listSize()) {
                    pendingActivateAt = -1;
                    rightClick(index);
                }
                return true;
            }
        }
        if (button != 0 || !settled()) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        double x = localX(mouseX);
        double y = localY(mouseY);

        // Where is the click relative to the wheel?
        double dx = x - WHEEL_X;
        double dy = y - WHEEL_Y;
        double distSq = dx * dx + dy * dy;
        boolean onMiddle = distSq <= (double) CENTER_R * CENTER_R;

        // Clicking anywhere else cancels a middle-button click that was still waiting
        if (!onMiddle) {
            pendingActivateAt = -1;
        }

        // The top of the iPod: two clicks within DOUBLE_CLICK_MS open the fullscreen view; one click does nothing
        if (onTop(x, y)) {
            long now = Util.getMillis();
            if (lastTopClick >= 0 && now - lastTopClick <= DOUBLE_CLICK_MS) {
                lastTopClick = -1;
                openFullscreen();
            } else {
                lastTopClick = now;
            }
            return true;
        }
        lastTopClick = -1; // a click anywhere else breaks a double-click

        // The search icon in the header (B33): opens the search; on the search page it goes back, like Menu
        if (onSearchIcon(x, y)) {
            if (page == Page.SEARCH) {
                menu();
            } else {
                openSearch();
            }
            return true;
        }

        // A click on one of the rows
        if (x >= DISPLAY_X && x < DISPLAY_X + DISPLAY_W && y >= LIST_Y && y < LIST_Y + ROWS * ROW_H) {
            int index = scroll + (int) ((y - LIST_Y) / ROW_H);
            if (index < listSize()) {
                selected = index;
                activate();
            }
            return true;
        }

        // A click on the wheel
        if (distSq <= (double) WHEEL_R * WHEEL_R) {
            if (onMiddle) {
                onMiddleClick();
            } else if (Math.abs(dx) > Math.abs(dy)) {
                if (refuseControls()) return true;
                // left / right: what happens is decided when the button is released (see mouseReleased)
                hold = dx < 0 ? Hold.PREVIOUS : Hold.NEXT;
                holdStart = Util.getMillis();
                holdLastStep = holdStart;
                holdSkipped = false;
            } else {
                if (dy < 0) {
                    menu();                         // top
                } else if (!refuseControls()) {
                    IpodPlayer.togglePause();       // bottom
                }
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    // The middle button: one click opens/plays (after a short wait), two quick clicks mute or unmute
    private void onMiddleClick() {
        if (pendingActivateAt >= 0) {
            // A click was already waiting, so this is the second one: a double-click
            pendingActivateAt = -1;
            if (!IpodMute.toggleIpod(ipodId)) { // only for this player: this iPod goes silent and keeps running
                activate(); // nothing plays, so treat it as a normal click
            }
        } else {
            // First click: don't act yet, wait to see whether a second one follows
            pendingActivateAt = Util.getMillis() + DOUBLE_CLICK_MS;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!settled()) return false;
        double x = localX(mouseX);
        double y = localY(mouseY);

        // Over the display: move the highlight
        if (x >= DISPLAY_X && x < DISPLAY_X + DISPLAY_W && y >= DISPLAY_Y && y < DISPLAY_Y + DISPLAY_H) {
            move(scrollY > 0 ? -1 : 1);
            return true;
        }
        // Over the wheel: change the volume
        if (Math.hypot(x - WHEEL_X, y - WHEEL_Y) <= WHEEL_R) {
            IpodVolume.change((float) scrollY * 0.05F);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (settled()) {
            if (keyCode == GLFW.GLFW_KEY_UP) {
                move(-1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                move(1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                activate();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                boolean fresh = !backspaceDown; // a held key repeats; only a new press may go back a level
                backspaceDown = true;
                if (page == Page.SEARCH && !searchQuery.isEmpty()) { // delete a letter; with nothing typed it goes back
                    searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                    searchChanged();
                } else if (page == Page.NAME && !nameText.isEmpty()) { // the same while typing a playlist's name
                    nameText = nameText.substring(0, nameText.length() - 1);
                    nameError = null;
                } else if (fresh) {
                    menu();
                }
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean backspaceDown;

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) backspaceDown = false;
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    // Typing on the search page, and a playlist's name on the NAME page
    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (settled() && page == Page.NAME && codePoint >= ' ' && codePoint != 127
                && nameText.length() < SongPlaylists.MAX_NAME_LENGTH) {
            nameText += codePoint;
            nameError = null;
            return true;
        }
        if (settled() && page == Page.SEARCH && codePoint >= ' ' && codePoint != 127
                && searchQuery.length() < SEARCH_MAX_LENGTH) {
            searchQuery += codePoint;
            searchChanged();
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && hold != Hold.NONE) {
            Hold released = hold;
            hold = Hold.NONE;
            if (!holdSkipped) { // a quick click: change track
                if (released == Hold.PREVIOUS) {
                    IpodPlayer.previous();
                } else {
                    IpodPlayer.next();
                }
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void removed() {
        hold = Hold.NONE;
        IpodVolume.save(); // write the volume and the settings to the config file when the screen closes
        IpodSettings.save();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}