package net.foxglove.icraft.client.screen;

import net.foxglove.icraft.engine.RepeatMode;
import net.foxglove.icraft.client.IpodMute;
import net.foxglove.icraft.client.IpodPlayer;
import net.foxglove.icraft.client.IpodSettings;
import net.foxglove.icraft.client.IpodVolume;
import net.foxglove.icraft.client.audio.CoverArt;
import net.foxglove.icraft.client.audio.SongPlaylists;
import net.foxglove.icraft.client.audio.Wallpaper;
import net.foxglove.icraft.client.computer.ComputerCovers;
import net.foxglove.icraft.client.computer.ComputerRemote;
import net.foxglove.icraft.engine.computer.MediaApp;
import net.foxglove.icraft.engine.computer.NowPlaying;
import net.foxglove.icraft.engine.computer.Playlist;
import net.foxglove.icraft.engine.radio.RadioStation;
import net.foxglove.icraft.item.IpodColor;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The fullscreen view of the iPod (B23): a big cover, the title and album, a time bar, large shuffle / previous /
 * play-pause / next / repeat buttons and the volume, a search bar (top left), Recently played and the wallpaper picker
 * (top right).
 * Opened by a double-click on the top of the iPod; Esc or a double-click on the top strip goes back to the iPod.
 * Everything it shows comes from the same getters as the now-playing HUD, so it works for files, audiobooks, discs
 * and a dock's list alike.
 */
public class IpodFullscreenScreen extends Screen {
    private static final long DOUBLE_CLICK_MS = 350; // same as on the iPod
    private static final int TOP_STRIP = 20;         // the strip at the top that is double-clicked to go back
    private static final int BAR_H = 14;             // height of the search box and the picker button
    private static final int RESULT_ROWS = 8;        // search results shown at once (the rest scroll)
    private static final int RESULT_H = 11;
    private static final int PICK_ROWS = 6;          // pictures shown at once in the picker (the rest scroll)
    private static final int PICK_H = 18;            // a picker row: a 16 px thumbnail and its name
    private static final int RECENT_ROWS = 6;        // Recently played rows shown at once, each PICK_H tall
    private static final int PLAYLIST_ROWS = 12;     // the computer app's playlists shown at once (the rest scroll)
    private static final int CORNER_ROWS = 6;        // Radio and Computer rows shown at once, each PICK_H tall
    private static final int MENU_ROWS = 8;          // rows of the right-click menu shown at once (the rest scroll)
    private static final int MENU_W = 150;           // width of the right-click menu
    private static final long MESSAGE_MS = 1500;     // how long "Added to ..." stays

    // Holding previous / next skips within the song, a quick click changes track (like the click wheel)
    private enum Hold { NONE, PREVIOUS, NEXT }
    private static final long HOLD_START_MS = 400;
    private static final long HOLD_STEP_MS = 400;
    private static final double HOLD_SKIP_SECONDS = 10;

    private final IpodScreen parent;
    private final int accent;   // the iPod's colour, made brighter if it would vanish on the dark background
    // a playlist row under the mouse (and the selected search result): grey like the iPod screen's highlight, so the white text stays readable on
    // every iPod colour (the accent is white on a white iPod)
    private static final int HOVER = 0xEE3A3A3A;

    // where things are, worked out in init() from the window size (so it follows GUI scale and resizing)
    private int coverSize, coverX, coverY;
    private int barX, barY, barW;
    private int buttonsY, buttonSize, shuffleX, prevX, playX, nextX, repeatX;
    private int volumeX, volumeY, volumeW;
    private int pickX, pickW, panelX, panelW;
    private int recentX, recentW;
    private int playlistsX, playlistsW;
    private int cornerY, radioX, radioW, computerX, computerW; // the Radio and Computer buttons, bottom right

    private long lastTopClick = -1;

    // ---- search (top left) ----
    @Nullable
    private EditBox search;
    private List<IpodScreen.SearchEntry> results = List.of();
    private int resultSelected, resultScroll;

    // ---- wallpaper picker (top right) ----
    private boolean pickerOpen;
    private int pickScroll;

    // ---- Recently played (top right, left of the picker; its panel opens where the picker's does) ----
    private boolean recentOpen;
    private int recentScroll;

    // ---- the computer app's playlists (B21, bottom left, away from the search box; only for apps that offer them) ----
    private int playlistScroll;

    // ---- Radio and Computer (bottom right; their panels open upwards, only one panel of all is open) ----
    private boolean radioOpen, computerOpen;
    private int radioScroll, computerScroll;
    private List<RadioStation> stations = List.of(); // read from the iPod screen when the Radio panel opens

    // ---- the player's own playlists (B31; "own", because the computer app's playlists are "playlists"): always shown
    // on the left, centred; above the app's playlists, with a line between them, when those show too ----
    private int ownScroll;

    // ---- a playlist's songs (B31), shown in the search results' place; null = not shown ----
    @Nullable
    private String songsOf;
    private int songsScroll;

    // ---- the right-click menu (B31): on a song in the search results or in a playlist's songs (put it into a
    // playlist, move, remove) and on one of My playlists (show songs, rename, delete) ----
    private record MenuRow(Component label, Runnable run) {}
    @Nullable
    private List<MenuRow> menuRows; // null = the menu is closed
    private int menuX, menuY, menuScroll;
    @Nullable
    private EditBox nameBox; // after "New playlist..." or "Rename": the box the name is typed into, in the menu's place
    @Nullable
    private Function<String, IpodScreen.NameResult> nameDone; // what Enter in the name box does with the name
    @Nullable
    private Component nameError; // why the name was refused, under the box
    private Component menuMessage = Component.empty(); // "Added to ..." where the menu was, for a moment
    private long messageUntil;

    // ---- hold to skip ----
    private Hold hold = Hold.NONE;
    private long holdStart, holdLastStep;
    private boolean holdSkipped;

    public IpodFullscreenScreen(IpodScreen parent, IpodColor color) {
        super(Component.translatable("screen.icraft_music.fullscreen"));
        this.parent = parent;
        this.accent = readableAccent(color.tint());
    }

    // A very dark colour (the black iPod) would not show on the dark background: use light grey instead.
    // Also the line under the small screen's header over a wallpaper (IpodScreen, same package).
    static int readableAccent(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return (r + g + b) / 3 < 0x60 ? 0xFFBBBBBB : 0xFF000000 | rgb;
    }

    // =====================================================================
    // Layout
    // =====================================================================

    @Override
    protected void init() {
        // init() runs when the screen opens and again whenever the window is resized
        coverSize = Math.max(32, Math.min(this.height * 45 / 100, this.width * 40 / 100));
        coverX = (this.width - coverSize) / 2;
        coverY = TOP_STRIP + Math.max(4, this.height / 20);

        int textBottom = coverY + coverSize + 8 + 18 + 12; // title (twice as big) and the album line
        barW = Math.min(this.width - 40, Math.max(coverSize, 240));
        barX = (this.width - barW) / 2;
        barY = textBottom + 6;

        // five buttons, each two button-widths apart: they must fit into the width as well
        buttonSize = Mth.clamp(Math.min(this.height / 10, this.width / 11), 12, 32);
        buttonsY = barY + 16;
        playX = this.width / 2 - buttonSize / 2;
        prevX = playX - buttonSize * 2;
        nextX = playX + buttonSize * 2;
        shuffleX = prevX - buttonSize * 2;
        repeatX = nextX + buttonSize * 2;

        volumeW = Math.min(120, barW);
        volumeX = (this.width - volumeW) / 2;
        volumeY = buttonsY + buttonSize + 12;

        // the picker button in the top right corner, its panel below it
        pickW = this.font.width(pickerLabel()) + 10;
        pickX = this.width - pickW - 6;
        panelW = Math.min(160, this.width / 2 - 12);
        panelX = this.width - panelW - 6;
        // the Recently played button left of the picker button
        recentW = this.font.width(recentLabel()) + 10;
        recentX = pickX - recentW - 4;
        // the playlist panel in the bottom left corner (its top depends on its height: playlistsY())
        playlistsX = 6;
        playlistsW = Math.min(150, this.width / 4);
        // the Radio and Computer buttons in the bottom right corner, Computer on the far right
        cornerY = this.height - BAR_H - 3;
        computerW = this.font.width(computerLabel()) + 10;
        computerX = this.width - computerW - 6;
        radioW = this.font.width(radioLabel()) + 10;
        radioX = computerX - radioW - 4;
        closeMenu(); // it was placed for the old window size

        // the search box in the top left corner. init() runs again on a resize and throws the old widgets away,
        // so the typed text is carried over into the new box.
        String typed = search != null ? search.getValue() : "";
        boolean focused = search != null && search.isFocused();
        search = new EditBox(this.font, 6, 3, Math.min(140, this.width / 3), BAR_H,
                Component.translatable("screen.icraft_music.fullscreen.search"));
        search.setHint(Component.translatable("screen.icraft_music.fullscreen.search"));
        search.setMaxLength(IpodScreen.SEARCH_MAX_LENGTH);
        search.setValue(typed);
        search.setResponder(this::searchChanged); // after setValue, so the old results stay as they are
        addRenderableWidget(search);
        if (focused) setFocused(search);
    }

    private Component pickerLabel() {
        return Component.translatable("screen.icraft_music.fullscreen.wallpaper").append(" ▾"); // a small ▾
    }

    private Component recentLabel() {
        return Component.translatable("screen.icraft_music.fullscreen.recent").append(" ▾");
    }

    private Component radioLabel() {
        return Component.translatable("screen.icraft_music.fullscreen.radio").append(" ▴"); // a small ▴: opens upwards
    }

    private Component computerLabel() {
        return Component.translatable("screen.icraft_music.fullscreen.computer").append(" ▴");
    }

    // =====================================================================
    // Drawing
    // =====================================================================

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // the wallpaper fills the screen if it is switched on and there is a picture; otherwise a dark background
        if (!(IpodSettings.wallpaper() && Wallpaper.draw(g, 0, 0, this.width, this.height, 0xB0))) {
            g.fill(0, 0, this.width, this.height, 0xF0101014);
        }
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // super.render draws the background and then the widgets (the search box)
        super.render(g, mouseX, mouseY, partialTick);
        drawTopStrip(g, mouseX, mouseY);

        if (!IpodPlayer.hasTrack()) {
            g.drawCenteredString(this.font, Component.translatable("screen.icraft_music.fullscreen.nothing"),
                    this.width / 2, this.height / 2 - 4, 0xFFFFFFFF);
        } else {
            drawCover(g, IpodPlayer.getNowPlayingCover(), IpodPlayer.getNowPlayingDisc());

            // the title twice as big: the pose (the drawing transform) is scaled, so all its coordinates are halved
            int textY = titleY();
            String title = fit(IpodPlayer.getNowPlaying().getString(), (this.width - 20) / 2);
            g.pose().pushPose();
            g.pose().translate(this.width / 2.0F, textY, 0);
            g.pose().scale(2.0F, 2.0F, 1.0F);
            g.drawCenteredString(this.font, title, 0, 0, 0xFFFFFFFF);
            g.pose().popPose();

            boolean muted = IpodMute.silences(IpodPlayer.playingIpod()); // the computer's app too (B21)
            if (muted) {
                // "Muted" can be clicked to unmute: white and underlined while the mouse is over it
                boolean hover = onMutedLine(mouseX, mouseY) && !overPanel(mouseX, mouseY);
                String text = mutedText();
                int x = this.width / 2 - this.font.width(text) / 2;
                g.drawString(this.font, text, x, subtitleY(), hover ? 0xFFFFFFFF : accent);
                if (hover) g.fill(x, subtitleY() + 9, x + this.font.width(text), subtitleY() + 10, 0xFFFFFFFF);
            } else {
                g.drawCenteredString(this.font, fit(IpodPlayer.getNowPlayingSubtitle().getString(), this.width - 20),
                        this.width / 2, subtitleY(), 0xFFAAAAAA);
            }

            drawTimeBar(g, mouseX, mouseY);
            drawButtons(g, mouseX, mouseY);
        }
        drawVolume(g);
        drawCornerButtons(g, mouseX, mouseY);

        // the drop-down panels last, so they lie on top of everything (also above a disc item: z 400)
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        drawPlaylists(g, mouseX, mouseY);
        drawOwn(g, mouseX, mouseY);
        drawResults(g, mouseX, mouseY);
        drawSongs(g, mouseX, mouseY);
        drawPicker(g, mouseX, mouseY);
        drawRecent(g, mouseX, mouseY);
        drawRadio(g, mouseX, mouseY);
        drawComputer(g, mouseX, mouseY);
        drawMenu(g, mouseX, mouseY, partialTick); // the right-click menu lies on top of the results
        g.pose().popPose();

        drawButtonTooltip(g, mouseX, mouseY);
    }

    // the title under the cover, and the album line (or "Muted") under the title
    private int titleY() {
        return coverY + coverSize + 8;
    }

    private int subtitleY() {
        return titleY() + 20;
    }

    private String mutedText() {
        return fit(Component.translatable("screen.icraft_music.ipod.muted").getString(), this.width - 20);
    }

    // over the "Muted" line (only while the playing iPod is muted for this player): a click there unmutes
    private boolean onMutedLine(double mouseX, double mouseY) {
        if (!IpodPlayer.hasTrack() || !IpodMute.silences(IpodPlayer.playingIpod())) return false;
        int half = this.font.width(mutedText()) / 2;
        return mouseX >= this.width / 2.0 - half - 2 && mouseX < this.width / 2.0 + half + 2
                && mouseY >= subtitleY() - 2 && mouseY < subtitleY() + 11;
    }

    // the hint "double-click here to go back" (only where it does not touch the search box or the buttons on the
    // right) and the Recently played and picker buttons
    private void drawTopStrip(GuiGraphics g, int mouseX, int mouseY) {
        Component back = Component.translatable("screen.icraft_music.fullscreen.back");
        int half = this.font.width(back) / 2;
        assert search != null;
        if (this.width / 2 - half > search.getX() + search.getWidth() + 6 && this.width / 2 + half < recentX - 6) {
            g.drawCenteredString(this.font, back, this.width / 2, (TOP_STRIP - 8) / 2, 0xFF888888);
        }
        boolean overRecentButton = onRecentButton(mouseX, mouseY);
        g.fill(recentX, 3, recentX + recentW, 3 + BAR_H, overRecentButton || recentOpen ? accent : 0x40FFFFFF);
        g.drawCenteredString(this.font, recentLabel(), recentX + recentW / 2, 3 + (BAR_H - 8) / 2, 0xFFFFFFFF);
        boolean hover = onPickerButton(mouseX, mouseY);
        g.fill(pickX, 3, pickX + pickW, 3 + BAR_H, hover || pickerOpen ? accent : 0x40FFFFFF);
        g.drawCenteredString(this.font, pickerLabel(), pickX + pickW / 2, 3 + (BAR_H - 8) / 2, 0xFFFFFFFF);
    }

    private void drawCover(GuiGraphics g, @Nullable Path cover, ItemStack disc) {
        ResourceLocation texture = cover != null ? CoverArt.get(cover) : null;
        g.fill(coverX - 2, coverY - 2, coverX + coverSize + 2, coverY + coverSize + 2, accent); // a frame in the iPod's colour
        if (texture != null) {
            g.blit(texture, coverX, coverY, coverSize, coverSize, 0, 0, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE);
            return;
        }
        g.fill(coverX, coverY, coverX + coverSize, coverY + coverSize, 0xFF2A2A2A);
        if (!disc.isEmpty()) { // a music disc: its item, scaled up (items are drawn 16 x 16)
            float scale = coverSize * 0.6F / 16.0F;
            g.pose().pushPose();
            g.pose().translate(coverX + coverSize * 0.2F, coverY + coverSize * 0.2F, 0);
            g.pose().scale(scale, scale, 1.0F);
            g.renderItem(disc, 0, 0);
            g.pose().popPose();
        }
    }

    // only when the source knows where it is and how long the track is (not a disc on a held iPod); a radio station
    // shows "LIVE" there instead
    private void drawTimeBar(GuiGraphics g, int mouseX, int mouseY) {
        if (IpodPlayer.isLive()) {
            g.drawCenteredString(this.font, Component.translatable("screen.icraft_music.radio.live_badge"), this.width / 2, barY, accent);
            return;
        }
        IpodPlayer.Timeline time = IpodPlayer.timeline();
        if (time == null) return;
        float done = (float) (time.seconds() / time.length());
        g.fill(barX, barY, barX + barW, barY + 3, 0x66FFFFFF);
        g.fill(barX, barY, barX + (int) (barW * done), barY + 3, accent);
        if (onTimeBar(mouseX, mouseY) && IpodPlayer.canSkipSeconds() && !IpodPlayer.isPaused()) {
            // where a click would jump to: a marker on the bar and its time under it, on a dark box over the
            // elapsed / remaining times (above the bar is the album line)
            int x = Mth.clamp(mouseX, barX, barX + barW - 1);
            g.fill(x, barY - 2, x + 1, barY + 5, 0xFFFFFFFF);
            String at = formatTime(time.length() * (x - barX) / barW);
            int w = this.font.width(at) + 4;
            int boxX = Mth.clamp(x - w / 2, barX, barX + barW - w);
            g.fill(boxX, barY + 4, boxX + w, barY + 14, 0xE0101010);
            g.drawString(this.font, at, boxX + 2, barY + 5, 0xFFFFFFFF, false);
        }
        g.drawString(this.font, formatTime(time.seconds()), barX, barY + 5, 0xFFAAAAAA, false);
        String left = "-" + formatTime(time.length() - time.seconds());
        g.drawString(this.font, left, barX + barW - this.font.width(left), barY + 5, 0xFFAAAAAA, false);
    }

    private void drawButtons(GuiGraphics g, int mouseX, int mouseY) {
        // a radio station or the computer's app (B21): our shuffle and repeat mean nothing there, so they are not shown
        boolean live = IpodPlayer.isLive() || IpodPlayer.isComputer();
        if (!live) drawButtonBack(g, shuffleX, mouseX, mouseY, false);
        drawButtonBack(g, prevX, mouseX, mouseY, hold == Hold.PREVIOUS);
        drawButtonBack(g, playX, mouseX, mouseY, false);
        drawButtonBack(g, nextX, mouseX, mouseY, hold == Hold.NEXT);
        if (!live) drawButtonBack(g, repeatX, mouseX, mouseY, false);

        int s = buttonSize;
        int iconH = s / 2 & ~1;          // the icon height, made even so the triangles have a sharp tip
        int half = iconH / 2;            // a triangle is half as wide as it is tall
        int top = buttonsY + (s - iconH) / 2;
        int skipW = 2 + 1 + half;        // bar + gap + triangle: centred in its button
        // previous: a bar, then a triangle pointing left
        int px = prevX + (s - skipW) / 2;
        g.fill(px, top, px + 2, top + iconH, 0xFFFFFFFF);
        triangle(g, px + 3, top, iconH, false);
        // next: a triangle pointing right, then a bar
        int nx = nextX + (s - skipW) / 2;
        triangle(g, nx, top, iconH, true);
        g.fill(nx + half + 1, top, nx + half + 3, top + iconH, 0xFFFFFFFF);
        // play (a triangle) while paused, pause (two bars) while playing
        if (IpodPlayer.isPaused() || !IpodPlayer.isPlaying()) {
            triangle(g, playX + (s - half) / 2, top, iconH, true);
        } else {
            int bar = Math.max(2, s / 8);
            g.fill(playX + s / 2 - bar - 1, top, playX + s / 2 - 1, top + iconH, 0xFFFFFFFF);
            g.fill(playX + s / 2 + 1, top, playX + s / 2 + bar + 1, top + iconH, 0xFFFFFFFF);
        }
        if (live) return;
        // shuffle and repeat: white while on, grey while off
        boolean shuffle = IpodSettings.shuffle();
        RepeatMode repeat = IpodSettings.repeat();
        drawPattern(g, SHUFFLE_ICON, shuffleX, shuffle ? 0xFFFFFFFF : 0xFF707070);
        drawPattern(g, REPEAT_ICON, repeatX, repeat != RepeatMode.OFF ? 0xFFFFFFFF : 0xFF707070);
        if (repeat == RepeatMode.ONE) { // a small "1" in the corner of the button
            g.drawString(this.font, "1", repeatX + s - 7, buttonsY + s - 9, accent, false);
        }
    }

    // a rounded-looking square behind a button; in the iPod's colour while the mouse is over it or it is held
    private void drawButtonBack(GuiGraphics g, int x, int mouseX, int mouseY, boolean held) {
        boolean lit = held || (onButton(x, mouseX, mouseY) && !overPanel(mouseX, mouseY));
        int color = lit ? accent : 0x40FFFFFF;
        g.fill(x + 1, buttonsY, x + buttonSize - 1, buttonsY + buttonSize, color);
        g.fill(x, buttonsY + 1, x + buttonSize, buttonsY + buttonSize - 1, color);
    }

    // A filled triangle 'h' pixels tall and h/2 wide, drawn as one 1-pixel line per row (GuiGraphics only fills
    // rectangles). 'right': the tip points right (play, next), else left (previous); x is its left edge.
    private static void triangle(GuiGraphics g, int x, int y, int h, boolean right) {
        int half = h / 2;
        for (int row = 0; row < h; row++) {
            int len = Math.min(row, h - 1 - row) + 1; // grows to the middle, then shrinks again
            int start = right ? x : x + half - len;   // a left-pointing triangle is flat on its right side
            g.fill(start, y + row, start + len, y + row + 1, 0xFFFFFFFF);
        }
    }

    // Two small pictures, '#' = a pixel. Shuffle: two lines that cross, each ending in an arrow to the right.
    private static final String[] SHUFFLE_ICON = {
            ".......#.",
            "##...####",
            "..#.#..#.",
            "...#.....",
            "..#.#..#.",
            "##...####",
            ".......#."};
    // Repeat: a loop with an arrow on its top edge.
    private static final String[] REPEAT_ICON = {
            ".....#...",
            "#######.#",
            "#....#..#",
            "#.......#",
            "#.......#",
            "#########"};

    // draws a pattern centred in the button at x, each '#' as a square of 'unit' pixels
    private void drawPattern(GuiGraphics g, String[] pattern, int x, int color) {
        int unit = Math.max(1, buttonSize * 5 / 8 / pattern[0].length());
        int w = pattern[0].length() * unit, h = pattern.length * unit;
        int left = x + (buttonSize - w) / 2, top = buttonsY + (buttonSize - h) / 2;
        for (int row = 0; row < pattern.length; row++) {
            for (int col = 0; col < pattern[row].length(); col++) {
                if (pattern[row].charAt(col) != '#') continue;
                int px = left + col * unit, py = top + row * unit;
                g.fill(px, py, px + unit, py + unit, color);
            }
        }
    }

    // "Shuffle: On" / "Repeat: List" over the two mode buttons, written like the Settings rows
    private void drawButtonTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (!IpodPlayer.hasTrack() || overPanel(mouseX, mouseY)) return;
        Component tip = null;
        boolean live = IpodPlayer.isLive() || IpodPlayer.isComputer();
        if (!live && onButton(shuffleX, mouseX, mouseY)) {
            tip = Component.translatable("screen.icraft_music.ipod.setting",
                    Component.translatable("screen.icraft_music.ipod.shuffle"),
                    Component.translatable(IpodSettings.shuffle() ? "screen.icraft_music.ipod.on" : "screen.icraft_music.ipod.off"));
        } else if (!live && onButton(repeatX, mouseX, mouseY)) {
            tip = Component.translatable("screen.icraft_music.ipod.setting",
                    Component.translatable("screen.icraft_music.ipod.repeat"),
                    Component.translatable("screen.icraft_music.ipod.repeat." + IpodSettings.repeat().name().toLowerCase(Locale.ROOT)));
        } else if (onMutedLine(mouseX, mouseY)) {
            tip = Component.translatable("screen.icraft_music.fullscreen.unmute");
        }
        if (tip != null) g.renderTooltip(this.font, tip, mouseX, mouseY);
    }

    private void drawVolume(GuiGraphics g) {
        float volume = IpodVolume.shown(); // in Computer mode the app's own; -1 = it cannot be set from here
        Component label = Component.translatable(volume < 0 ? "screen.icraft_music.fullscreen.volume_app"
                : "screen.icraft_music.fullscreen.volume");
        g.drawCenteredString(this.font, label, this.width / 2, volumeY - 10, 0xFF888888);
        g.fill(volumeX, volumeY, volumeX + volumeW, volumeY + 3, volume < 0 ? 0x33FFFFFF : 0x66FFFFFF);
        if (volume >= 0) g.fill(volumeX, volumeY, volumeX + (int) (volumeW * volume), volumeY + 3, 0xFFFFFFFF);
    }

    // ---- the search results, a list below the search box ----

    private boolean resultsShown() {
        return search != null && search.isFocused() && !search.getValue().isBlank();
    }

    private int resultsX() {
        assert search != null;
        return search.getX();
    }

    private int resultsW() {
        return Math.min(220, this.width - 12);
    }

    private int resultsY() {
        return 3 + BAR_H + 1;
    }

    private int resultRowsShown() {
        return Math.max(1, Math.min(RESULT_ROWS, results.size()));
    }

    private void drawResults(GuiGraphics g, int mouseX, int mouseY) {
        if (!resultsShown()) return;
        int x = resultsX(), y = resultsY(), w = resultsW();
        g.fill(x, y, x + w, y + resultRowsShown() * RESULT_H + 2, 0xF0202024);
        if (results.isEmpty()) {
            g.drawString(this.font, Component.translatable("screen.icraft_music.ipod.no_results"), x + 3, y + 2, 0xFFAAAAAA, false);
            return;
        }
        int hovered = resultAt(mouseX, mouseY);
        for (int row = 0; row < resultRowsShown(); row++) {
            int index = resultScroll + row;
            if (index >= results.size()) break;
            IpodScreen.SearchEntry entry = results.get(index);
            int rowY = y + 1 + row * RESULT_H;
            boolean lit = index == resultSelected || index == hovered;
            // the selected result in the same grey as the rows of My playlists and the menus
            if (lit) g.fill(x + 1, rowY, x + w - 1, rowY + RESULT_H, index == resultSelected ? HOVER : 0x40FFFFFF);
            // the tag ("Song", "Album", ...) on the right, the name in the room that is left
            String tag = Component.translatable("screen.icraft_music.ipod.result_" + entry.tag()).getString();
            int tagW = this.font.width(tag);
            g.drawString(this.font, tag, x + w - 3 - tagW, rowY + 2, 0xFFAAAAAA, false);
            g.drawString(this.font, fit(entry.label(), w - 9 - tagW), x + 3, rowY + 2, 0xFFFFFFFF, false);
        }
    }

    // the result under the mouse, or -1
    private int resultAt(double mouseX, double mouseY) {
        if (!resultsShown() || results.isEmpty()) return -1;
        int x = resultsX(), y = resultsY() + 1;
        if (mouseX < x || mouseX >= x + resultsW() || mouseY < y || mouseY >= y + resultRowsShown() * RESULT_H) return -1;
        int index = resultScroll + (int) ((mouseY - y) / RESULT_H);
        return index < results.size() ? index : -1;
    }

    private boolean overResults(double mouseX, double mouseY) {
        return resultsShown() && mouseX >= resultsX() && mouseX < resultsX() + resultsW()
                && mouseY >= resultsY() && mouseY < resultsY() + resultRowsShown() * RESULT_H + 2;
    }

    // ---- the wallpaper picker, a list below its button ----

    // the rows of the picker: every picture, then "None" (null)
    private List<Path> pickRows() {
        return Wallpaper.pictures();
    }

    private int pickRowCount() {
        return pickRows().size() + 1; // + "None"
    }

    private int pickRowsShown() {
        return Math.min(PICK_ROWS, pickRowCount());
    }

    private int pickY() {
        return 3 + BAR_H + 1;
    }

    private void drawPicker(GuiGraphics g, int mouseX, int mouseY) {
        if (!pickerOpen) return;
        List<Path> pictures = pickRows();
        int x = panelX, y = pickY(), w = panelW;
        int extra = pictures.isEmpty() ? 12 : 0; // room for the "put pictures into..." hint
        g.fill(x, y, x + w, y + extra + pickRowsShown() * PICK_H + 2, 0xF0202024);
        if (pictures.isEmpty()) {
            g.drawString(this.font, fit(Component.translatable("screen.icraft_music.fullscreen.wallpaper.empty").getString(), w - 6),
                    x + 3, y + 3, 0xFFAAAAAA, false);
        }
        Path chosen = IpodSettings.wallpaper() ? Wallpaper.find() : null;
        int hovered = pickAt(mouseX, mouseY);
        for (int row = 0; row < pickRowsShown(); row++) {
            int index = pickScroll + row;
            if (index >= pickRowCount()) break;
            Path picture = index < pictures.size() ? pictures.get(index) : null; // the last row is "None"
            int rowY = y + extra + 1 + row * PICK_H;
            boolean isChosen = picture == null ? !IpodSettings.wallpaper() : picture.equals(chosen);
            if (isChosen || index == hovered) {
                g.fill(x + 1, rowY, x + w - 1, rowY + PICK_H, isChosen ? accent : 0x40FFFFFF);
            }
            int textX = x + 3;
            if (picture != null) {
                // the thumbnail: CoverArt reads it in the background like an album cover (null until it is ready)
                ResourceLocation thumb = CoverArt.get(picture);
                if (thumb != null) {
                    g.blit(thumb, x + 2, rowY + 1, 16, 16, 0, 0, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE);
                } else {
                    g.fill(x + 2, rowY + 1, x + 18, rowY + 17, 0xFF3A3A3A);
                }
                textX = x + 21;
            }
            String name = picture != null ? picture.getFileName().toString()
                    : Component.translatable("screen.icraft_music.fullscreen.wallpaper.none").getString();
            g.drawString(this.font, fit(name, x + w - 3 - textX), textX, rowY + (PICK_H - 8) / 2, 0xFFFFFFFF, false);
        }
    }

    // the picker row under the mouse (the last one is "None"), or -1
    private int pickAt(double mouseX, double mouseY) {
        if (!pickerOpen) return -1;
        int y = pickY() + (pickRows().isEmpty() ? 12 : 0) + 1;
        if (mouseX < panelX || mouseX >= panelX + panelW || mouseY < y || mouseY >= y + pickRowsShown() * PICK_H) return -1;
        int index = pickScroll + (int) ((mouseY - y) / PICK_H);
        return index < pickRowCount() ? index : -1;
    }

    private boolean overPicker(double mouseX, double mouseY) {
        return pickerOpen && mouseX >= panelX && mouseX < panelX + panelW && mouseY >= pickY()
                && mouseY < pickY() + (pickRows().isEmpty() ? 12 : 0) + pickRowsShown() * PICK_H + 2;
    }

    private boolean onPickerButton(double mouseX, double mouseY) {
        return mouseX >= pickX && mouseX < pickX + pickW && mouseY >= 3 && mouseY < 3 + BAR_H;
    }

    // ---- Recently played, a list below its button (where the picker opens: only one of them is open) ----

    // the rows come from the iPod screen behind this one, which keeps them up to date
    private List<IpodScreen.RecentRow> recentRows() {
        return parent.recentList();
    }

    private Component noRecentText() {
        return Component.translatable("screen.icraft_music.ipod.no_recent");
    }

    // the panel's height: up to RECENT_ROWS rows, or the "Nothing played yet" text broken into lines
    private int recentPanelH() {
        List<IpodScreen.RecentRow> rows = recentRows();
        if (rows.isEmpty()) return this.font.split(noRecentText(), panelW - 6).size() * 10 + 4;
        return Math.min(RECENT_ROWS, rows.size()) * PICK_H + 2;
    }

    private void drawRecent(GuiGraphics g, int mouseX, int mouseY) {
        if (!recentOpen) return;
        List<IpodScreen.RecentRow> rows = recentRows();
        int x = panelX, y = pickY(), w = panelW;
        g.fill(x, y, x + w, y + recentPanelH(), 0xF0202024);
        if (rows.isEmpty()) {
            int lineY = y + 3;
            for (FormattedCharSequence line : this.font.split(noRecentText(), w - 6)) {
                g.drawString(this.font, line, x + 3, lineY, 0xFFAAAAAA, false);
                lineY += 10;
            }
            return;
        }
        int hovered = recentAt(mouseX, mouseY);
        for (int row = 0; row < RECENT_ROWS; row++) {
            int index = recentScroll + row;
            if (index >= rows.size()) break;
            IpodScreen.RecentRow recent = rows.get(index);
            int rowY = y + 1 + row * PICK_H;
            if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + PICK_H, accent);
            // the cover: CoverArt reads it in the background (a grey square until it is ready, or if there is none)
            ResourceLocation cover = recent.cover() != null ? CoverArt.get(recent.cover()) : null;
            if (cover != null) {
                g.blit(cover, x + 2, rowY + 1, 16, 16, 0, 0, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE);
            } else {
                g.fill(x + 2, rowY + 1, x + 18, rowY + 17, 0xFF3A3A3A);
            }
            // the tag ("Album", "Book", "Show") on the right, the name in the room that is left
            String tag = Component.translatable("screen.icraft_music.ipod.result_" + recent.tag()).getString();
            int tagW = this.font.width(tag);
            int textY = rowY + (PICK_H - 8) / 2;
            g.drawString(this.font, tag, x + w - 3 - tagW, textY, index == hovered ? 0xFFFFFFFF : 0xFFAAAAAA, false);
            g.drawString(this.font, fit(recent.name().getString(), w - 27 - tagW), x + 21, textY, 0xFFFFFFFF, false);
        }
    }

    // the Recently played row under the mouse, or -1
    private int recentAt(double mouseX, double mouseY) {
        if (!recentOpen) return -1;
        List<IpodScreen.RecentRow> rows = recentRows();
        int y = pickY() + 1;
        int shown = Math.min(RECENT_ROWS, rows.size());
        if (mouseX < panelX || mouseX >= panelX + panelW || mouseY < y || mouseY >= y + shown * PICK_H) return -1;
        int index = recentScroll + (int) ((mouseY - y) / PICK_H);
        return index < rows.size() ? index : -1;
    }

    private boolean overRecent(double mouseX, double mouseY) {
        return recentOpen && mouseX >= panelX && mouseX < panelX + panelW
                && mouseY >= pickY() && mouseY < pickY() + recentPanelH();
    }

    private boolean onRecentButton(double mouseX, double mouseY) {
        return mouseX >= recentX && mouseX < recentX + recentW && mouseY >= 3 && mouseY < 3 + BAR_H;
    }

    private boolean overPanel(double mouseX, double mouseY) {
        return overResults(mouseX, mouseY) || overSongs(mouseX, mouseY) || overPicker(mouseX, mouseY) || overRecent(mouseX, mouseY)
                || overPlaylists(mouseX, mouseY) || overRadio(mouseX, mouseY) || overComputer(mouseX, mouseY)
                || overOwn(mouseX, mouseY) || overMenu(mouseX, mouseY);
    }

    // ---- Radio and Computer (B20, B21): two buttons in the bottom right corner, their lists open upwards ----

    private void drawCornerButtons(GuiGraphics g, int mouseX, int mouseY) {
        boolean overRadio = onRadioButton(mouseX, mouseY);
        g.fill(radioX, cornerY, radioX + radioW, cornerY + BAR_H, overRadio || radioOpen ? accent : 0x40FFFFFF);
        g.drawCenteredString(this.font, radioLabel(), radioX + radioW / 2, cornerY + (BAR_H - 8) / 2, 0xFFFFFFFF);
        boolean overComputer = onComputerButton(mouseX, mouseY);
        g.fill(computerX, cornerY, computerX + computerW, cornerY + BAR_H, overComputer || computerOpen ? accent : 0x40FFFFFF);
        g.drawCenteredString(this.font, computerLabel(), computerX + computerW / 2, cornerY + (BAR_H - 8) / 2, 0xFFFFFFFF);
    }

    private boolean onRadioButton(double mouseX, double mouseY) {
        return mouseX >= radioX && mouseX < radioX + radioW && mouseY >= cornerY && mouseY < cornerY + BAR_H;
    }

    private boolean onComputerButton(double mouseX, double mouseY) {
        return mouseX >= computerX && mouseX < computerX + computerW && mouseY >= cornerY && mouseY < cornerY + BAR_H;
    }

    // how many rows of a corner panel fit: up to CORNER_ROWS, and never higher than the room above the buttons
    private int cornerRowsShown(int rows) {
        int room = Math.max(1, (cornerY - 1 - TOP_STRIP - 2) / PICK_H);
        return Math.min(rows, Math.min(CORNER_ROWS, room));
    }

    // a corner panel's height: its rows, or the text it shows instead when it has none, broken into lines
    private int cornerPanelH(int rows, Component emptyText) {
        if (rows == 0) return this.font.split(emptyText, panelW - 6).size() * 10 + 4;
        return cornerRowsShown(rows) * PICK_H + 2;
    }

    // the top of a corner panel: it ends just above the buttons
    private int cornerPanelY(int rows, Component emptyText) {
        return cornerY - 1 - cornerPanelH(rows, emptyText);
    }

    private void drawEmptyText(GuiGraphics g, Component text, int x, int y) {
        int lineY = y + 3;
        for (FormattedCharSequence line : this.font.split(text, panelW - 6)) {
            g.drawString(this.font, line, x + 3, lineY, 0xFFAAAAAA, false);
            lineY += 10;
        }
    }

    // a 16 px thumbnail at the start of a row: CoverArt reads it in the background (grey until ready, or without one)
    private void drawThumb(GuiGraphics g, @Nullable Path picture, int x, int y) {
        ResourceLocation thumb = picture != null ? CoverArt.get(picture) : null;
        if (thumb != null) {
            g.blit(thumb, x, y, 16, 16, 0, 0, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE, CoverArt.SIZE);
        } else {
            g.fill(x, y, x + 16, y + 16, 0xFF3A3A3A);
        }
    }

    // the row under the mouse in a corner panel with this many rows and this scroll, or -1
    private int cornerRowAt(double mouseX, double mouseY, int rows, int scroll, Component emptyText) {
        if (rows == 0) return -1;
        int y = cornerPanelY(rows, emptyText) + 1;
        if (mouseX < panelX || mouseX >= panelX + panelW || mouseY < y || mouseY >= y + cornerRowsShown(rows) * PICK_H) return -1;
        int index = scroll + (int) ((mouseY - y) / PICK_H);
        return index < rows ? index : -1;
    }

    private boolean overCornerPanel(double mouseX, double mouseY, int rows, Component emptyText) {
        int y = cornerPanelY(rows, emptyText);
        return mouseX >= panelX && mouseX < panelX + panelW && mouseY >= y && mouseY < y + cornerPanelH(rows, emptyText);
    }

    // -- Radio: the stations of ipod/radio/ and the config (the iPod screen behind this one reads and plays them) --

    private Component noRadioText() {
        return Component.translatable("screen.icraft_music.ipod.no_radio");
    }

    private void drawRadio(GuiGraphics g, int mouseX, int mouseY) {
        if (!radioOpen) return;
        int x = panelX, y = cornerPanelY(stations.size(), noRadioText()), w = panelW;
        g.fill(x, y, x + w, y + cornerPanelH(stations.size(), noRadioText()), 0xF0202024);
        if (stations.isEmpty()) {
            drawEmptyText(g, noRadioText(), x, y);
            return;
        }
        String playing = IpodPlayer.playingStationUrl();
        int hovered = radioAt(mouseX, mouseY);
        for (int row = 0; row < cornerRowsShown(stations.size()); row++) {
            int index = radioScroll + row;
            if (index >= stations.size()) break;
            RadioStation station = stations.get(index);
            int rowY = y + 1 + row * PICK_H;
            if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + PICK_H, accent);
            drawThumb(g, station.cover(), x + 2, rowY + 1);
            int textY = rowY + (PICK_H - 8) / 2;
            int room = w - 24;
            if (station.url().equals(playing)) { // "On air" on the right of the one that plays
                String onAir = Component.translatable("screen.icraft_music.radio.on_air").getString();
                int onAirW = this.font.width(onAir);
                g.drawString(this.font, onAir, x + w - 3 - onAirW, textY, index == hovered ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                room -= onAirW + 3;
            }
            g.drawString(this.font, fit(station.name(), room), x + 21, textY, 0xFFFFFFFF, false);
        }
    }

    private int radioAt(double mouseX, double mouseY) {
        return radioOpen ? cornerRowAt(mouseX, mouseY, stations.size(), radioScroll, noRadioText()) : -1;
    }

    private boolean overRadio(double mouseX, double mouseY) {
        return radioOpen && overCornerPanel(mouseX, mouseY, stations.size(), noRadioText());
    }

    // -- Computer: the music apps found on the computer, read live (the iPod screen's tick sleeps under this view) --

    private List<MediaApp> computerApps() {
        return ComputerRemote.apps();
    }

    // the apps, then "Stop remote" while Computer mode is on
    private int computerRows() {
        return computerApps().size() + (ComputerRemote.isActive() ? 1 : 0);
    }

    private Component noComputerText() {
        return Component.translatable(IpodScreen.computerEmptyKey());
    }

    private void drawComputer(GuiGraphics g, int mouseX, int mouseY) {
        if (!computerOpen) return;
        List<MediaApp> apps = computerApps();
        int rows = computerRows();
        int x = panelX, y = cornerPanelY(rows, noComputerText()), w = panelW;
        g.fill(x, y, x + w, y + cornerPanelH(rows, noComputerText()), 0xF0202024);
        if (rows == 0) {
            drawEmptyText(g, noComputerText(), x, y);
            return;
        }
        MediaApp controlled = ComputerRemote.isActive() ? ComputerRemote.current() : null;
        int hovered = computerAt(mouseX, mouseY);
        for (int row = 0; row < cornerRowsShown(rows); row++) {
            int index = computerScroll + row;
            if (index >= rows) break;
            int rowY = y + 1 + row * PICK_H;
            int textY = rowY + (PICK_H - 8) / 2;
            if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + PICK_H, accent);
            if (index >= apps.size()) { // the last row: Computer mode off
                g.drawString(this.font, fit(Component.translatable("screen.icraft_music.computer.stop").getString(), w - 6),
                        x + 3, textY, 0xFFFFFFFF, false);
                continue;
            }
            MediaApp app = apps.get(index);
            NowPlaying now = app.now();
            drawThumb(g, ComputerCovers.get(now.artUrl()), x + 2, rowY + 1);
            String label = now.title().isEmpty() ? app.name() : app.name() + ": " + now.title();
            if (controlled != null && controlled.id().equals(app.id())) label = "\u00BB " + label; // the one the iPod controls
            // the state ("Playing", "Paused", ...) on the right, the name in the room that is left
            String tag = Component.translatable("screen.icraft_music.computer." + now.status().name().toLowerCase(Locale.ROOT)).getString();
            int tagW = this.font.width(tag);
            g.drawString(this.font, tag, x + w - 3 - tagW, textY, index == hovered ? 0xFFFFFFFF : 0xFFAAAAAA, false);
            g.drawString(this.font, fit(label, w - 27 - tagW), x + 21, textY, 0xFFFFFFFF, false);
        }
    }

    private int computerAt(double mouseX, double mouseY) {
        return computerOpen ? cornerRowAt(mouseX, mouseY, computerRows(), computerScroll, noComputerText()) : -1;
    }

    private boolean overComputer(double mouseX, double mouseY) {
        return computerOpen && overCornerPanel(mouseX, mouseY, computerRows(), noComputerText());
    }

    // -- My playlists (B31): a list on the left, centred, like the app's playlists below it. The rows come from the
    // iPod screen behind this one. Hidden while the search results show (they would overlap in a small window). --

    private List<IpodScreen.PlaylistRow> ownRows() {
        return parent.playlistList();
    }

    private boolean ownShown() {
        return !leftPanelShown();
    }

    // the search results or a playlist's songs show below the search box: the lists on the left make room
    private boolean leftPanelShown() {
        return resultsShown() || songsShown();
    }

    private List<FormattedCharSequence> noOwnLines() {
        return this.font.split(Component.translatable("screen.icraft_music.ipod.no_playlists"), playlistsW - 6);
    }

    // the room the list may use: below the search box, and above the app's playlists when they show
    private int ownRoomTop() {
        return 3 + BAR_H + 6;
    }

    private int ownRoomBottom() {
        boolean appList = !shownPlaylists().isEmpty() || playlistHintShown();
        return appList ? playlistsY() - 5 : this.height - 3;
    }

    // up to PLAYLIST_ROWS, and never more than fit into the room (a header line, the rows)
    private int ownRowsShown() {
        int room = Math.max(1, (ownRoomBottom() - ownRoomTop() - 14) / RESULT_H);
        return Math.min(ownRows().size(), Math.min(PLAYLIST_ROWS, room));
    }

    // the panel: a header line, then the rows (or the "No playlists yet" text)
    private int ownH() {
        if (ownRows().isEmpty()) return 12 + noOwnLines().size() * 10 + 2;
        return 12 + ownRowsShown() * RESULT_H + 2;
    }

    // centred on the screen, but kept inside its room
    private int ownY() {
        int y = (this.height - ownH()) / 2;
        return Math.max(ownRoomTop(), Math.min(y, ownRoomBottom() - ownH()));
    }

    private void drawOwn(GuiGraphics g, int mouseX, int mouseY) {
        if (!ownShown()) return;
        List<IpodScreen.PlaylistRow> rows = ownRows();
        int x = playlistsX, y = ownY(), w = playlistsW;
        g.fill(x, y, x + w, y + ownH(), 0xC0202024);
        g.drawString(this.font, fit(Component.translatable("screen.icraft_music.fullscreen.own_playlists").getString(), w - 6),
                x + 3, y + 2, 0xFF888888, false);
        if (rows.isEmpty()) {
            int lineY = y + 13;
            for (FormattedCharSequence line : noOwnLines()) {
                g.drawString(this.font, line, x + 3, lineY, 0xFFAAAAAA, false);
                lineY += 10;
            }
        } else {
            int hovered = ownAt(mouseX, mouseY);
            String playing = parent.playingPlaylist(); // the one that plays now gets a », like the app's
            for (int row = 0; row < ownRowsShown(); row++) {
                int index = ownScroll + row;
                if (index >= rows.size()) break;
                IpodScreen.PlaylistRow playlist = rows.get(index);
                int rowY = y + 12 + row * RESULT_H;
                if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + RESULT_H, HOVER);
                // the number of songs on the right, the name in the room that is left
                String count = String.valueOf(playlist.size());
                int countW = this.font.width(count);
                g.drawString(this.font, count, x + w - 3 - countW, rowY + 2, index == hovered ? 0xFFFFFFFF : 0xFF888888, false);
                String name = playlist.name().equalsIgnoreCase(playing) ? "\u00BB " + playlist.name() : playlist.name();
                g.drawString(this.font, fit(name, w - 9 - countW), x + 3, rowY + 2, 0xFFFFFFFF, false);
            }
        }
        // the app's playlists below: a line in the iPod's colour between the two lists
        if (!shownPlaylists().isEmpty() || playlistHintShown()) {
            int lineY = (y + ownH() + playlistsY()) / 2;
            g.fill(x, lineY, x + w, lineY + 1, accent);
        }
    }

    // the playlist under the mouse, or -1
    private int ownAt(double mouseX, double mouseY) {
        List<IpodScreen.PlaylistRow> rows = ownRows();
        if (!ownShown() || rows.isEmpty()) return -1;
        int y = ownY() + 12;
        if (mouseX < playlistsX || mouseX >= playlistsX + playlistsW || mouseY < y || mouseY >= y + ownRowsShown() * RESULT_H) return -1;
        int index = ownScroll + (int) ((mouseY - y) / RESULT_H);
        return index < rows.size() ? index : -1;
    }

    private boolean overOwn(double mouseX, double mouseY) {
        return ownShown() && mouseX >= playlistsX && mouseX < playlistsX + playlistsW
                && mouseY >= ownY() && mouseY < ownY() + ownH();
    }

    // ---- a playlist's songs (B31): opened with "Show songs" on one of My playlists, in the search results' place.
    // A click plays the playlist from that song, a right-click opens the song's menu, the header (or Esc) closes it. ----

    @Nullable
    private IpodScreen.PlaylistRow songsList() {
        if (songsOf == null) return null;
        for (IpodScreen.PlaylistRow row : ownRows()) {
            if (row.name().equalsIgnoreCase(songsOf)) return row;
        }
        return null;
    }

    private boolean songsShown() {
        return !resultsShown() && songsList() != null;
    }

    private final Marquee.Line songLine = new Marquee.Line(); // the song under the mouse, when its title is too long

    private void showSongs(String playlist) {
        songsOf = playlist;
        songsScroll = 0;
    }

    private int songRowsShown(IpodScreen.PlaylistRow list) {
        return Math.max(1, Math.min(RESULT_ROWS, list.size()));
    }

    // a header line (the playlist's name, a click closes the list), then the songs
    private int songsH(IpodScreen.PlaylistRow list) {
        return 12 + songRowsShown(list) * RESULT_H + 2;
    }

    private void drawSongs(GuiGraphics g, int mouseX, int mouseY) {
        IpodScreen.PlaylistRow list = songsShown() ? songsList() : null;
        if (list == null) return;
        int x = resultsX(), y = resultsY(), w = resultsW();
        g.fill(x, y, x + w, y + songsH(list), 0xF0202024);
        int headColor = onSongsHeader(mouseX, mouseY) ? 0xFFFFFFFF : 0xFF888888;
        g.drawString(this.font, fit("\u2039 " + list.name(), w - 6), x + 3, y + 2, headColor, false);
        if (list.size() == 0) {
            g.drawString(this.font, Component.translatable("screen.icraft_music.ipod.playlist_empty"), x + 3, y + 14, 0xFFAAAAAA, false);
            return;
        }
        int hovered = songAt(mouseX, mouseY);
        for (int row = 0; row < songRowsShown(list); row++) {
            int index = songsScroll + row;
            if (index >= list.size()) break;
            int rowY = y + 12 + row * RESULT_H;
            if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + RESULT_H, HOVER);
            // the song's album on the right (at most a third of the row), the name in the room that is left
            String album = fit(list.songAlbum(index).getString(), w / 3);
            int albumW = this.font.width(album);
            g.drawString(this.font, album, x + w - 3 - albumW, rowY + 2, index == hovered ? 0xFFFFFFFF : 0xFF888888, false);
            String name = list.songName(index).getString();
            if (index == hovered) { // a long title under the mouse slides through its row
                songLine.draw(g, this.font, name, x + 3, rowY + 2, w - 9 - albumW, 0xFFFFFFFF, false);
            } else {
                g.drawString(this.font, fit(name, w - 9 - albumW), x + 3, rowY + 2, 0xFFFFFFFF, false);
            }
        }
    }

    // the song under the mouse (its shown row in the playlist), or -1
    private int songAt(double mouseX, double mouseY) {
        IpodScreen.PlaylistRow list = songsShown() ? songsList() : null;
        if (list == null || list.size() == 0) return -1;
        int x = resultsX(), y = resultsY() + 12;
        if (mouseX < x || mouseX >= x + resultsW() || mouseY < y || mouseY >= y + songRowsShown(list) * RESULT_H) return -1;
        int index = songsScroll + (int) ((mouseY - y) / RESULT_H);
        return index < list.size() ? index : -1;
    }

    private boolean onSongsHeader(double mouseX, double mouseY) {
        return songsShown() && mouseX >= resultsX() && mouseX < resultsX() + resultsW()
                && mouseY >= resultsY() && mouseY < resultsY() + 12;
    }

    private boolean overSongs(double mouseX, double mouseY) {
        IpodScreen.PlaylistRow list = songsShown() ? songsList() : null;
        return list != null && mouseX >= resultsX() && mouseX < resultsX() + resultsW()
                && mouseY >= resultsY() && mouseY < resultsY() + songsH(list);
    }

    // ---- the right-click menu (B31): a list of rows at the mouse; "New playlist..." and "Rename" turn it into a
    // name box ----

    private int menuW() {
        return Math.min(MENU_W, this.width - 12);
    }

    private int menuRowCount() {
        return menuRows == null ? 0 : menuRows.size();
    }

    private int menuRowsShown() {
        return Math.min(MENU_ROWS, menuRowCount());
    }

    // the rows; or, while a name is typed: a "Name:" line, the box, and the reason a name was refused
    private int menuH() {
        if (nameBox != null) return 12 + BAR_H + 3 + (nameError != null ? 11 : 0);
        return menuRowsShown() * RESULT_H + 2;
    }

    // opens the menu at the mouse, kept inside the window
    private void openMenu(List<MenuRow> rows, double mouseX, double mouseY) {
        messageUntil = 0;
        menuX = (int) mouseX;
        menuY = (int) mouseY;
        setMenuRows(rows);
    }

    // shows other rows in the same menu (Delete's "Cancel / Delete", "Add to playlist...")
    private void setMenuRows(List<MenuRow> rows) {
        menuRows = rows;
        nameBox = null;
        nameDone = null;
        nameError = null;
        menuScroll = 0;
        keepMenuInside();
    }

    private void keepMenuInside() {
        menuX = Mth.clamp(menuX, 6, Math.max(6, this.width - menuW() - 6));
        menuY = Mth.clamp(menuY, 3, Math.max(3, this.height - menuH() - 3));
    }

    private void closeMenu() {
        menuRows = null;
        nameBox = null;
        nameDone = null;
        nameError = null;
    }

    private void showMessage(Component text) {
        menuMessage = text;
        messageUntil = text.getString().isEmpty() ? 0 : Util.getMillis() + MESSAGE_MS;
    }

    // turns the menu into a name box; 'start' is already typed in it (Rename), 'done' runs on Enter
    private void askName(String start, Function<String, IpodScreen.NameResult> done) {
        nameError = null;
        nameDone = done;
        nameBox = new EditBox(this.font, 0, 0, menuW() - 4, BAR_H,
                Component.translatable("screen.icraft_music.ipod.playlist.name"));
        nameBox.setMaxLength(SongPlaylists.MAX_NAME_LENGTH);
        nameBox.setValue(start);
        nameBox.setResponder(text -> nameError = null);
        nameBox.setFocused(true); // the box is not one of the screen's widgets: the keys are handed to it by hand
        keepMenuInside();
        nameBox.setPosition(menuX + 2, menuY + 12);
    }

    private void drawMenu(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (menuRows == null) {
            if (Util.getMillis() < messageUntil) { // what the last choice did, where the menu was
                int w = this.font.width(menuMessage) + 6;
                g.fill(menuX, menuY, menuX + w, menuY + 12, 0xF0202024);
                g.renderOutline(menuX, menuY, w, 12, accent);
                g.drawString(this.font, menuMessage, menuX + 3, menuY + 2, 0xFFFFFFFF, false);
            }
            return;
        }
        int x = menuX, y = menuY, w = menuW();
        g.fill(x, y, x + w, y + menuH(), 0xF0202024);
        g.renderOutline(x, y, w, menuH(), accent);
        if (nameBox != null) {
            g.drawString(this.font, Component.translatable("screen.icraft_music.ipod.playlist.name"), x + 3, y + 2, 0xFFAAAAAA, false);
            nameBox.render(g, mouseX, mouseY, partialTick);
            if (nameError != null) {
                g.drawString(this.font, fit(nameError.getString(), w - 6), x + 3, y + 12 + BAR_H + 2, 0xFFFF7777, false);
            }
            return;
        }
        int hovered = menuAt(mouseX, mouseY);
        for (int row = 0; row < menuRowsShown(); row++) {
            int index = menuScroll + row;
            if (index >= menuRowCount()) break;
            int rowY = y + 1 + row * RESULT_H;
            if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + RESULT_H, HOVER);
            g.drawString(this.font, fit(menuRows.get(index).label().getString(), w - 6), x + 3, rowY + 2, 0xFFFFFFFF, false);
        }
    }

    // the menu row under the mouse, or -1 (none while a name is typed)
    private int menuAt(double mouseX, double mouseY) {
        if (menuRows == null || nameBox != null) return -1;
        int y = menuY + 1;
        if (mouseX < menuX || mouseX >= menuX + menuW() || mouseY < y || mouseY >= y + menuRowsShown() * RESULT_H) return -1;
        int index = menuScroll + (int) ((mouseY - y) / RESULT_H);
        return index < menuRowCount() ? index : -1;
    }

    private boolean overMenu(double mouseX, double mouseY) {
        return menuRows != null && mouseX >= menuX && mouseX < menuX + menuW()
                && mouseY >= menuY && mouseY < menuY + menuH();
    }

    // a row was clicked: it does its thing (which may close the menu, change its rows or open the name box)
    private void pickMenuRow(int index) {
        if (menuRows == null || index < 0 || index >= menuRows.size()) return;
        menuRows.get(index).run().run();
    }

    // Enter in the name box: the name goes to what opened the box; if it is refused the box stays with the reason
    private void submitName() {
        if (nameBox == null || nameDone == null) return;
        IpodScreen.NameResult result = nameDone.apply(nameBox.getValue());
        if (!result.ok()) {
            nameError = result.message();
            keepMenuInside();
            return;
        }
        showMessage(result.message());
        closeMenu();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("screen.icraft_music.ipod." + key, args);
    }

    // "New playlist..." and one "Add to <name>" per playlist, for a song
    private List<MenuRow> addToMenu(Path song) {
        List<MenuRow> rows = new ArrayList<>();
        rows.add(new MenuRow(text("playlist.new"), () -> askName("", name -> parent.createPlaylistWith(song, name))));
        for (IpodScreen.PlaylistRow playlist : ownRows()) {
            String name = playlist.name();
            rows.add(new MenuRow(text("playlist.add_to", name), () -> {
                showMessage(parent.addSongTo(song, name));
                closeMenu();
            }));
        }
        return rows;
    }

    // Rename and Delete (Cancel first), for one of My playlists (a left click shows its songs)
    private List<MenuRow> ownMenu(String playlist) {
        return List.of(
                new MenuRow(text("playlist.rename"), () -> askName(playlist, name -> {
                    IpodScreen.NameResult result = parent.renamePlaylist(playlist, name);
                    if (result.ok() && playlist.equalsIgnoreCase(songsOf)) songsOf = SongPlaylists.cleanName(name);
                    return result;
                })),
                new MenuRow(text("playlist.delete"), () -> setMenuRows(List.of(
                        new MenuRow(text("reset_cancel"), this::closeMenu),
                        new MenuRow(text("playlist.delete_confirm", playlist), () -> {
                            showMessage(parent.deletePlaylist(playlist));
                            closeMenu();
                        })))));
    }

    // Move up, Move down, Remove and Add to playlist..., for a song in a playlist ('row' = its shown row)
    private List<MenuRow> songMenu(IpodScreen.PlaylistRow list, int row) {
        String playlist = list.name();
        List<MenuRow> rows = new ArrayList<>();
        if (row > 0) {
            rows.add(new MenuRow(text("playlist.move_up"), () -> {
                parent.moveSong(playlist, row, -1);
                closeMenu();
            }));
        }
        if (row < list.size() - 1) {
            rows.add(new MenuRow(text("playlist.move_down"), () -> {
                parent.moveSong(playlist, row, 1);
                closeMenu();
            }));
        }
        rows.add(new MenuRow(text("playlist.remove"), () -> {
            parent.removeSong(playlist, row);
            closeMenu();
        }));
        Path song = list.song(row);
        if (song != null) rows.add(new MenuRow(text("playlist.add_other"), () -> setMenuRows(addToMenu(song))));
        return rows;
    }

    // ---- the computer app's playlists (B21): a list in the bottom left corner, only when the app offers playlists ----

    // the playlists to show (the app's shortcuts first, then its own): none outside Computer mode, while the search
    // results show (in a small window they would overlap), or when the app has none
    private List<Playlist> shownPlaylists() {
        if (!IpodPlayer.isComputer() || leftPanelShown()) return List.of();
        return ComputerRemote.playlists();
    }

    // Spotify without a shortcut file: instead of rows, the panel says where the links go
    private boolean playlistHintShown() {
        return IpodPlayer.isComputer() && !leftPanelShown() && shownPlaylists().isEmpty() && ComputerRemote.shortcutHint();
    }

    private List<FormattedCharSequence> playlistHintLines() {
        return this.font.split(Component.translatable("screen.icraft_music.fullscreen.playlists_hint"), playlistsW - 6);
    }

    // up to PLAYLIST_ROWS, and never more than fit between the search box and the bottom of the screen
    private int playlistRowsShown() {
        int room = Math.max(1, (this.height - 3 - 14 - (3 + BAR_H + 6)) / RESULT_H);
        return Math.min(shownPlaylists().size(), Math.min(PLAYLIST_ROWS, room));
    }

    // the panel stands on the bottom edge (level with the Radio and Computer buttons on the right), so it does not
    // look like part of the search, which only searches your own music
    private int playlistsY() {
        return this.height - 3 - playlistsH();
    }

    // the panel: a header line, then the rows (or the hint's lines)
    private int playlistsH() {
        if (playlistHintShown()) return 12 + playlistHintLines().size() * 10 + 2;
        return 12 + playlistRowsShown() * RESULT_H + 2;
    }

    private void drawPlaylists(GuiGraphics g, int mouseX, int mouseY) {
        List<Playlist> list = shownPlaylists();
        boolean hint = playlistHintShown();
        if (list.isEmpty() && !hint) return;
        int x = playlistsX, y = playlistsY(), w = playlistsW;
        g.fill(x, y, x + w, y + playlistsH(), 0xC0202024);
        g.drawString(this.font, fit(Component.translatable("screen.icraft_music.fullscreen.playlists").getString(), w - 6),
                x + 3, y + 2, 0xFF888888, false);
        if (hint) {
            int lineY = y + 13;
            for (FormattedCharSequence line : playlistHintLines()) {
                g.drawString(this.font, line, x + 3, lineY, 0xFFAAAAAA, false);
                lineY += 10;
            }
            return;
        }
        int hovered = playlistAt(mouseX, mouseY);
        String active = ComputerRemote.activePlaylistId(); // the one the app plays now gets a »
        String activeShortcut = ComputerRemote.activeShortcutId(); // a shortcut: the one clicked, as far as the game can tell
        for (int row = 0; row < playlistRowsShown(); row++) {
            int index = playlistScroll + row;
            if (index >= list.size()) break;
            Playlist playlist = list.get(index);
            int rowY = y + 12 + row * RESULT_H;
            if (index == hovered) g.fill(x + 1, rowY, x + w - 1, rowY + RESULT_H, HOVER);
            boolean playing = playlist.id().equals(playlist.shortcut() ? activeShortcut : active);
            String name = playing ? "\u00BB " + playlist.name() : playlist.name();
            g.drawString(this.font, fit(name, w - 6), x + 3, rowY + 2, 0xFFFFFFFF, false);
        }
    }

    // the playlist under the mouse, or -1
    private int playlistAt(double mouseX, double mouseY) {
        List<Playlist> list = shownPlaylists();
        int y = playlistsY() + 12;
        if (list.isEmpty() || mouseX < playlistsX || mouseX >= playlistsX + playlistsW
                || mouseY < y || mouseY >= y + playlistRowsShown() * RESULT_H) return -1;
        int index = playlistScroll + (int) ((mouseY - y) / RESULT_H);
        return index < list.size() ? index : -1;
    }

    private boolean overPlaylists(double mouseX, double mouseY) {
        return (!shownPlaylists().isEmpty() || playlistHintShown()) && mouseX >= playlistsX && mouseX < playlistsX + playlistsW
                && mouseY >= playlistsY() && mouseY < playlistsY() + playlistsH();
    }

    private static String formatTime(double seconds) {
        int total = (int) Math.max(0, seconds);
        int h = total / 3600, m = (total / 60) % 60, sec = total % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    private String fit(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) return text;
        return this.font.plainSubstrByWidth(text, maxWidth - this.font.width("...")) + "...";
    }

    // =====================================================================
    // Search, picker and hold
    // =====================================================================

    // the search box's responder: runs at every typed or deleted letter
    private void searchChanged(String text) {
        closeMenu(); // its song may no longer be among the results
        if (!text.isBlank()) songsOf = null; // the results take the songs' place
        results = parent.searchFor(text);
        resultSelected = 0;
        resultScroll = 0;
    }

    // plays a result (the iPod screen behind this one does it, so the iPod is left on that list), then empties
    // the box and takes the keyboard focus away from it, so Space and the arrows control the music again
    private void playResult(int index) {
        if (index < 0 || index >= results.size()) return;
        parent.playSearchResult(results.get(index));
        assert search != null;
        search.setValue(""); // the responder empties the results
        setFocused(null);
    }

    private void moveResult(int step) {
        if (results.isEmpty()) return;
        resultSelected = Mth.clamp(resultSelected + step, 0, results.size() - 1);
        if (resultSelected < resultScroll) resultScroll = resultSelected;
        if (resultSelected >= resultScroll + RESULT_ROWS) resultScroll = resultSelected - RESULT_ROWS + 1;
    }

    // only one panel at a time: they open in the same place on the right
    private void closePanels() {
        pickerOpen = false;
        recentOpen = false;
        radioOpen = false;
        computerOpen = false;
    }

    private void togglePicker() {
        boolean open = !pickerOpen;
        closePanels();
        pickerOpen = open;
        pickScroll = 0;
        if (pickerOpen) Wallpaper.refresh(); // new or removed pictures show up
    }

    private void pick(int index) {
        List<Path> pictures = pickRows();
        IpodSettings.chooseWallpaper(index < pictures.size() ? pictures.get(index).getFileName().toString() : null);
    }

    private void toggleRecent() {
        boolean open = !recentOpen;
        closePanels();
        recentOpen = open;
        recentScroll = 0;
    }

    // the stations are read again each time the panel opens (the folder and the config may have changed)
    private void toggleRadio() {
        boolean open = !radioOpen;
        closePanels();
        radioOpen = open;
        radioScroll = 0;
        if (open) stations = parent.radioStations();
    }

    private void toggleComputer() {
        boolean open = !computerOpen;
        closePanels();
        computerOpen = open;
        computerScroll = 0;
        if (open) ComputerRemote.keepAwake(); // starts asking the computer at once
    }

    // a station plays through the iPod screen behind this one (in the ears, or at the player's dock)
    private void playStation(int index) {
        if (index < 0 || index >= stations.size()) return;
        parent.playStation(index);
        radioOpen = false;
    }

    // an app = the iPod controls it from now on; the last row ("Stop remote") = Computer mode off
    private void pickComputerRow(int index) {
        List<MediaApp> apps = computerApps();
        if (index < 0) return;
        if (index < apps.size()) parent.pickComputerApp(apps.get(index));
        else if (ComputerRemote.isActive()) ComputerRemote.deactivate();
        computerOpen = false;
    }

    // plays a Recently played row through the iPod screen behind this one (so the iPod is left on that list, like
    // a search result) and closes the panel
    private void playRecent(int index) {
        List<IpodScreen.RecentRow> rows = recentRows();
        if (index < 0 || index >= rows.size()) return;
        parent.playRecent(rows.get(index));
        recentOpen = false;
    }

    private void startHold(Hold which) {
        hold = which;
        holdStart = Util.getMillis();
        holdLastStep = holdStart;
        holdSkipped = false;
    }

    // the button or key was let go: a quick press changes track, after a hold that skipped nothing more happens
    private void endHold() {
        if (!holdSkipped) {
            if (hold == Hold.PREVIOUS) IpodPlayer.previous();
            else if (hold == Hold.NEXT) IpodPlayer.next();
        }
        hold = Hold.NONE;
    }

    @Override
    public void tick() {
        if (IpodPlayer.isComputer()) ComputerRemote.wantPlaylists(); // keeps the app's playlists fresh (B21)
        if (computerOpen) { // keep asking the computer while its panel is open
            ComputerRemote.keepAwake();
            if (computerApps().isEmpty() && ComputerRemote.state() == ComputerRemote.State.READY) IpodScreen.sendFlatpakHint();
        }
        // previous or next held down: skip back or ahead 10 seconds every 400 ms, after the first 400 ms
        if (hold != Hold.NONE && IpodPlayer.canSkipSeconds()) {
            long now = Util.getMillis();
            if (now - holdStart >= HOLD_START_MS && now - holdLastStep >= HOLD_STEP_MS) {
                holdLastStep = now;
                holdSkipped = true;
                IpodPlayer.skipSeconds(hold == Hold.NEXT ? HOLD_SKIP_SECONDS : -HOLD_SKIP_SECONDS);
            }
        }
    }

    // =====================================================================
    // Mouse and keyboard
    // =====================================================================

    // the time bar and a few pixels above and below it, so the thin bar is easy to hit
    private boolean onTimeBar(double mouseX, double mouseY) {
        return mouseX >= barX && mouseX < barX + barW && mouseY >= barY - 3 && mouseY < barY + 6;
    }

    private boolean onButton(int x, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + buttonSize && mouseY >= buttonsY && mouseY < buttonsY + buttonSize;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            // a right-click opens a menu (B31): on a song in the search results (albums and chapters have none),
            // on a song in a playlist's list, and on one of My playlists
            if (overResults(mouseX, mouseY)) {
                int index = resultAt(mouseX, mouseY);
                Path song = index >= 0 ? IpodScreen.songOf(results.get(index)) : null;
                if (song != null) {
                    closePanels();
                    openMenu(addToMenu(song), mouseX, mouseY);
                }
                return true;
            }
            if (overSongs(mouseX, mouseY)) {
                int index = songAt(mouseX, mouseY);
                IpodScreen.PlaylistRow list = songsList();
                if (index >= 0 && list != null) {
                    closePanels();
                    openMenu(songMenu(list, index), mouseX, mouseY);
                }
                return true;
            }
            if (overOwn(mouseX, mouseY)) {
                int index = ownAt(mouseX, mouseY);
                if (index >= 0) {
                    closePanels();
                    openMenu(ownMenu(ownRows().get(index).name()), mouseX, mouseY);
                }
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        assert search != null;

        // the right-click menu lies on top of everything; a click anywhere else closes it and then does what it does
        if (menuRows != null) {
            if (overMenu(mouseX, mouseY)) {
                if (nameBox != null) nameBox.mouseClicked(mouseX, mouseY, button);
                else pickMenuRow(menuAt(mouseX, mouseY));
                return true;
            }
            closeMenu();
        }

        // 0) a playlist of the computer's app (left; only shown in Computer mode, never under another panel)
        int playlist = playlistAt(mouseX, mouseY);
        if (playlist >= 0) {
            ComputerRemote.playPlaylist(shownPlaylists().get(playlist));
            return true;
        }
        // 0a) a playlist's songs (in the search results' place): the header closes the list, a song plays the
        // playlist from there
        if (overSongs(mouseX, mouseY)) {
            closePanels();
            IpodScreen.PlaylistRow list = songsList();
            if (onSongsHeader(mouseX, mouseY)) songsOf = null;
            else if (list != null && songAt(mouseX, mouseY) >= 0) parent.playPlaylistFrom(list, songAt(mouseX, mouseY));
            return true;
        }
        // 0b) one of the player's own playlists (left, centred; no other panel opens there): its songs open first
        if (overOwn(mouseX, mouseY)) {
            closePanels();
            int index = ownAt(mouseX, mouseY);
            if (index >= 0) showSongs(ownRows().get(index).name());
            return true;
        }

        // 1) the open panels and the picker button come first: they lie on top of everything else
        if (onPickerButton(mouseX, mouseY)) {
            togglePicker();
            return true;
        }
        if (pickerOpen) {
            if (overPicker(mouseX, mouseY)) {
                int index = pickAt(mouseX, mouseY);
                if (index >= 0) pick(index);
                return true;
            }
            pickerOpen = false; // a click anywhere else closes the picker and then does what it does
        }
        if (onRecentButton(mouseX, mouseY)) {
            toggleRecent();
            return true;
        }
        if (recentOpen) {
            if (overRecent(mouseX, mouseY)) {
                playRecent(recentAt(mouseX, mouseY));
                return true;
            }
            recentOpen = false; // the same as the picker
        }
        if (onRadioButton(mouseX, mouseY)) {
            toggleRadio();
            return true;
        }
        if (radioOpen) {
            if (overRadio(mouseX, mouseY)) {
                playStation(radioAt(mouseX, mouseY));
                return true;
            }
            radioOpen = false;
        }
        if (onComputerButton(mouseX, mouseY)) {
            toggleComputer();
            return true;
        }

        if (computerOpen) {
            if (overComputer(mouseX, mouseY)) {
                pickComputerRow(computerAt(mouseX, mouseY));
                return true;
            }
            computerOpen = false;
        }
        if (overResults(mouseX, mouseY)) {
            playResult(resultAt(mouseX, mouseY));
            return true;
        }

        // 2) the search box: a click into it gives it the keyboard, a click anywhere else takes it away
        if (search.isMouseOver(mouseX, mouseY)) return super.mouseClicked(mouseX, mouseY, button);
        setFocused(null);

        // 3) the rest of the top strip: a double-click goes back, like the one that opened this view
        if (mouseY < TOP_STRIP) {
            long now = Util.getMillis();
            if (lastTopClick >= 0 && now - lastTopClick <= DOUBLE_CLICK_MS) {
                onClose();
            } else {
                lastTopClick = now;
            }
            return true;
        }

        // 4) the buttons (only while something is loaded, as only then are they drawn)
        if (IpodPlayer.hasTrack()) {
            boolean live = IpodPlayer.isLive() || IpodPlayer.isComputer(); // no shuffle or repeat buttons for a station or the computer
            if (!live && onButton(shuffleX, mouseX, mouseY)) {
                IpodSettings.toggleShuffle();
                return true;
            }
            if (onButton(prevX, mouseX, mouseY)) {
                startHold(Hold.PREVIOUS); // decided when the button is let go (mouseReleased)
                return true;
            }
            if (onButton(playX, mouseX, mouseY)) {
                IpodPlayer.togglePause();
                return true;
            }
            if (onButton(nextX, mouseX, mouseY)) {
                startHold(Hold.NEXT);
                return true;
            }
            if (!live && onButton(repeatX, mouseX, mouseY)) {
                IpodSettings.cycleRepeat();
                return true;
            }
            if (onMutedLine(mouseX, mouseY)) {
                // the same as the double-click on the middle button: unmutes this iPod (or everything if all is muted)
                IpodMute.toggleIpod(IpodPlayer.playingIpod());
                return true;
            }
        }

        // 5) a click on the time bar jumps there (a file or a dock list; not while paused, like hold to skip)
        if (IpodPlayer.hasTrack() && onTimeBar(mouseX, mouseY)) {
            IpodPlayer.Timeline time = IpodPlayer.timeline();
            if (time != null) IpodPlayer.seekTo(time.length() * (mouseX - barX) / barW);
            return true;
        }

        // 6) a click on the volume bar (or a little above or below it) sets the volume there
        if (mouseX >= volumeX && mouseX <= volumeX + volumeW && mouseY >= volumeY - 4 && mouseY <= volumeY + 7) {
            IpodVolume.setShown((float) ((mouseX - volumeX) / volumeW));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && hold != Hold.NONE) {
            endHold();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = scrollY > 0 ? -1 : 1; // the wheel turned up moves a list up
        if (overMenu(mouseX, mouseY)) {
            if (nameBox == null) menuScroll = Mth.clamp(menuScroll + step, 0, Math.max(0, menuRowCount() - MENU_ROWS));
            return true;
        }
        if (overSongs(mouseX, mouseY)) {
            IpodScreen.PlaylistRow list = songsList();
            if (list != null) songsScroll = Mth.clamp(songsScroll + step, 0, Math.max(0, list.size() - RESULT_ROWS));
            return true;
        }
        if (overOwn(mouseX, mouseY)) {
            ownScroll = Mth.clamp(ownScroll + step, 0, Math.max(0, ownRows().size() - ownRowsShown()));
            return true;
        }
        if (overResults(mouseX, mouseY)) {
            resultScroll = Mth.clamp(resultScroll + step, 0, Math.max(0, results.size() - RESULT_ROWS));
            return true;
        }
        if (overPicker(mouseX, mouseY)) {
            pickScroll = Mth.clamp(pickScroll + step, 0, Math.max(0, pickRowCount() - PICK_ROWS));
            return true;
        }
        if (overRecent(mouseX, mouseY)) {
            recentScroll = Mth.clamp(recentScroll + step, 0, Math.max(0, recentRows().size() - RECENT_ROWS));
            return true;
        }
        if (overRadio(mouseX, mouseY)) {
            radioScroll = Mth.clamp(radioScroll + step, 0, Math.max(0, stations.size() - cornerRowsShown(stations.size())));
            return true;
        }
        if (overComputer(mouseX, mouseY)) {
            computerScroll = Mth.clamp(computerScroll + step, 0, Math.max(0, computerRows() - cornerRowsShown(computerRows())));
            return true;
        }
        if (overPlaylists(mouseX, mouseY)) {
            playlistScroll = Mth.clamp(playlistScroll + step, 0, Math.max(0, shownPlaylists().size() - playlistRowsShown()));
            return true;
        }
        IpodVolume.change((float) scrollY * 0.05F); // anywhere else: the volume, like over the wheel
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (menuRows != null) { // the right-click menu: Esc closes it; while a name is typed every key goes there
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                closeMenu();
                return true;
            }
            if (nameBox != null) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) submitName();
                else nameBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
        }
        if ((pickerOpen || recentOpen || radioOpen || computerOpen) && keyCode == GLFW.GLFW_KEY_ESCAPE) { // Esc closes an open panel first
            closePanels();
            return true;
        }
        if (search != null && search.isFocused()) {
            // while you type, the keys belong to the search box and its results, not to the music
            switch (keyCode) {
                case GLFW.GLFW_KEY_ESCAPE -> { // empty the box and leave it; a second Esc goes back to the iPod
                    search.setValue("");
                    setFocused(null);
                }
                case GLFW.GLFW_KEY_UP -> moveResult(-1);
                case GLFW.GLFW_KEY_DOWN -> moveResult(1);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> playResult(resultSelected);
                default -> {
                    return super.keyPressed(keyCode, scanCode, modifiers); // the box gets the key (letters, Backspace...)
                }
            }
            return true;
        }
        if (songsShown() && keyCode == GLFW.GLFW_KEY_ESCAPE) { // Esc closes a playlist's songs before the view
            songsOf = null;
            return true;
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> IpodPlayer.togglePause();
            // a key held down sends keyPressed again and again ("repeat"): only the first press starts the hold
            case GLFW.GLFW_KEY_LEFT -> {
                if (hold == Hold.NONE) startHold(Hold.PREVIOUS);
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                if (hold == Hold.NONE) startHold(Hold.NEXT);
            }
            case GLFW.GLFW_KEY_UP -> IpodVolume.change(0.05F);
            case GLFW.GLFW_KEY_DOWN -> IpodVolume.change(-0.05F);
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers); // Esc ends up in onClose()
            }
        }
        return true;
    }

    // the name box of the right-click menu is not one of the screen's widgets, so its letters are handed over here
    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (nameBox != null) {
            nameBox.charTyped(codePoint, modifiers);
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_LEFT && hold == Hold.PREVIOUS) || (keyCode == GLFW.GLFW_KEY_RIGHT && hold == Hold.NEXT)) {
            endHold();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    // Esc and the double-click on the top: back to the iPod (it does not slide in again, see IpodScreen)
    @Override
    public void onClose() {
        assert this.minecraft != null;
        this.minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        IpodVolume.save(); // the volume may have changed here
    }

    @Override
    public boolean isPauseScreen() {
        return false; // the music (and the world) keep running, like on the iPod itself
    }
}
