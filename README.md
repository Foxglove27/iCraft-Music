<p align="center"><img src="./docs/icraft_logo.png" alt="iCraft logo" width="200"></p>
<h1 align="center">iCraft - Music Player<br>
	<img src="https://img.shields.io/badge/Minecraft-1.21.1-5B8731?style=flat" alt="Minecraft 1.21.1">
	<img src="https://img.shields.io/badge/NeoForge-21.1.233-E68C37?style=flat" alt="NeoForge 21.1">
	<img src="https://img.shields.io/badge/status-release-brightgreen?style=flat" alt="Status: release">
	<img src="https://img.shields.io/badge/code-MIT-blue?style=flat" alt="Code: MIT">
	<br><br>
</h1>

<p>Welcome to iCraft - Music Player, a mod that puts an iPod into Minecraft: a click-wheel on the iPod, a docking station and speakers.</p>
<p>Play your own music, audiobooks and podcasts, or the music discs you find in the game.</p>
<p>Your files stay yours: iCraft - Music Player only reads them from a folder on your computer (or a network share) and never writes into your library.</p>

## Features

- **The iPod**: a click-wheel player built from parts; its frontplate, click wheel and centre button each come in all 16 dye colours and can be swapped in the crafting grid, with covers, search and a now-playing panel.
- **Your own files**: Ogg, MP3, FLAC, WAV and M4A/M4B. No extra tools needed.
- **Music, audiobooks and podcasts**: separate menus. Audiobooks and podcasts remember where you stopped.
- **Recently played**: the last 20 albums, books and shows you played, one click to go on with them (also in the fullscreen view).
- **Playlists**: right-click a song to put it into a playlist of your own; playlists play like an album (also at a dock) and can be renamed, reordered and deleted.
- **Internet radio**: play MP3, AAC and Ogg Vorbis radio streams, in your ears or at your dock (if the server allows it), with the song title when the station sends it.
- **Computer**: the iPod as a remote for the music app on your computer (Spotify, a browser tab, VLC, ...), with its song and cover on the screen (Linux and Windows; on Windows it runs a small PowerShell script, see [Computer](#computer)).
- **Music discs**: load up to 32 discs (also from other mods) into an iPod and play them like an album, with shuffle and repeat. Your first assembled iPod comes with a disc of its own.
- **Advancements**: an iCraft tab with advancements for building, docking and filling your iPod.
- **Docking station and speakers**: dock your iPod, link up to four speakers (or 2x4 speaker walls) and the music plays from the blocks.
- **Manual**: the iCraft Manual (a book and a redstone dust) explains everything in the game, with a contents list, recipes and pictures; new players get one on their first join. The iPod's menu has a **Manual** row that opens it too.
- **Multiplayer**: players near a dock hear its music discs and only the owner controls it. Your own files are only heard by you, unless the server owner switches on [file sharing](#file-sharing) (off by default, for private servers): then everybody near your dock hears them too.
- **Big libraries and NAS**: add extra folders (for example a mounted network share).

## Getting started

1. Put the mod jar into your `mods` folder (NeoForge 21.1.233, Minecraft 1.21.1). On a server, install it on the server **and** the clients.
2. Craft an iPod (the recipe book shows it) and start the game once.
3. Put your music into the `ipod` folder inside your game directory:

```
ipod/
  music/
    Album A/              one folder per album (cover.png / cover.jpg / folder.jpg is its artwork)
    Artist/Album B/       Artist/Album folders show up as "Artist - Album"
    Song.mp3              loose files are the "Singles" album
  audiobooks/
    My Book/              chapters as files, or one .m4b with chapter markers
  podcasts/
    My Show/              episodes as files
  wallpaper/              optional: your own pictures (.png/.jpg) for behind the iPod's screen; pick one in the
                          fullscreen view (Wallpaper button, top right; None switches it off)
  radio/                  optional: internet radio stations, see Internet radio below
```

4. Right-click the iPod and pick Music, Audiobooks, Podcasts, Recently played or Playlists; the magnifying glass at the top of its screen searches. Double-click the top of the iPod (above its screen) for the fullscreen view, which also holds **Radio** and **Computer** (bottom right).

### Internet radio

The **Radio** button sits at the bottom right of the fullscreen view; its list opens upwards, and a click plays a station. Put a station into `ipod/radio/`: its `.pls` or `.m3u` file (most station websites offer one; the file name becomes the station's name), or a `.txt` file with one station per line, `Name | address` (for example `Cool FM | https://stream.example.com/cool.mp3`) or `address #Name`. A picture with the station's name (`Cool FM.png`) is its cover. Stations can also go into the list `radioStations` in `config/icraft_music-client.toml`, in the same forms.

- MP3, AAC (also HE-AAC, untested) and Ogg Vorbis streams over http or https work; Opus and HLS (`.m3u8` playlists of short pieces) do not.
- Next and previous switch stations. Pause and play reconnect, so you always hear the station live.
- At your dock, the station plays for everybody near it only if the server allows it (`allowDockRadio=true` in the world's `serverconfig/icraft_music-server.toml`, off by default). Every listener's game then connects to the station itself; nothing goes through the server. A dock's radio never connects to addresses in a local network, so another player cannot make your game reach devices in your home network. The station does see each listener's IP address, as with any website, and the dock's owner chooses the station: only switch this on for people you trust. Without the switch, a station at your dock plays for you alone.
- iCraft only plays the stream; it records and stores nothing. Each station's own terms of use apply.

### Computer

> **Windows: Computer mode runs a PowerShell script.** Java cannot reach Windows' media controls (the panel behind the media keys) on its own, so on Windows the mod uses a small helper script:
>
> - **What:** `icraft_music-windows-media.ps1`, plain text you can open and read. The mod copies it from its jar into the game folder, and replaces it there whenever it differs from the jar's copy (so changes made by hand do not last).
> - **How:** it runs hidden in Windows' own PowerShell 5.1: `powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File icraft_music-windows-media.ps1`. `-ExecutionPolicy Bypass` applies to this one process only: no system setting is changed and no administrator rights are needed.
> - **When:** only while the Computer list in the fullscreen view is open or Computer mode is on. It ends 30 seconds after both are closed, and when the game closes. If you never open Computer, it never runs. Linux does not use it.
> - **What it does:** it lists the apps that report to the media controls, reads their title, artist, album, position and cover, and sends play, pause, skip and jump. A click on a Spotify shortcut opens that link. It writes covers into `icraft_music-computer-covers` in the game folder (the last 20). It makes no network connections of its own and changes nothing else on your system.
> - **Blocked or flagged:** some antivirus programs and company PCs block or flag hidden PowerShell scripts. Then the Computer list says the media controls cannot be reached; the rest of the mod works as usual.

The **Computer** button at the bottom right of the fullscreen view lists the music apps running on your computer (Spotify, Firefox or Chrome tabs, VLC, Rhythmbox and any other player that offers the system's media controls). Pick one, and the iPod controls it: the wheel, the keys and the fullscreen view's buttons play, pause, skip and jump within the song, and the screen and the now-playing panel show its title, artist and cover. By default the iPod follows whichever app plays. **Only one app plays at a time**: when another app starts playing (from the iPod or in the app itself), the others are paused and the iPod follows the new one.

- The sound comes from the app, not from Minecraft: only you hear it, never through a dock or speakers. **Mute** (double-click the middle button, or `\`) turns the app's own volume down to 0 and back up again; an app that ignores its volume is paused instead, and playing it again ends the mute.
- Starting music on the iPod or at your dock, or the last row **Stop remote**, ends it and **pauses the app**; so does **leaving the world or closing the game** (not after a crash; Settings > Pause app on leave switches that off). The Esc menu does not pause it, so switching to the app's window never interrupts it.
- Scrolling over the wheel, the arrow keys and the fullscreen volume bar set the **app's own volume**. Some apps (most browsers) ignore that; the bar then reads "Volume: set it in the app".
- An app that offers its **playlists** to the system (Rhythmbox, Strawberry and others; not Spotify or browsers) lists them at the bottom left of the fullscreen view; a click plays one.
- **Spotify playlist shortcuts:** Spotify lists no playlists itself, so put links into `ipod/computer/spotify.txt` (created with the library), one per line as `Name | link`, for example `Chill | https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M` (Share > Copy link in Spotify; `spotify:playlist:...` works too). They appear at the top of the panel, changes within 5 seconds, and a click starts them in Spotify. The file is named after the app's short name, so other players that open addresses could get one too.
- While the app plays, the game's music stops and, while the iPod is in your inventory (not in a dock), the world gets quieter and others see headphones on you, following the Mute game music, World sounds and Headphones settings.
- **Linux and Windows.** On Linux through MPRIS over D-Bus (the bundled dbus-java library). Covers from the internet (Spotify) are kept in `icraft_music-computer-covers` in the game folder (the last 20). macOS may follow later.
- **Windows** uses the system's media controls (the panel behind the media keys), which Java cannot reach on its own: the mod runs a small PowerShell script for it (see the note at the top of this section). Windows tells no app volume and no playlists: the volume bar reads "set it in the app" and Mute pauses the app. Spotify shortcuts open as web links with `?autoplay=true`, which Spotify plays. Covers are written into `icraft_music-computer-covers` (the last 20). On PCs where an administrator blocks PowerShell scripts, the Computer list says the media controls cannot be reached.
- **Flatpak launchers** (for example Prism from Flathub) keep the game in a sandbox that hides the music apps, so the Computer page stays empty. The iPod then says so and puts the fix into the chat (click to copy). Run it once in a terminal and restart the launcher: `flatpak override --user --talk-name='org.mpris.MediaPlayer2.*' org.prismlauncher.PrismLauncher` (use your launcher's Flatpak id instead of Prism's).

### Extra folders and network shares

`config/icraft_music-client.toml` has three lists, `extraMusicFolders`, `extraAudiobookFolders` and `extraPodcastFolders`. Add absolute paths (for example `/mnt/nas/music`); they are merged with the local folders and show up under a separate **NAS** menu. Mount the share in your operating system first; `smb://` addresses do not work. If your launcher is a Flatpak (for example Prism on Linux), give it access to the folder as well, e.g. `flatpak override --user --filesystem=/mnt/nas/music:ro org.prismlauncher.PrismLauncher`.

### Config files

Most players never need these; the in-game manual leaves them out.

- `config/icraft_music-client.toml` (your own game): `volume`, `shuffle`, `repeat` (`OFF`, `LIST`, `ONE`) `bassBoost` (`OFF`, `LOW`, `MEDIUM`, `HIGH`) and `worldSounds` (`NORMAL`, `QUIETER`, `QUIET`, `VERY_QUIET`: how loud the world stays while music plays on you) `stereoSpeakers` (speakers left and right of a dock play the left and right channel, default on), `silenceBackgroundMusic` (the game's own music stops while iCraft plays for you, default on) and `downloadSharedFiles` (see File sharing) and `dockDisplay` (the label above a playing dock, default on), `showHeadphones` (headphones on listening players, default on), `pauseAppOnLeave` (leaving the world or closing the game pauses the computer's app, see Computer, default on) and `wallpaper` (your own picture from `ipod/wallpaper/` behind the iPod's screen and in the fullscreen view, default off) are all also set in the iPod's Settings, which has a "Reset to defaults" row (everything except the volume). `wallpaperFile` (the chosen picture's file name in `ipod/wallpaper/`, empty = the first one) is set by the fullscreen view's Wallpaper button. The extra folders above and `radioStations` (see Internet radio) are only in the file.
- `icraft_music-recent.json` (in the game folder, written by the mod): the Recently played list. Delete it to empty the list.
- `icraft_music-playlists.json` (in the game folder, written by the mod): your playlists, each a name and its songs (paths inside the game folder are stored relative to it, others in full). Back it up to keep your playlists. If it cannot be read, the mod starts without playlists and keeps the unreadable file as `icraft_music-playlists.json.broken`.
- `serverconfig/icraft_music-server.toml` (in the world folder, set by the server owner): `giveManualOnFirstJoin` (default on), `allowDockRadio` (radio at docks for everybody, default off; see Internet radio) and the file sharing settings below.

## Controls

| What | How |
| --- | --- |
| Open the iPod | Right-click with it in your hand, or with an empty hand on a docked iPod |
| Click wheel | Top = back, left / right = previous / next, bottom = play / pause, middle = select, **double-click middle = mute / unmute this iPod** (key `\` = everything) |
| Skip inside a track | Hold left or right on the wheel (10 seconds per step) |
| Volume | Scroll the mouse wheel over the click wheel |
| Move through lists | Scroll over the display, or the arrow keys, Enter and Backspace ||
| Load a disc | Right-click the iPod in your inventory with a music disc on the cursor |
| Load all discs | **Shift + right-click** with the iPod in your hand: every music disc in your inventory goes in (up to 32) |
| Take the last disc out | Right-click the iPod in your inventory with an empty cursor, or **Ctrl + right-click** with it in your hand |
| Dock it | Right-click a dock with the iPod; sneak + empty hand takes it out again |
| Link a dock | Sneak + right-click the dock with the iPod, then right-click speakers with that iPod to add or remove them |

A dock without speakers plays from itself and carries about 16 blocks; a single speaker carries about 32 blocks; a wall of 2 wide x 4 tall speakers facing the same way carries about 64 and counts as one speaker for the dock. Tip: for the best stereo, turn on **Directional Audio** in Options > Music & Sounds and wear headphones.

## File sharing

Since version 0.1.0 the player who docked an iPod can play their **own** music, audiobooks and podcasts (also from a NAS folder) for everybody near the dock. The files are copied to the server, and the other players download them automatically and hear them at the right position. Music discs work without this.

**For server operators, please read:**
- It is **off by default**. Switch it on with `allowFileSharing=true` in the world's `serverconfig/icraft_music-server.toml` (stop the server first).
- It is meant for **private use** (your own server, the people you live with). With `privateNetworkOnly=true` (the default) only players connecting from a private address (192.168.x.x, 10.x.x.x, 172.16-31.x.x, localhost and the IPv6 private ranges) can share. A connection through a tunnel or reverse proxy can look like a private address, so do not rely on this setting on a public server.
- **The server stores and relays the music files of its players.** The operator is responsible for the licences of what is shared.
- Shared files (like dock radio streams) are decoded on the computer of every player near the dock, so a deliberately broken file could target a weakness in an audio decoder. Files are checked against their checksum, not for their content: only switch sharing on for people you trust. This is also why both are off by default.
- Limits (all in the same file): files up to 512 MB (`maxFileSizeMb`), 2 GB cache in total (`maxCacheSizeMb`), 512 MB per player (`perPlayerQuotaMb`), unused files are deleted after 7 days (`cacheDays`), 100 tracks per list (`maxQueueItems`). The least recently used files go first, files of a list that is playing are kept. Existing config files keep their old values; delete a line to get the new default.
- Everybody in range of the dock can hear it. Every listener can mute a dock for themselves (double-click the middle wheel button in its screen, or key `\` for everything) and can switch the download off with `downloadSharedFiles=false` in `config/icraft_music-client.toml` (or Settings > Shared downloads). Hearing a shared song needs its file, so with the download off that player hears none of them and only sees the notes.
- Where files go: `<world>/icraft_music/shared` on the server, `icraft_music-shared` in the game folder of a listener (at most 1 GB, the oldest files are removed), and the checksums of the owner's files are remembered in `icraft_music-hashes.json`.

## Known limits

- **File names with accents or other non-ASCII letters on Linux** (for example `AVĪCI`): the tracks and covers are not found when the launcher starts the game without a UTF-8 locale (Java then turns the letters into `?`). Start the launcher with `LC_ALL=C.UTF-8` (or another UTF-8 locale) in its environment. Windows and the Gradle dev setup are not affected.
- **MP3** files start with about 50 ms of silence (no gapless playback), so live albums have a tiny gap between tracks.
- **HE-AAC** (AAC+, used by some radio stations and podcasts) is untested. Files with more than 2 channels (5.1) are not played.
- **Backpacks and accessory slots**: the iPod only counts as "with you" in the normal inventory. Its music pauses when it is moved into a backpack or a Curios slot and goes on when it comes back.
- An iPod **copied in creative mode** keeps the ID of the original, so both count as the same iPod (shared mute, shared song).
- A dock saved in a **structure** (structure block, schematic) loses its speakers when the structure is rotated or moved; link them again.
- **Computer**: Linux and Windows only (not macOS). On Windows the app's volume cannot be set, and Spotify stays in front after a shortcut click (Windows does not let the game take the focus back).

## License

The code is under the MIT License. The artwork (everything in `src/main/resources/assets/`) is all rights reserved. See [LICENSE.md](LICENSE.md). You may keep the artwork in a fork and use it in builds for yourself, but do not publish builds that contain it (on Modrinth, CurseForge or anywhere else): a published fork needs its own artwork. Bundled libraries (JLayer, JAAD, an ALAC decoder, dbus-java) are listed in [THIRD_PARTY.md](THIRD_PARTY.md). See the [changelog](CHANGELOG.md) for what changed in each version.

See [AI-DISCLOSURE.md](AI-DISCLOSURE.md) for how AI was used in this project.

iCraft - Music Player is a fan-made mod. "iPod" is a trademark of Apple Inc.; iCraft is not affiliated with or endorsed by Apple.
