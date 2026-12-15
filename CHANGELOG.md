# Changelog

## [1.0.0]

### Added
- iPods in all 16 dye colours: orange, magenta, light blue, lime, grey, light grey and brown are new.
- iPod parts: a frontplate, a click wheel and a centre button in each iPod colour, a backplate, a screen and a logic
  board. The frontplate, click wheel and centre button can each have their own colour.
- Recipes for the parts: frontplate (iron nuggets and white dye), backplate (iron nuggets and grey dye), screen (glass
  pane and lapis lazuli), logic board (gold nuggets, green dye and redstone), click wheel (clay balls and white dye)
  and centre button (stone button and white dye). The manual has a page with them.
- Crafting a part together with a dye gives it that colour; crafting an iPod together with a part swaps it, and the
  old part comes back. Discs, link and name stay.
- Playlists of your own songs: right-click a song on the iPod's screen (in an album or the search results) to make a
  new playlist or add it to one. Menu > Playlists plays them like an album, also at your dock and as a shared list;
  a right-click there renames or deletes a playlist, or moves or removes a song. The fullscreen view lists them on the
  left ("My playlists"), and a right-click on a song in its search results adds it; a click on one of My playlists
  shows its songs (a click on a song plays from there, a long title slides through its row when the mouse is on
  it), a right-click renames or deletes it, and a right-click on one of its songs moves or removes it.
- Advancements in their own iCraft tab: find an iPod part, assemble your first iPod, swap a part, dock an iPod,
  build a speaker wall, fill an iPod with 32 discs.
- A music disc with a song of its own ("Foxglove - prprpr"): your first assembled iPod comes with it.

### Changed
- A dock without speakers plays from itself, heard about 16 blocks away, instead of only in its owner's ears.
  Speakers still carry further (32 blocks, a speaker wall 64).
- New mod logo in the mod list, which now also links to the CurseForge page and the issue tracker on GitHub.
- New headphones model, with speaker grilles on the ear cups. A helmet (or anything else on the head) now covers
  them; before, they sat on top of it.
- The iCraft Manual has its own item picture instead of the vanilla book.
- The iPod is crafted from its six parts instead of iron, glass and redstone.
- Search on the iPod's screen moved from the menu to a magnifying glass at the top of the screen; Menu goes back to
  the page it was opened from.
- New recipes for the speaker (grey wool, note block, grey wool) and the dock (grey concrete, two speakers around a
  diamond, three smooth stone slabs).
- The dock has a new model and texture.
- The iPod is now a 3D model put together from its parts (with glass over the screen), in the hand, on the ground
  and in the inventory.
- The iPod colours are now exactly the colours of the vanilla dyes, also on the headphones and in the iPod's screen.
  The click wheel's symbols are white on every colour except white.
- The back of the iPod has a new logo.
- The iPod's screen (right-click) shows the iPod's own 3D model, which turns into place as it slides in (a little
  slower than before); the manual's click wheel page shows it too.
- The licence now says what forks may do with the artwork: keep it and use it in builds for themselves, but not
  publish builds that contain it.
- On Windows, playlist shortcuts only open `spotify:`, `http:` and `https:` addresses; other kinds of address could
  start a program there.
- The selected search result in the fullscreen view is grey, like the rows of My playlists, instead of the iPod's
  colour.
- Putting an iPod that plays your own files into your dock while other players are near it asks whether to share
  the music with them (when the server allows file sharing): Share starts the list again from its first song (an
  audiobook goes on from its chapter) for everybody; Only for me keeps it playing for you alone, as before.
  It asks again only when another player has come near the dock since.
- With several of your docks playing, the click wheel and the music keys control the dock whose screen you opened
  last; before, they always controlled the dock you started last.
- Computer mode started from your own dock's screen shows players near the dock that you are listening to your own
  music.

### Removed
- The "iPod + dye" recipes: an iPod gets its colours from its frontplate, click wheel and centre button, which are
  dyed on their own and swapped in.
- The Wallpaper row in the iPod's Settings: the Wallpaper button in the fullscreen view turns it on (pick a picture)
  and off (None).

### Fixed
- The wallpaper is loaded when you join a world, so it no longer appears a moment after the iPod opens the
  first time.
- Ogg Vorbis radio stations show the song title (it is read from the stream itself, as these stations send no
  separate title).
- A computer app whose volume could not be set ("set it in the app") is tried again after it is closed and started
  again, instead of for the rest of the game.
- A dock that still has no owner (from an old version) can only be claimed by a player near it, and dock controls
  from players who are too far away no longer write a line into the server log.
- A shared file whose name would be unsafe is skipped before it is downloaded.
- Some .m4a and .m4b files (AAC with "noise substitution", which ffmpeg and other encoders use) played mostly or
  completely silent, and a very loud moment in an AAC file could make the track skip.
- In Computer mode the fullscreen time bar no longer disappears after skipping 10 seconds or clicking the bar, when
  the app (such as Spotify on Windows) stops reporting the track's length for a while.
- Next or Previous at a dock playing your shared files no longer restarts the song while the other songs are still
  being uploaded; the song plays on and a message says why. The message stays 5 seconds and is no longer covered at
  once by the upload progress line.
- In another player's dock screen, the click wheel's play/pause and skip no longer wake up your own paused song; it
  says whose iPod it is instead.
- Short messages at the top of the iPod's screen (such as "Added to Road trip" or whose iPod it is) stay 3 seconds
  instead of 1.5, and one that is too long for the screen slides through once instead of being cut off.
- Music that starts while the game's master volume is at 0 (such as taking a playing iPod out of a dock) no longer
  stays silent after the volume is turned up; it starts then.

## [0.9.1]

### Added
- **Computer on Windows**: the iPod controls the music apps that report to Windows' media controls (Spotify, Edge,
  Chrome, Firefox, the Media Player and others), with title, artist, album, cover, play, pause, skip and jumps within
  the song. It runs through a small PowerShell script the mod copies into the game folder. Windows tells no app
  volume and no playlists, so the volume is set in the app and Mute pauses it.
- Spotify playlist shortcuts work on Windows too, also with Spotify from the Microsoft Store; a click starts the
  playlist.
- The manual's Computer page explains the PowerShell script that Windows needs: what it is, when it runs and
  what it does.

## [0.9.0]

### Added
- **Computer**: a Computer button at the bottom right of the fullscreen view turns the iPod into a remote for the
  music app on your computer (Spotify, a browser tab, VLC and other players). The wheel, the keys and the fullscreen view play, pause,
  skip and jump within the song; the screen and the now-playing panel show its title, artist, album and cover. The
  sound comes from the app itself, so only you hear it. Linux only for now; macOS and Windows follow.
- While the computer's app plays, the game's music stops and, with the iPod in your inventory, the world gets quieter
  and others see headphones on you (following the Mute game music, World sounds and Headphones settings).
- Scrolling and the volume bar set the computer app's own volume; apps that ignore it are marked "set it in the app".
- Apps that offer playlists (Rhythmbox, Strawberry, ...) show them at the bottom left of the fullscreen view; a click plays one, and the one that plays is marked with `»`.
- In a Flatpak launcher (such as Prism from Flathub) the Computer list explains why it finds no apps and puts the
  command that fixes it into the chat.
- Mute mutes the computer's app: its own volume goes to 0 and back (apps that ignore their volume are paused).
  Leaving the world or closing the game pauses the app; a new setting, **Pause app on leave**, switches that off.
- Only one computer app plays at a time: when another one starts, the others pause and the iPod follows it.
  Starting music on the iPod or at your dock, or Stop remote, pauses the app.
- Spotify playlist shortcuts: links in `ipod/computer/spotify.txt` (`Name | link`) appear in the fullscreen view's
  playlist panel and start in Spotify with a click; the one you started is marked with `»` until you pick something
  else in Spotify.

### Changed
- Radio moved from the iPod's menu to the fullscreen view: the Radio button at the bottom right opens the stations.
- Radio station lists also take lines written as `address #Name`, next to `Name | address`.

## [0.8.0]

### Added
- **Internet radio**: a new Radio row in the iPod's menu plays MP3, AAC and Ogg Vorbis radio streams. Stations come
  from `.pls`, `.m3u` or `.txt` files in `ipod/radio/` and from the `radioStations` list in the client config; a
  picture with the station's name is its cover. The song title shows when the station sends it. Next and previous
  switch stations; pause and play reconnect, so it stays live. A dropped connection reconnects by itself.
- **Radio at docks**: with `allowDockRadio=true` in the server config (off by default), a station at your dock plays
  for everybody near it; every listener connects to the station themselves, and addresses in a local network are
  refused. Without it, a station at your dock plays for you alone.
- The fullscreen view shows LIVE instead of the time bar while a station plays.

## [0.7.0]

### Added
- **Recently played**: a new row in the iPod's menu lists the last 20 albums, audiobooks and podcast shows you played,
  newest first, with their covers; the fullscreen view has the same list behind a button at the top. Pick one to go on with the song or chapter you heard last there (a book or show
  carries on where you stopped). Your own files at your dock count too, shared or not; music discs do not. The list
  is kept in `icraft_music-recent.json` in your game folder; never in your music folder.

## [0.6.0]

### Added
- **Fullscreen view**: double-click the top of the iPod (above the screen) for a big now-playing view with the cover,
  title, album, a time bar, large shuffle / previous / play-pause / next / repeat buttons and the volume. Hold previous
  or next (or the arrow keys) to skip 10 seconds, or click the time bar to jump to that point. A search bar in the top
  left plays what you click. While the iPod is muted, click "Muted" under the title to unmute. Space plays or pauses, Esc or a double-click on the top strip goes back. Works for your
  own music, audiobooks, discs and your dock.
- **Wallpaper**: put pictures (.png or .jpg) into the `ipod/wallpaper` folder of your game folder and choose one with
  the Wallpaper button at the top right of the fullscreen view (or switch it on in Settings > Wallpaper). It fills the
  whole iPod screen up to its black frame, header included (white header text, a thin line in your iPod's colour
  under it), and the fullscreen view (cropped to fit, darkened so the text stays readable). Only you see it. Also
  `wallpaper` and `wallpaperFile` in `icraft_music-client.toml`.

## [0.5.1]

### Fixed
- Taking the iPod out of a dock that plays a list of your own files shared with the other players (multiplayer) now
  carries the list on in your ears at the same second, like a music disc. Before, the music stopped, or one of the
  iPod's music discs started instead (the one at the same place in the disc list).

## [0.5.0]

### Added
- **Headphones**: other players see headphones on your head, in the colour of your iPod, while music plays in your own
  ears (not paused, not muted, not through dock speakers). They show above helmets and follow your head, also when
  sneaking. Hide everybody's headphones in the iPod's Settings (Headphones) or with `showHeadphones` in
  `icraft_music-client.toml`.
- Taking the iPod out of a playing dock while other players can hear it now asks first: the action bar says how many
  are listening, and repeating the sneak + right-click within 3 seconds takes it out. Alone, paused or without speakers
  it comes out at once.

### Changed
- A long album at a dock (longer than the server's `maxQueueItems`) uploads its next two tracks ahead of time while a
  track plays, so skipping to them does not wait for the upload. Not with shuffle; if the server refuses (quota,
  full cache) this stops quietly.

### Fixed
- After restarting the game, the owner can still skip through the whole album of a long list that keeps playing at a
  dock, not only through the part the server holds (the album is saved in `icraft_music-albums.json` in the game
  folder; it is dropped when its files changed).

## [0.4.0]

### Added
- Long song, chapter and album names scroll in the now-playing panel instead of being cut off.
- The now-playing panel shows the download of a shared file with a bar ("Downloading <title> n%"); a player who joins
  while the file is still on its way sees "Waiting for the file..." until the song starts.
- Players near someone else's dock see what it plays in the now-playing panel, with the owner's name ("Alex's dock"),
  also while it is paused or muted. Your own iPod comes first while it plays; pausing or muting it shows the dock
  you hear.

- **Dock display**: a playing dock shows a small label above it that turns to you, with the title, the album (or
  "Music Discs") and whose dock it is, for everybody within 16 blocks; "(paused)" while paused. The owner's own files
  without file sharing show other players only "<name> is listening to their own music", never the title (the owner
  sees the title). Switch it off in the
  iPod's Settings (Dock display) or with `dockDisplay` in `icraft_music-client.toml`. Long titles scroll on it too.

### Changed
- A download no longer shows in the action bar.
- Other players only see the album folder's own name of a shared file ("Album"), not the folders above it.

### Fixed
- The owner of a dock can pause, skip and see the music of their dock again after logging out and back in.
- When the server limits how many tracks a dock queue may hold (`maxQueueItems`), the dock now plays the track you
  picked; before, it played an earlier track of the list.
- Next, Previous and the end of a track keep walking through the whole album at a dock even when the server limits
  the queue (`maxQueueItems`): the list slides on to the next tracks. Shuffle and "repeat list" then work over the
  whole album too. This also works after logging out and back in (until the game is closed).
- The playing song's time counts up on its row again when the song plays through a dock (file sharing on).
- Starting another track or list at a dock always restarts the music; before, the dock could keep playing the old song
  (Next with a limited queue, or clicking a track again).

## [0.3.0]

### Added
- **World sounds** in the iPod's Settings: while music plays on yourself (a held iPod, or a dock without speakers),
  blocks, steps, mobs, weather and ambience get quieter with a short fade, like wearing headphones: Normal, Quieter
  (default), Quiet or Very quiet. Jukeboxes and other docks' speakers get quieter too; the music on you, the game's
  music and menu clicks are not changed. Saved as `worldSounds` in `icraft_music-client.toml`.
- **Disc count**: the iPod's tooltip shows how many discs it holds ("Discs: 12/32"), and so does the Music Discs row
  in the iPod screen.
- **Load all discs**: Shift + right-click with the iPod in your hand loads every music disc from your inventory at once
  (up to 32; what does not fit stays where it is). The action bar says how many were loaded.
- The playing song shows how far it is on its row in the iPod screen (it counts up while the screen is open), like
  audiobook chapters and podcast episodes already do.
- **More Settings rows**: Stereo speakers, Mute game music and Shared downloads can now be switched in the iPod's
  Settings (until now only in `icraft_music-client.toml`). The last row, **Reset to defaults**, asks on a confirmation
  page and then sets every setting back (the volume stays).

### Changed
- The iPod sits more in the middle of the dock.

### Fixed
- The saved time on audiobook and podcast rows no longer jumps back while the iPod screen is open.

## [0.2.0]

### Added
- **iCraft Manual**: a book that explains the mod in short chapters (getting started, your music, discs, dock and
  speakers, multiplayer, keys and settings), with a contents list to jump around, the real crafting recipes, a picture
  of the click wheel and of the speaker wall, and the keys you have actually bound. Craft it from a book and a
  redstone dust, right-click to read it; it reopens on the page you were reading. Every player gets one the first
  time they join a world; the server can switch that off with `giveManualOnFirstJoin` in
  `serverconfig/icraft_music-server.toml`. The pages are in English and German.
- **Manual** row in the iPod's menu: opens the manual right on the iPod (Esc goes back to the iPod).
- **Bass Boost** in the iPod's Settings: Off, Low, Medium or High. It only changes what you hear (also from a dock),
  takes effect at once and is saved as `bassBoost` in `icraft_music-client.toml`.
- **Stereo speakers**: seen from the front of a dock, speakers on its left play the left channel and speakers on its
  right the right channel (speakers near the middle, a single speaker, or speakers all on one side play both
  channels mixed, as before). Turn it off with `stereoSpeakers` in `icraft_music-client.toml`.

### Changed
- Only you can take your iPod out of a dock or break a dock that holds it, also against players in creative mode and
  operators (they see whose iPod it is). An empty dock breaks for anyone as before; explosions still drop the iPod.
  Operators can no longer take other players' iPods out of a dock.
- **Stop is now mute**: the double-click on the middle wheel button no longer stops anything; it mutes and unmutes
  that iPod just for you (its music on you, or the dock it sits in). The key `\` mutes and unmutes everything iCraft
  you hear. The music keeps running, so unmuting continues where it is now. "Muted" shows in the iPod screen and the
  HUD; a mute ends when you unmute or leave the world. Pause still pauses.
- The middle button waits a little longer for a second click (350 ms), so double-clicks are easier.

### Fixed
- The time on the playing chapter or episode counts up while the iPod screen is open (it used to change only after
  closing and reopening the screen).
- Several speakers of one dock no longer echo slightly or sound thin and tinny: they now start on exactly the same
  sample of the song, even when one file takes longer to open than another (most noticeable with shared files).

## [0.1.0]

### Added
- **Private file sharing at a dock** (off by default). With `allowFileSharing=true` in the world's
  `serverconfig/icraft_music-server.toml`, the player who docked the iPod can play their own music, audiobooks and
  podcasts for everybody near the dock: the files are copied to the server, the other players download them
  automatically (and can turn that off with `downloadSharedFiles` in `icraft_music-client.toml`), and late joiners hear
  them from the current position. The dock keeps playing when the owner leaves. Resume positions stay with the
  owner. For private use only: sharing is refused for players who are not on a private network address
  (`privateNetworkOnly`, on by default), the cache has size, per-player and age limits, and whoever runs the server is
  responsible for the licences of what is shared. Defaults: files up to 512 MB, 2 GB cache, 512 MB per player, unused
  files are deleted after 7 days (an existing config file keeps its old values).
- Music from the NAS folders can be shared at a dock like local files (audiobooks and podcasts from the NAS already could). The
  checksums of your files are remembered in `icraft_music-hashes.json`, so a big album on a network share is read once;
  while a long list is prepared the action bar shows the progress, and if a file cannot be read it says which one.

### Fixed
- Owners no longer download their own shared files.
- No more crash when you leave a world, or the server stops or restarts, while a shared file is being requested.
- Safer file sharing: the game checks the file names in a shared list before it uses them, and two players uploading the
  same file at the same time no longer break each other's upload.
- A paused song is no longer heard for a split second after closing the Esc menu (the pause is applied again right away).
- The iPod can be taken out of a dock with sneak + right-click even when something is in the off hand.

## [0.0.9]

### Changed
- Take the last disc out of an iPod in your hand with Ctrl + right-click (it was Shift + right-click, which clashed with
  sneaking). Shift + right-click now simply opens the iPod. Taking a disc out in the inventory is unchanged.
- A music disc that plays from your iPod carries on from the same second when you put the iPod into a dock (it used to
  start again from the beginning).

### Fixed
- The game's own background music no longer starts over the iPod or a dock's music while it plays for you (it comes back
  afterwards). Switch: `silenceBackgroundMusic` in `icraft_music-client.toml`.
- Music recovers by itself when the game drops the sound: after the volume was set to 0 and back, after switching the
  audio device, and after walking away from a dock and back (the song carries on at the right second).
- Previous now keeps going back when it lands on a track that cannot be played (it used to jump forward again).
- Holding Backspace in the iPod no longer jumps back through several menus; a held key only goes back one level.
- Stacking speakers on a finished 2x4 wall no longer plays the "wall formed" chime and animation again.
- Skipping tracks with several speakers at a dock no longer leaves the new track silent until the second press: the new
  sounds now wait until the old speakers have given up their audio channels.
- Breaking an extra speaker on a finished wall no longer plays the "wall broken" cue while a complete wall is still standing.
- Shuffle and repeat are saved the moment you change them, not only when the iPod screen closes.
- Speakers and docks keep facing the right way when a structure is rotated or mirrored.
- Album covers are released again when you scroll past them, so a huge library no longer fills up video memory.
- A big network library is no longer read again every time you open the iPod (at most every 30 seconds).
- The speakers of a dock now start a track at the same moment (less echo at the start).
- A song that is skipped while it is still loading no longer leaves its file open.

## [0.0.8]

### Added
- **Other players hear a dock's speakers.** Music discs that play in a dock are now heard by everybody near its
  speakers, and everybody sees the music notes. Someone who walks up while a song is playing hears it from the
  current position.
- **The dock keeps playing by itself.** It plays through the disc list of the docked iPod (with shuffle and repeat)
  on the server, so the music goes on when the player who docked the iPod walks away or logs out.
- **Only the player who docked the iPod controls it** (play, pause, next, previous, skip, stop, shuffle and repeat,
  also with the keys). Others get a message who it belongs to. Only that player (or an operator) can take the iPod
  out. When the owner plays one of their own files at a dock, only they hear it, but everybody sees the notes.
- Music discs played from a dock can be skipped through by holding Next or Previous.
- Other players can stop a dock's music for themselves: double-click the middle wheel button in the dock's iPod screen,
  or use the new key (default `\`, "iPod: Stop a dock's music for me"). Nothing changes for the owner or anybody else;
  it stays stopped through the next songs and ends when they walk away and come back, or when the dock stops.
- **Big libraries and network shares.** `extraMusicFolders`, `extraAudiobookFolders` and `extraPodcastFolders` in
  `icraft_music-client.toml` add more folders to the library (absolute, or relative to the game folder). A network share has
  to be mounted first and its mount path used (`smb://` addresses do not work). A folder that directly contains audio
  files is an album, book or show, up to three levels deep, so `Artist/Album` shows as "Artist - Album". The mod never
  writes into these folders.
- **NAS** entry in the iPod menu (between Music and Audiobooks, shown only when an extra folder is set) with a submenu
  of Music, Audiobooks and Podcasts for the extra folders; the normal pages only show the local folders.
- **Search** in the iPod menu (between Podcasts and Settings): type on the keyboard and the matching albums, songs,
  audiobooks, chapters, podcasts and episodes (including the NAS) are listed live; accents and capitals do not matter
  ("avici" finds "AVĪCI"). Enter or a click plays or opens the result, Backspace deletes a letter, and the Menu button
  of an opened result goes back to the results.
- Long titles scroll through the row when it is selected, so names that did not fit can be read in full.
- Taking the iPod out of a dock keeps the music going for you: your own song carries on in your ears from the same
  second, and a music disc the dock was playing continues at about the same position.

### Changed
- The library is scanned in the background (when you join a world and when the iPod opens), so a big library or a slow
  share no longer freezes the game; the lists update when the scan is done ("Scanning library..."). Album covers also
  load in the background, and animated dots after the title show that a scan is running.
- Saved audiobook and podcast positions now live in `icraft_music-progress.json` in the game folder instead of inside the
  library (an old `ipod/.icraft-progress.json` is read once as the starting point and left alone).
- Songs no longer remember where you stopped and the song list shows no saved time: they always start from the
  beginning. Only audiobook chapters and podcast episodes resume.
- Ogg files up to 256 MiB are read into memory instead of memory-mapped, so a network share that disappears while a
  song plays ends the song with a message instead of crashing the game.
- Music discs in a dock are played by the mod itself instead of the game's own disc player, so they can start in
  the middle. Discs played from an iPod you hold are unchanged.
- The selected row of the iPod list is a dark grey bar with white text.

### Fixed
- A dock that already held an iPod before this version had no owner, so nobody could control it (and no notes or
  sound followed). It now belongs to the first player who uses it.
- Putting an iPod that is playing into a dock no longer leaves the music stuck and impossible to resume. A song or
  chapter carries on through the dock's speakers; a music disc is handed to the dock and plays from its start.
- A dock without any speaker now plays its discs in its owner's own ears (it was silent).

## [0.0.7]

### Added
- **Docking station.** A new block that holds an iPod and plays it through speakers. Right-click it with an iPod to
  dock it, with an empty hand to open the iPod, sneak + empty hand to take it out. Breaking the dock gives the iPod back.
- **Up to 4 speakers per dock.** Sneak + right-click the dock with an iPod to link that iPod to it, then right-click
  speakers with the iPod to add them (right-click again to remove). Speakers must be within 32 blocks of the dock.
  Every speaker plays the music, and the music keeps playing while you walk around.
- **Big speakers**: 8 speakers built as a block 2 wide and 4 tall, all facing the same way, count as one big
  speaker that carries twice as far as a single one.
- **Forming a big speaker has an animation**: when the last speaker of a 2 x 4 wall is placed, the wall lights up row
  by row from the bottom with a rising chime, note and spark particles, and a small burst on top.
- Breaking a big speaker makes a low, off-key note and a puff of smoke from all its speakers.
- **Music notes** rise from the speakers while they play.
- **Keys** for Play/Pause (`P`), Next (`]`) and Previous (`[`), shown under iCraft in the controls and changeable
  there. They work for any playing iPod, also one in a dock.
- **Apple Lossless (ALAC) files** in `.m4a` and `.m4b` containers play (the format iTunes and Apple Music use for
  lossless music). The decoder is bit-exact with ffmpeg on the files I tested (16 and 24 bit, 44.1 and 48 kHz).
- The licence notice for the bundled Apple Lossless decoder is in `THIRD_PARTY.md`.

### Changed
- An iPod can no longer be linked directly to one speaker; use a docking station. Existing speaker links on iPods are
  removed. An iPod that is not in a dock plays in your own ears.
- Songs now remember their position while they play through a dock's speakers (before: while linked to a speaker).
- Speakers carry further: a single speaker can be heard up to 32 blocks away (was 16), a big speaker up to 64 (was 32).

### Fixed
- Breaking a speaker, or a big speaker, now removes it from the dock (it no longer keeps using one of the 4 slots).
  The people nearby get a message. A broken big speaker no longer keeps playing as a small one.
- The speaker did not drop as an item when mined in survival. It now drops with a stone pickaxe or better.
- `.m4a` music files from iTunes / Apple Music did not play (they are Apple Lossless, which was not supported).
  Unsupported audio codecs inside an MP4 file now say which codec it is in the log.

## [0.0.6]

### Added
- **Audiobooks.** A new Audiobooks entry in the menu lists the books in `ipod/audiobooks`: one folder per
  book, with the chapters as files (or one `.m4b` file). The iPod remembers where you stopped in every chapter
  (also after quitting the game) and carries on from there, a couple of seconds earlier. Chapters play in order
  and stop after the last one; shuffle and repeat do not apply. The book list shows the saved time.
- **Podcasts.** A Podcasts entry in the menu, working like audiobooks: put one folder per show in `ipod/podcasts`
  and the episodes inside it. Shows can have a cover, episodes play in order and stop after the last one, and the
  iPod remembers where you stopped in every episode. Opening a show highlights the next episode you have not
  finished.
- **M4A and M4B files** can be played (AAC audio). Chapter markers inside an `.m4b` show up as chapters in the list,
  and Next/Previous jump between them. Known limit: AAC files that use "noise substitution" (for example files
  made with ffmpeg's built-in encoder at default settings) play with silent gaps.
- **One library folder**: put music in `ipod/music/<album>` and audiobooks in `ipod/audiobooks/<book>` (inside the
  game folder). The old `ipod_music` folder is still read for music.
- **Hold Next or Previous** to skip within the song: after a moment it jumps 10 seconds ahead (or back) about
  every 0.4 seconds until you let go. A quick click still changes the track. Works for songs and audiobook
  chapters, not for music discs. Nothing happens while paused.
- **Songs remember where you stopped while the iPod is linked to a speaker**, like audiobook chapters: pausing,
  stopping, switching songs or quitting the game saves the position, and playing that song again carries on a
  couple of seconds earlier (the list shows the saved time). Without a linked speaker songs still start from the
  beginning. A song that played to the end starts over next time.
- The licence notice for the bundled JAAD decoder (public domain) is in `THIRD_PARTY.md`.

### Changed
- Relinking a speaker while a file plays now carries on at the same second instead of restarting the song.
- Tracks and chapters are sorted naturally (`Track 2` before `Track 10`).

### Fixed
- Songs whose file names contain numbers now play in the right order (`Track 10` no longer comes before `Track 2`).

## [0.0.5]

### Added
- **Unlink a speaker**: right-click the speaker an iPod is linked to once more. Linking another speaker switches the link.
- Changing the link (link, unlink or switch) while a song plays restarts that song from its beginning on the new
  output (the speaker or your own ears). If the iPod is paused, this happens when it plays again.

### Changed
- The speaker link now remembers its dimension. **Existing links must be set again** (right-click the speaker).

### Fixed
- The highlighted row in the track list now follows the song when you press Next/Previous, and when the next
  song starts by itself.
- A speaker at the same coordinates in another dimension no longer counts as the linked speaker.

## [0.0.4]

### Added
- **Shuffle and repeat.** New Settings page with `Shuffle: On/Off` and `Repeat: Off/List/One`. Both are
  global (stored in `config/icraft_music-client.toml`, not per iPod) and take effect immediately, also while a
  song is playing. Next/Previous follow the shuffled order.
- **Top-level menu** (Music, Settings). The iPod now opens on it; the Menu button goes up one level.

## [0.0.3]

### Added
- **Autoplay**: when a song ends, the next track of the same list starts. Without repeat it stops after the last one.
- A track that cannot be played shows the "Could not play" message and is skipped. An album of only
  broken files stops instead of looping.
- MP3, FLAC, OGG and WAV are decoded inside the mod, streamed from disk, with seek support in the decoders.
  ffmpeg is **no longer needed**.
- The iPod holds up to 32 discs (was 8). A dyed iPod keeps its discs, speaker link and name. A white iPod recipe was added.
- A cyan iPod, and a larger iPod GUI.
- `Singles` / `Einzeltitel` name for loose files in `ipod_music`.
- `THIRD_PARTY.md` (licence notice for the bundled JLayer, LGPL) is included in the jar.
- Log warnings for cover images that fail to load, for decoding errors during playback, and for file
  names the game cannot read (a launcher without a UTF-8 locale breaks symbols like `Ī`; set
  `LC_ALL=C.UTF-8` for the launcher).

### Changed
- Discs are stored in the mod's own component and every iPod has an ID, so a playing song belongs to one specific iPod.
- Ogg files are memory-mapped instead of loaded whole; the 256 MiB file size limit is gone (2 GiB per file).

### Fixed
- After a track failed to load, the sound engine ran out of streaming channels ("Maximum sound pool size 8
  reached") and no file could play any more, most visible with a linked speaker.
- Missing lang key for the Singles album.
- MP3 decoding failed in development runs because the library was not on the game's classpath.
- Per-tick disc check no longer copies every disc.

## [0.0.2]

### Added
- Maximum file size limit and an error message when a track fails to load.
- iPod colours (each with its own item, texture, recipe and GUI skin).
- The bottom-right "now playing" panel shows the cover, title and album, and follows song changes.

### Fixed
- The HUD did not update when the song changed.

## [0.0.1]

### Added
- iPod item and speaker block, click-wheel GUI inside the iPod graphic, play/pause, next/previous and a
  volume bar that is saved to the config file.
- Plays vanilla music discs and your own files from `ipod_music`, with album folders and cover art.
- English and German language files.
