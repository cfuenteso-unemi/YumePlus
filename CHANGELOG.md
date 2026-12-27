# Changelog

All notable changes to Yumeiro.

Older entries name files under `docs/`. Those notes moved to a private repository on 2026-11-25; licence texts
are now in [`licenses/`](licenses/).

## v2.7.3: winter theme, a new download engine, Shorts providers, your feedback shapes the feed, and an app that stays up

Everything that changed since v2.7.2. The numbers in brackets are the items on the owner's list (22 to 26 Dec 2026),
the GitHub issue (#109) and the StreamLah requests (SL #n) each change answers.

### Added

#### Player and playback
- A second video engine, libmpv, next to Media3, with an engine choice: Auto, Media3 or mpv. Auto plays a file
  that Media3 cannot read (WMV, RealMedia and other containers) on mpv at once, and a video that crashes one engine
  plays on the other next time.
- The seek bar shows the part of the video that is already loaded or downloaded, updated live (item 10).
- A "You're watching" card with the title's details over a paused video (item 9).
- Bookmarks in the player: save a moment, and the title page lists it as "S01E05 - 12:34 - date" (item 54, SL #44).
- A Mute button in the player, and a setting for the size of the player controls (item 51, SL #36).
- The player opens in Portrait, Landscape or the video's own orientation (Settings › Player), and captions go down
  to 40 % (item 49, SL #32).
- Settings › Player › Swipe between episodes, on or off (item 55, SL #47).
- Play Live TV in the same player as videos, the Yumeiro player, any installed player, or Ask every time (item 46,
  SL #21).
- Miniplayer: it snaps to the nearest corner and remembers it, and throwing it off the side closes it (item 45,
  SL #20).
- Preferred audio languages in order (Settings › Quality and audio): the player picks the first language on your list
  that the video has (#109 item 4).
- Dubs given as separate audio files are offered in the Audio menu, with their language names (item 26).
- AI dub from the Audio menu as a real audio track. It works without a subtitle file and says plainly when the
  current engine cannot play it (items 1 and 22).
- Subtitles from speech (subtitle menu) for videos that have none: offline on the phone after a one-time download of
  a small speech model, or with your own Yumeiro AI provider's speech-to-text, with an optional translated track.
  They come back the next time you play the video (#109 item 5).
- Subtitle fonts: built-in font families, or import your own .ttf / .otf. The whole subtitle style now also applies on
  mpv, for every subtitle type (item 18).
- Settings › Streaming: Let me pick a source, Auto switch on failure, Autoplay, Next episode, Recaps and quality
  badges (item 30).
- Source badges on every stream, an i button and a Source details sheet with the stream's information
  (item 34).
- Video user agent setting, and the steps a server took to refuse a stream are listed in the diagnostics log
  (item 20).

#### Titles, Home and Yumix
- A background trailer on title pages, full screen on request and in your language when there is one, with a clear
  age badge (items 11 and 43, SL #45).
- Tracker ratings on the title page and scores on list posters (item 5). Each rating chip shows the source's real
  mark (items 12 and 29).
- Settings › Title pages & ratings: choose rating sources (Kitsu score added), the poster and advanced title page
  options (items 29 and 31).
- Raw extension title names as an option (item 43, SL #45).
- Search all sources from a title page, with text you can edit (item 56, SL #31).
- Title-page tab rows glide in like every other in-page tab (item 7).
- Home shelves mix in every installed extension, not only Yumeiro (item 35).
- Yumix remembers the section you picked (for example Series) and the scroll position when you come back from a title
  (#109 item 3).
- Yumeiro WWE: a built-in WWE page from WWE's own free YouTube channels (item 39).
- Page skeletons instead of spinners, shown after 180 ms (item 33).

#### Your feedback
- Interested / Not interested and More like this / Less like this on titles, manga and novels: long press or the
  title page. Includes an "Interested" badge, a 3 s Undo and row Show more / Show less (items 58 and 59).
- Quick-hide x on Home cards (off by default) (item 58).
- Yumeiro learns from what you watch, skip and search, and uses it for Home, Continue watching, explore and search
  suggestions (item 64).
- Settings › Privacy › Manage my feedback lists every choice. You can undo one, or clear all (item 63).

#### Music
- Queue control: remove from queue, Play next, Move to end, Don't play again and snooze (item 60).
- A taste profile from what you play fully, skip and search, used for Mix and recommendations. Artists can be
  recommended more or less (item 61).
- A "Fans of ... also play" row from similar artists (Last.fm). Don't recommend is respected (item 61).
- Remove songs from history and Speed dial, and Don't play again from history (item 62).
- Music cache: songs you play are kept for 15 days and half-played songs finish caching. You can switch it off, set
  the days and a size limit, and remove single songs from the list (item 17).

#### Extensions and sources
- Shorts providers: pick which installed Shorts sources fill the Shorts feed, in the order you choose. Sources show
  their repository, language and Healthy / Degraded / Down, with Reset and search. There is an Auto-skip switch, and
  a new source appears without a restart. Shorts sources are kept apart from regular video extensions. After an
  install you choose Add to Videos, Shorts or Both. The Settings › Shorts page sets the anime default speed (item 84).
- MiruTime plugins: add a MiruTime index.yaml or a single .lua file (also from your phone's storage). Novel, manga and
  video plugins run in a sandbox with no access to your files, apps or home network (#109 item 6).
- Seanime extensions: they show in the extension list, in Providers and on the Scripts page, and in Add anything.
  Torrent add-ons work for titles without TMDB / IMDb ids (item 44, SL #35).
- NovelSourcery (Tsundoku) novel repositories work in Novels (item 48, SL #28).
- Yumeiro Space › Add anything: paste a link or pick a file. Yumeiro detects what it is first and adds it in one tap
  (item 32).
- Reorder extensions in "Show videos from", per profile and with the D-pad on TV (item 38).
- The repository name is shown next to the provider name everywhere (item 79).
- Extensions are grouped by language in "Show videos from" and Settings › Extensions, with a count per language
  (item 80).
- The Extension settings page has repositories in order and per-site security checks (Verify, Block, Allow,
  Auto-verify). It also has a pop-up manager per extension, and tools (item 65).
- Open site in the app for extensions, Tachiyomi sources and novel plugins that will not load (item 50, SL #34).
- Source status: health per source, recent checks, groups, Retry, Reset, Disable and "Notify when down" (item 67).
- Real provider logos on Home, Source status and "Show videos from". Settings has Show provider logos and Clear logo
  cache, and you can set your own logo per provider (item 68).
- Real logos and icons instead of letters across the app (Refract, SubDL, trackers and integrations), and new profile
  faces (items 6, 12, 14).
- Extension compatibility with the apps people move from:
  - the CloudStream 4.9.1 library;
  - the WebCrypto crypto global for script plugins;
  - Zangetsu helpers;
  - Aniyomi torrent support (.torrent, TorrServer, choosing a file);
  - Mihon's image decoder and libarchive;
  - Cronet for CloudStream plugins;
  - LNReader 3 plugin modules;
  - Mangayomi string helpers;
  - MiruTime pow_solve and webview_fetch;
  - Hikari bundles.
- Busy servers are asked once more before giving up, and a server that is still down says so (item 24).
- A link format that was only guessed from its address is detected again (item 40).

#### Accounts, services and devices
- Debrid accounts (Real-Debrid, AllDebrid, Premiumize, TorBox) play magnets and file-host links as direct files
  (item 4).
- Search movies with your Telegram account's bots. Results offer Play and Download, and the add-bot button sits with
  the bot chips (items 3 and 16).
- Jellyfin: sign-in works on Jellyfin 12, with Libraries, Collections, Playlists and Live TV rows including the guide
  (item 47, SL #22, #26).
- MangaBaka tracking for manga and light novels (Settings › Tracking › Manga & novels). Sign in through the browser
  or with a personal access token. Link a series from the Track button (or type id:123), and chapters you finish move
  the entry forward. Reading never adds a series or marks it completed. Score, volumes and dates change only when you
  edit them.
- Tracking lists on the Library itself, and the Library says when no tracker is connected (item 13).
- Real integration marks on Settings › Tracking (item 14).
- Discord "Now playing" status for what you watch, read or listen to. Nothing is shared until you sign in to Discord
  in Settings › Privacy & tracking, and it adds no SDK to the app.
- Settings › Sync: a TV gets the phone's extensions on the home network by scanning a QR code (item 57, SL #6).
- An optional personal TMDB key. The shared default keeps working.
- Audio Stories in Yumeiro Space: LibriVox, Internet Archive (Bangla and old-time radio), AudiobookBangla and your own
  RSS feeds, with 18+ stories age-gated (item 19).
- Offline gallery: downloaded movies, series, videos and songs in one place (item 23).

#### Downloads
- A new download engine:
  - Downloads queue in order and start as soon as a slot is free. Settings › Downloads sets how many run at once (1
    to 5, changed live) and the connections per file (Auto: 8, or 4 on low-end phones).
  - A download that loses the network waits and resumes where it stopped, also after the app is closed.
  - A server that ignores partial requests restarts the file cleanly instead of corrupting it.
  - A file whose size does not match is marked failed (the partial file is kept) instead of "done".
  - The Downloads list says why a file is waiting (item 85).
- The download folder is sorted by category and title (item 52, SL #39).

#### Look and feel
- Winter theme (1 Dec to 6 Jan, or On / Off in Settings › Look & feel › Seasonal): aurora, fairy lights, falling snow
  you can stir with a touch, and a once-a-day greeting on Home and the opening screen. It never runs in the player or
  the reader, and stops on TV, with Battery saver, with animations off and on low-end phones (item 83).
- Settings › Look & feel › Opening animation (item 53, SL #41).
- Strict follow card for the community links (no Later / Back / swipe away), a 10 s countdown after a link, and it
  asks again only two months after you follow (item 36).

#### Diagnostics and safety
- Diagnostics: health per feature (Healthy / Degraded / Failing) with a kill switch per feature (item 72).
- Safe Mode after repeated start-up crashes (item 70).
- A log you can filter by time (last hour, 24 h, 7 days, all) and search (item 75).

### Changed
- Providers, Add-ons and Library settings are grouped, with shortcuts at the top, instead of long lists of cards
  (items 66 and 69).
- Errors read as plain sentences with one clear next step: no exception text on screen, for example on a failed
  download (item 76).
- When you are offline, Play on a title says Connect to play and waits; downloaded episodes still play (item 76).
- A failed extension card says Extension unavailable with a one-tap Reload (item 76).
- A failing tracker, extension or server is paused and retried on its own (30 s, then longer), and it no longer slows
  everything else (circuit breaker, item 71). A tracker that keeps failing is skipped for its cooldown, and its
  updates stay queued.
- Library posters open the title page first, then the source search (item 15). Tracked titles open their catalog page
  by id, then by every known name.
- Hikari extensions with risky findings go through the same review sheet as CloudStream instead of being blocked.
- Reddit loads through the in-app browser (reddit.com), so it keeps working when its public API refuses requests.
- Missing translations fall back to English instead of showing keys.
- Translations brought up to date in 14 languages (Thai and Hindi to 99 %; Bengali, Arabic, German, Russian,
  Ukrainian, Polish, Simplified Chinese, Korean, Indonesian, Spanish, Persian, Italian and Vietnamese updated).
- Glass effects use a lighter tier on 4 GB and weak-GPU phones.

### Fixed

#### Crashes and the app closing
- The app closing by itself ("closed unexpectedly", v2.7.2 reports on Android 17). Extensions that never answered each
  held a shared thread until none were left. They now run in their own lane (24 at a time, 12 on low-end phones) with
  a 90 s limit per request (item 28).
- The script engine (QuickJS 1.1.4) no longer crashes while it closes.
- Speech-to-subtitles no longer closes the app on its first run (#109 item 5).
- Network calls that fail no longer close the app. Extensions' ignoreSSL is honoured like in CloudStream.
- "Try again" on the YouTube home error card, and Retry on the music server and Telegram channel error rows, no longer
  close the app.
- Two causes of sudden closes found by stress tests:
  - the video player's progress bar read the player from a background thread;
  - Yumix home built its category list on the main thread (up to 0.7 s frozen on low-memory phones).
- A "never show again" choice for extension pop-ups is no longer lost when you make it right after the app starts.
- A crash you see ends on Yumeiro's recovery screen (Try again / Close). A crash in the video engine plays the next
  video on the other engine, without looping. Three crashed starts in a row open Safe Mode (item 70).
- Closing the crash recovery screen no longer writes a second crash report for the same crash.
- Crash reports name the error type, and a freeze is reported while it lasts. One freeze no longer hides the next
  (item 70).
- Android 7: subtitles on mpv could crash the app (FreeType and the system's private HarfBuzz); YTG Cloud and Miru keys
  now work there.

#### Player
- Wrong movie or series playing from a cover: the cover you tapped is the one that plays, even when its address moved
  (item 25).
- mpv could show no picture:
  - with a TextureView;
  - before the screen surface existed;
  - when the hardware decoder gave nothing (it now falls back to software).
- On Android TV, mpv opened the decoder twice and hung.
- Ad frames are never treated as players (item 2).
- mpv sends the stream server's session cookies, a passed browser check and the video user agent, like Media3. Fixes
  HTTP 403 on streams that play in other apps (item 20).
- Downloaded anime episodes with no audio (spliced HLS with a silent intro), and web pages or style sheets saved as
  "videos" (item 42).
- Downloads leave out a silent extra audio track.
- A Windows Media or RealMedia file named .mp4 took 9 to 13 seconds to start. It now opens in the second engine at
  once (under a second on Android TV).
- The next video in the second engine could play sound with no picture. The screen is now handed over only after the
  previous video has fully closed.
- Seeking in downloaded and local files is faster (local files are read ahead in larger blocks).
- Closing a video and reopening it quickly no longer lets the old player be released under the new one, also when a
  low-RAM phone takes seconds to rotate.
- The engine switch keeps the new mpv player.
- mpv no longer spends 4 s scanning fonts before the first video moves.

#### Extensions and sources
- Installed extensions missing from "Show videos from" (item 78).
- Secondary profiles saw every extension installed on the phone. Every new profile is now a fresh instance (items 21
  and 81).
- The "Other extensions" switch in Video quality & playback was ignored before Settings or the player had loaded it
  (item 82).
- Repositories that work in CloudStream, Vega or Stremio failed in Yumeiro. Every plugin list of a repository is now
  read, on any branch (item 41).
- Clown IPTV Indian channels did not play (item 40).
- Shorts keeps the order you chose for Shorts providers. A Shorts source that is down no longer stalls the feed, and
  provider calls run off the main thread (item 84).
- Extensions say which Android version they need, instead of failing on Android TV 7.
- Add-ons page: Update right after Check did nothing (a tap during another job now waits its turn).

#### Screens
- Yumix card switches in Settings did not hide their Home shelves (item 16).
- The Telegram loading spinner that never ended (item 33).
- Manga translations were drawn outside the speech bubble (EN → AR) (item 37).
- Search all sources lost the title when the Android TV 7 keyboard cleared the box as it opened (item 56).
- On Android TV, Yumix home never settled after D-pad moves in the "Upcoming" row (the Coming up carousel scrolled
  itself forever).
- The winter theme could stall the screen for over a second on older TVs. When the winter scene slows a device down,
  it stays lighter on the next start too, until you change the seasonal or snow setting.
- Back from a far tab fades through like the tab bar, instead of a long slide across Music.
- Back from a title keeps Yumix where it was: the scroll anchor no longer fights your own scrolling, and on TV the chip
  bar no longer pushes the feed 96 px down.
- The Library Tracking See all / Connect buttons are full-size touch targets (48 dp).

### Performance and reliability
- Extension calls and plugin loading run at background priority. The shared network client uses 10 s connect and 30 s
  read timeouts.
- The system WebView starts on a worker thread before the headless browser check (item 73).
- No regex is compiled, and no time-zone data is read, on the main thread. Startup reads the mpv crash marker and the
  Shorts picks in the background.
- Title pages use one cached answer for companies and the TMDB score.
- The app is split into small core modules (errors, circuit breaker, common, diagnostics, metrics, network), with
  layer rules checked in CI (item 74).
- Every release now passes a reliability suite (repeat runs, stress, low-RAM phone and Android TV) before it ships
  (item 77).
- Player first-open time on real devices is still being measured (item 73). It will be confirmed after this release.

## v2.7.2: no more app closing during playback, websites checked when you add them, upload to YTG Cloud, manga translation, and Refract lists

The fixes for the app closing during playback, plus websites checked when you add them, profiles that are fully
separate, manga translation, upload to YTG Cloud, and Refract lists. Each fix was checked in the real app on Android
emulators (phone API 36, a low-memory API 33 phone, and Android TV where it applies), with a test that failed before the
fix and passes after it. What needs a real phone or a real account is listed for manual testing.

### Added
- Refract shows your data, not only "Connected". Library › Tracking has a Refract tab with your Library (by status),
  your Watchlist and your custom Lists, read from Refract's API with your personal key. Smart lists are left out
  because Refract's API does not serve them yet.
- Stream details › Tracker has a Refract row. It finds the title in your Refract library (or by name), shows its
  status, and lets you change it. New episodes and finished films go to your Refract history.
- A Refract key without a needed permission now says which one to add. New keys need Profile read, Library read and
  write, Lists read, and History read and write.

### Fixed
- Slow extension homes (CNC Verse Mobile's PixarM answers in about 45 s) failed with "The server took too long to
  answer", because Yumeiro gave each home row 25 s. Home rows and searches now get CloudStream's own time: what the
  extension asks for (5 s to 8 min), else 2 minutes. Rows still appear one by one as they arrive.
- An extension's own security check (AnimePahe's Cloudflare check) was closed by Yumeiro when Yumeiro's own background
  check had judged the site blocked, so the extension never got its pass and its home came back empty. The extension's
  check now runs as it does in CloudStream; only a check whose own page is a firewall block, or a site you paused,
  is closed.
- An empty home from an extension with settings said "needs setting up" even when the site was behind a browser
  check, a firewall or an error. It now shows that reason and its fix; "needs setting up" is kept for sites that
  answered but showed nothing.

### Stability
- The app no longer closes by itself during long playback. A web page drawing under the full-screen player, and a
  crashed page renderer that took the whole app with it, were the causes. Pages stop drawing while the player covers
  them, a renderer crash only reloads its page, and memory is freed early when it runs high.
- When Android ends the app, the next start says why (for example "killed for memory"), and the crash report
  includes it.
- Bug report: Share now saves one structured file (problem, what you were doing, app and device, recent log, memory)
  and shares that file.
- An idle app stays quiet: the next-episode helper sleeps until something plays again.

### Websites as sources
- Adding a website checks it first: it must open, list titles, search, open a title page and show a player. You get a
  pass or a fail with the reason (sign-in wall, copy-protected player, human check, unreachable). One engine reads every
  site; no site has its own code.
- HTTP 403 fixes: every playlist, segment, key and subtitle request carries the site's headers, the site's Referer and
  Origin are never dropped, and expired signed links are fetched again instead of failing.
- Faster: a site's link hosts are tried at the same time instead of one after another.

### YouTube downloads
- Audio-only choices show their size.
- AV1 is offered on Android 10 and newer, and the size updates when you change the codec or the audio track. Sizes
  that are estimates say "about".

### Profiles
- Each profile is fully its own: tracker sign-ins, extension on/off and auto-update switches, watch history and
  lists. Profiles that existed before this update start signed out of trackers once.
- The main profile can be reset but not deleted.
- "Show videos from" lists every installed extension on every profile (it showed 5 on some profiles).

### Manga translation
- Translate pages offline with Google ML Kit, or online with Google, Gemini or Groq (your own free key). Only the text
  found on the page is sent, never the image.
- OCR speed and accuracy, reading order, and text style (font, size, colour, fill) with a live preview; switch between
  the original and the translation; translate a page or chapter again without reloading it.

### YTG Cloud and Telegram
- YTG Cloud has "Upload from device": any file up to your account's limit (2 GB, 4 GB with Premium), with progress and
  cancel.
- Telegram opens at the top of the page, not halfway down at Continue watching.
- A broken Telegram library no longer spins the CPU, and a damaged cloud part no longer closes the app.

### Library and notifications
- Offline videos start and seek faster. You can hide episodes in a title, and My titles has category tabs.
- New-episode notices come once per episode, whatever the time zone. New episodes can download automatically (off by
  default; Wi-Fi only and a free-space floor).

## v2.7.1: CNC Verse, subtitles at the bottom, the mini player and My List

A small update with fixes the owner reported after v2.7.0. Each was checked in the real app on an Android emulator
(phone API 36) with a test that failed before the fix and passes after it.

### Fixed
- Extensions whose cards have a poster but no title (CNC Verse: Netflix, Prime Video, Hotstar, Disney, Marvel,
  Star Wars and Pixar) showed empty pages, because Yumeiro dropped every card without a title. These cards now show
  as poster-only cards, as in other CloudStream apps; cards with neither a title nor a poster are still skipped.
- Subtitle style › Height from bottom at 0 still left a gap above the bottom. 0 now places the subtitles on the
  bottom edge of the video.
- On the player page, tapping a title in More like this closed the stream. The stream now goes to the mini player
  and keeps playing while the title's page opens.

### New
- My List on the player page: the action bar (Details, Subtitles, Download, My List, Like, More) has a My List
  button. It adds the title, then shows its status (Watching, Watch later, On hold, Completed or Dropped); tap it to change
  the status or remove the title.

### Needs a real phone
- CNC Verse playback: its pages now load in Yumeiro, but its video links come from its own site, which refused the
  test emulator (outside Bangladesh and India). Playback needs checking on a real phone.

## v2.7.0: YTG Cloud, websites as sources, a new player

Save episodes to your own Telegram as a cloud drive, add a website by its address and watch from it, and meet a
redesigned player. Every fix below was checked in the real app on Android emulators (phone API 36, phone API 33
low-RAM, Android TV API 34 and API 24) with a test that failed before the fix and passes after it. What still needs a
real phone, a real TV or a real account is listed at the end and on [yumeiro.click/changelog](https://yumeiro.click/changelog).

### New
- YTG Cloud: Download › YTG Cloud saves an episode to your own Telegram (Saved Messages or a channel you own) instead
  of your phone. Choose a folder and a file name template, optionally encrypt it on the phone first
  (XChaCha20-Poly1305 with your passphrase), and files over 2 GB are split and joined again when you play. YTG Cloud
  has Files (folders, rename, move, delete, play without downloading), Insights (space used, largest files,
  duplicates) and Settings. Library marks cloud titles with a badge. It uses your own Telegram app id and the Telegram
  sign-in already in Yumeiro.
- Several Telegram accounts: Add more than one Telegram account and pick the default; the Telegram page and YTG Cloud
  both use it.
- Websites become sources: Type a website's address in Add anything (for example a movie site) and Yumeiro turns it
  into a source: its latest titles and categories, search, title pages and playback in Yumeiro's player. Manga and
  novel sites open in the Manga and Novels pages. Sites are managed like extensions (refresh, rename, content type,
  sign in, pin to Yumeiro Space, remove). Sites that need a login or block automated visits may not work.
- A new player look: Round glass buttons that stand on their own, a title pill with the source, resolution, codec and
  audio badges, the elapsed time, the bar and the time left in one row, a lighter shade over the video and a
  Screenshot button that saves to Pictures › Yumeiro. Only the look changed: every button does what it did before. On
  TV the buttons are a little larger and grow when focused.
- Speak subtitles (AI dub): Player › Subtitles › Speak subtitles reads each subtitle line aloud with your phone's
  text-to-speech voice while the video plays quieter. It works with translated subtitles too. The voice quality
  depends on the voices installed on your phone.
- Clock, battery and read ahead: The player can show the time and your battery level, and Settings › Video player ›
  Read ahead sets how far ahead streams are buffered.
- Time subtitles by speech: Subtitles out of sync? Time them by speech lines them up with the dialogue, on the phone.
- Find subtitles inside translation: Translate subtitles has its own online search, so you can find a subtitle in
  another language and translate it without leaving the sheet.
- Your downloader: Settings › Downloads › Download with: Yumeiro's own downloader or an external download manager you
  already use. HLS streams now download several segments at once (Connections per download), in order.
- Mihon and Aniyomi backup: Settings › Backup › Export for Mihon / Aniyomi saves your library as a .tachibk file.
  Yumeiro's own backup also keeps chapter counts and covers of your own titles.
- Refract and two-way tracking: Refract joins the trackers (with your personal key), and progress you make in a
  tracker comes back into Yumeiro.
- Your YouTube library: After Google sign-in, YouTube and YT Music show your liked videos, liked songs and every page
  of your playlists, also for brand-channel accounts.
- Reader: rotation and loading: The manga and novel readers can follow the phone, stay portrait or stay landscape.
  Reader settings › Loading can load a whole chapter at once in original quality and get the next 5 to 10 chapters
  ready.
- Websites next to extensions: Websites you add have their own Websites section on the Extensions page, and Yumix ›
  Show videos from has a Websites group where each site can be switched on or off. Their titles show in feeds, search
  and Yumeiro Space, and backups keep them (without their cookies). Removing a site also clears its pin and default.
- Network settings for hard sites: When a site blocks your network, Yumeiro can look it up over encrypted DNS
  (Cloudflare, Quad9, Google or AdGuard) or go through your own HTTP or SOCKS5 proxy (Settings › Network). A site's
  human check is shown to you once and its pass is reused; Yumeiro never solves checks by itself and ships no VPN
  servers.
- Modern encryption on older Android: On Android 7 to 9 (many TV boxes) Yumeiro now brings its own up-to-date
  encryption (Conscrypt), so sites that only speak TLS 1.3 open there too. Settings › Network › Modern TLS engine can
  switch it off.
- Your own WireGuard: Settings › Network › Use WireGuard: paste or import a WireGuard config from your own server or
  provider and Yumeiro's traffic goes through it. The config is stored encrypted on the phone and never shown again;
  Android asks once before the tunnel starts. Yumeiro ships no servers of its own.
- My titles and library search: My titles has All, Favourites and Watching, videos already in My titles can be hidden
  from All videos, and the Library video tab and the Manga and Novels shelves have a search box.

### Fixes
- Up next and episode order: The up-next countdown stops when you tap Play now, and the next episode is the next one,
  never one further on.
- Seek bar and resume: The seek bar no longer sticks at the start while the video plays on, each episode keeps its own
  position, and the next episode shows its own artwork while it loads.
- Dub and the right title: A server list an extension had not finished is no longer used for the next episode (the
  Hindi dub could vanish between episodes), and a same-named remake from another source is no longer played instead of
  the title you chose.
- Extensions that need more: Extensions that need a screen to start wait for it instead of failing, paged-only
  searches work (XD Movies, Vega, HDhub4u and more), an extension's own security check window is kept for you instead
  of being closed (XD Movies), and SkyStream script sources get real timers and parallel requests, so ScreenScape and
  most TJ plugins load again. JioTV Plus links with several ClearKey pairs play, and extensions with a space in their
  name (CNC Verse) are kept.
- Android TV freezes: Site checks and Hikari now open at most two hidden pages at once, which removed the freezes we
  could reproduce on Android TV.
- Updates, history and notices: Background checks for new episodes and chapters also load the extensions that start
  later, History records what you watched, and Tap to read / Tap to watch in a notification opens the title.
- Small things: Yumix cards you switch off leave the bar and the page, the lit pill under the player lines up with the
  bottom bar, dialog buttons have their own colours again, a downloaded episode is still found after its episode data
  changed, and a missing source no longer tells you to update the app.
- YTG Cloud uploads: Saving to YTG Cloud works with the Telegram library bundled in the app (every upload failed
  before), and a file saved from this phone plays back from Telegram right away instead of stopping early.
- Offline manga and saved videos: Saved manga pages show their picture at once when you turn the page, and jumps in a
  saved video land on the nearest key frame without a long wait.
- More websites play: Sites built on the DooPlay WordPress theme (for example mlfbd.best) list their servers only when
  you tap them; Yumeiro now asks the site for each server itself, so their titles play. Picking one site in Show
  videos from opens that site's own page.
- Security: Script sources can no longer read or use the Google / YouTube session from the YouTube sign-in, novel
  plugins can't reach devices on your own network, and website pages are size-limited.

### Still being checked
- Real devices and accounts: YTG Cloud with a real Telegram account (a live run signed in, saved in parts, saved
  encrypted, renamed, copied, deleted and signed out; playing back from Telegram was fixed after that run and waits
  for one more live check), several Telegram accounts, Star Sports from JioTV Plus on an Indian network, Speak
  subtitles with real voices, Refract and tracker sync with real accounts, the YouTube library with a real Google
  account, the new player and long sessions on a real Android TV, Time subtitles by speech on real films, the first
  jump in a saved video on a real phone, and sites such as hamyra.xyz whose player asks for a human check on every
  play. Downloads without sound could not be reproduced on six kinds of streams; if it happens to you, please send the
  title and extension. CNC Verse shows in the CNC repository once the extension list is rebuilt after release.
- mlfbd.best plays on the API 36 phone emulator but found no stream on the API 33 low-RAM emulator; it waits for a
  check on a real low-RAM phone.

## v2.6.4: steadier pages, bigger player buttons, less memory held

A stability release. Every change below was checked in the real app on Android emulators (phone API 36, phone API 33
low-RAM and Android TV API 34), each with a test that failed before the fix and passes after it. Checks that need a real
low-end phone or a real TV are listed as open on [yumeiro.click/changelog](https://yumeiro.click/changelog).

### New
- Yumix opening choice: Settings > Video quality & playback > "Yumix opens on" offers Last used (as before), All
  sources, or Ask at start (the source list opens once per app start when there is more than one source).
- History keeps finished movies (marked "Watched") and has separate tabs for phone videos and music. Finished movies
  still leave Continue watching, Home rows and the widget.
- Saving a manga, novel or stream now asks which library categories to put it in. Closing the sheet keeps the usual
  default.
- New chapters for saved manga and novels: the background check compares each title's chapter count on the source it
  was saved from (like Mihon) and posts a notice in the Inbox. Chapters that show up only on other sources are not
  checked.
- Library shows your own (local) titles in a "My titles" row, and a local title's page has a three-dot menu for find,
  cover, rename and remove (issue #97).
- A bell next to "next episode" on a stream's title page sets a reminder for any extension that lists the next
  episode. It is the same reminder as the Upcoming calendar, and it moves on when the source lists a newer episode.
- Diagnostics can be saved as a .txt report (Download/Yumeiro/Diagnostics) with the device details, filter and a
  scrubbed event list.

### Fixes
- "Protected sources skipped" now names the real reasons, for example "1 with DRM Android can't open, 1 torrent, 1
  unsupported link". Extension links protected with ClearKey or Widevine are handed to the player instead of being
  skipped. Widevine playback has not yet been checked on a real phone.
- A stream title that disappears after switching source: an empty answer from a site was kept for up to 15 minutes
  (6 hours on disk). Empty answers are now never kept, and a saved page older than 20 minutes refreshes in the
  background. Which episodes have a dub is still up to the site; the app cannot add a dub the site does not list.
- Closing the picture-in-picture window now stops the video when Background play is off. Before, it kept playing in
  the background until Yumeiro was removed from Recents.
- "DoFlix didn't load: No content to map due to end-of-input" now reads "The site sent an empty answer. It may be down
  or blocking your network". In our tests DoFlix's server sent an empty page to the test network, and the extension
  makes its own requests, so Yumeiro cannot make that server answer. Only the message changed.
- Telegram Home and other "stay at the top" pages open at the top again. The check used to read an item laid out
  above the screen.
- Images are decoded on their own lower-priority threads (two on low-end phones, three otherwise), so a fast scroll
  does not drop frames for posters (an idea from
  the streamlah audit; no code taken).

- Going back to a page no longer freezes the app. When two remembered cards had changed size while you were away, the
  page could keep jumping between them for minutes (seen on a low-RAM phone). It now lines up on one card and stops.
- The player's tools row (Details, Subtitles, Download, Like, More) has 48 dp touch targets, up from 42 dp, so the
  buttons are easier to hit and meet Android's accessibility size.
- Less memory held: after the app's screen was rebuilt (for example after rotating or changing the theme), the old
  screen stayed in memory through the scroll-position memory and a window listener. Both now let it go.
- Security: the org.json library is updated to 20260719 in both editions (advisory GHSA-ghc9-756g-vrcv). The TV
  edition keeps Jackson 2.13.5 because newer versions crash on Android 7 TVs; it is only used by extensions, and the
  listed advisories are reviewed again by 20 January 2027.

### Behind the scenes
- Automatic checks for every pull request (code style, secret scan) and on a schedule (emulator regression run, memory
  leak check, dependency advisories, weekly unit-test coverage report), plus one pre-release gate that runs the complete
  suite before a stable release.
- Device tests updated to the current app (Home, accessibility search, extensions, pinned extensions, online playback).

## v2.6.3: your own lossless music, a cleaner player, downloads that resume

Every change below was checked in the real app on Android emulators (phone API 36, phone API 33 low-RAM, Android TV
API 34 and API 24). Checks that need a real TV, a real Telegram account or your own music server are listed as open on
[yumeiro.click/changelog](https://yumeiro.click/changelog).

### New
- Lossless music from your own server: connect a Navidrome, Airsonic or other Subsonic-compatible server under Music →
  source → Music server. FLAC and hi-res files (up to 24-bit/96 kHz) play untouched; lower quality tiers ask the server
  for a smaller MP3. Your password is stored encrypted on the device.
- "Show videos from" offers both Classic and Modern layouts, in Yumix and after opening Yumeiro Stream.
- Seek step is yours to choose (for example 10, 42 or 85 seconds) for double-tap and the seek buttons.
- Library shows everything you liked: songs, videos and titles, in one place (the separate "Liked songs" section is gone).
- Telegram Home lists all your favourite (starred) channels.
- Long-press the logo to customise Home.
- Diagnostics log now records network requests (with private parts removed) to make bug reports useful.

### Player
- One Subtitles button (the second CC button is gone); online subtitle search opens the stream's own search.
- The button row sits under the seek bar; full screen has no extra Next button.
- Full screen stays full screen: the status bar no longer comes back after a dialog, the shade or another app.
- The up-next card shows the next episode's picture.
- The Sources panel names Sub, Dub and other sources clearly, so sub and dub no longer look like the same source.
- Continue watching opens the player at your saved spot; Dub as default audio plays Dub first.
- Telegram videos no longer buffer constantly: Telegram lists wait while a video plays full screen.

### Fixes
- Extensions no longer show a firewall error, and run silently in the background.
- The updater no longer offers the same update again and no longer shows a "Nothing harmful found" message every time.
- Downloads keep their progress when a link expires (the saved part resumes) and use several connections on slow hosts.
- Background loading no longer slows the player or freezes the app.
- Low-end phones start without the long freeze: extensions that open a web view (such as StreamPlay) now load once the
  first screen is ready, and a freeze report names the extension that caused it.
- Stream details show the right Sub/Dub and season, and watch progress matches your history.
- Many fixes for StreamPlay, CineStream and other extensions.

## Beta 2.4.0 (in testing on `beta-main`, not a Stable release)

Yumeiro Beta installs next to the stable app with its own data (yumeiro.click/beta). Every item was checked with the
real app on Android emulators (phone API 36, phone API 33 low-RAM, Android TV API 34 and API 24); checks on real
phones and TVs are listed as open. The full list is on [yumeiro.click/changelog](https://yumeiro.click/changelog).

### Fixed (Beta r33b)
- Yumix: the Genres, Streaming service and Discover cards in the playing-card hand open the same page as that section's
  See all button.
- After you swipe Yumeiro away from recent apps and open it again, Home starts at the very top instead of at Continue
  watching.
- Security review: the Hikari helper page only opens web pages, in a locked-down view; Stremio, SubtitleCat, ESPN and
  TheSportsDB are reached over HTTPS only.
- Releases: only the newest Beta stays on the Releases page (older Betas keep their tags), and the website's Beta
  download always hands out the newest Beta.

### Changed (Beta r32–r33 round 3)
- Bars: the top bar hides while you scroll down on every bar page and the bottom bar is see-through; sheets have one
  clean outline with no stray lines.
- Player: the action bar spans the full width, Download sits after Subtitles, and Like stays filled once liked.
- Readers: swipe left or right for the next or previous chapter in Manga (strip and paged) and Novels. Read aloud picks
  a voice for the text's own language and speaks in natural phrases.
- Library › Tools › Tracking shows the lists of the trackers you signed in to (AniList, MyAnimeList, Simkl, Trakt,
  Kitsu).
- Yumix: Back from Stream Details keeps the exact place, with no reload. The big filter bar in Discover is gone (filters
  stay behind the header icon). A playing-card hand at the top leads to Genres, Coming up, Last watched, Streaming
  service, If you like, Discover and a random pick.
- Stream Details grows out of the card you tapped on Yumix, folds back into it on Back, and the hero lands in three
  beats.
- Tabs: one sliding-pill style everywhere, and swiping left or right on the content switches tabs.
- One liquid glass: outlined buttons, tabs and cards use the same glass tinted by the theme colour.
- Sizes: titles, labels, tabs, pills and nav icons are one step smaller and consistent. Body text is unchanged.
- Contrast: drawings, badges, focus rings and chips use the theme's own ink, so they read on every theme.
- Tool icons carry a faint Japanese seal behind them.
- Reddit shows posts inside the app: your saved subreddits on open, in-app search, and Top with a time range.
- Fresh installs: background play for video is off and the Yumeiro extension starts off. Paired Japanese and English
  labels are gone.
- Opening (stage K): the official logo animation on the signature dusk, now with a moonlight halo, echo ripples when
  the play button presses, the name arriving letter by letter under a moonlight sweep, and a bloom as it hands over.
  It is full screen on phone and TV.
- Fixes: a duplicate playlist id no longer crashes Library on low-RAM phones. Reddit posts that arrive after the
  loading placeholder always show. On TV, OK on a focused Yumix card opens Stream Details from that card, and Back no
  longer brings the hidden category chips back over the feed. On low-RAM phones Back to Yumix lands on the same cards.

### Changed (Beta r31 corrections, branch `beta-r31`)
- Top bar: no greeting, the Yumeiro name and logo, hides while you scroll down and comes back at the top, no AI-setup
  dot; Navigation bar settings gain Top bar icons (up to 3 of Search, Inbox, Yumeiro AI, Extensions, Show video).
  Tapping Yumix again goes back to the very top; Bar links added to the bottom bar no longer show up inside Yumix.
- Liquid glass across the app with one background and one fixed colour palette in light and dark; the feed shows under
  the bottom bar; one sheet style and one toast style; light sheets are solid and text is a little larger.
- Music opens online audio; its icon opens Online / Offline / Mix. Settings icons were removed from page headers.
- Library has one Tools sheet (Video, Reading, Equalizer and more) and one bottom bar; changing pages no longer reloads
  the bars.
- Yumeiro Space and Live TV Tools use the same icons and buttons, with real service logos where they apply.
- Genre cards each have their own picture; banner titles stay on one or two lines.
- Player page: Find subtitles and Rate (now a Like icon) line up; the source line moved under Details; theme colours
  follow every theme. Title pages: new Season and Audio pickers; More like this opens the new title at the top.
- Search: the box opens from a Search icon next to Filters and hides after results; the view row moved into Filters;
  filter sections fold; Kind takes several picks. BlackSource follows the same pattern.
- Opening: a short logo animation on the app's background, full screen on phone and TV. Stream loading shows the title
  page skeleton.
- Yumeiro AI: Model sits behind the History icon. Websites: Search, Add and the other options are in one Tools sheet.
- Reading always opens on Manga, Novels when picked; the Browse yourself card is gone from both.
- Telegram: signed in, its own bottom bar (Home, Chats, Channels, Delete with storage and Clear), no header logo, and
  chat or channel videos open in the stream player with Download.
- Reddit: search behind an icon next to Sign in, no logo, and its own bottom bar (Home, Subreddits).

### New (Beta r31 redesign, branch `beta-r31`)
- Yumix replaces Home: a turning fan of five featured titles (swipe or remote, View details), a floating header that hides
  while you scroll, and the device Gallery while offline. Tap the logo for Yumeiro Space, a launcher for every tool, with
  + Add tool to add, remove and reorder; new Gallery (device videos) and Audio (device music) tools.
- A floating deep-glass bottom bar (Yumix, Music, Reading, Library, Settings, plus your own links) and one icon family,
  HugeIcons, across the app.
- One bottom sheet for every popup (handle, swipe, tap outside or Back to close) and one toast style.
- One Music page; the Audio tool and offline mode open device music.
- Settings in six groups; Extensions pages for Anime, Manga and Novels with provider tags and one tools sheet.
- Library opens on My List and Reading shelves; Reading has Manga and Novels tabs; Live TV has new icons and tinted tiles.
- Title pages: Play / Download / Favourite under the banner, My List top-right, tabs Audio and Season (5 episodes, Show
  more), Details, Relations (AniList), Cast, Production, Trailer.
- Player page: one three-dot menu (Dim, Autoplay, Auto-advance, Skip intros, Previous, Next), tabs Details / Find
  subtitles / Rate, a Season dropdown with 12 episodes and Load more.
- Telegram rebuilt: QR or phone sign-in, starred chats, Continue watching, automatic cleanup of played videos; signed in,
  its own bottom bar (Home, Chats, Channels, Delete) with Telegram storage, size and Clear on the Delete page.
- Reddit opens the real reddit.com inside Yumeiro (subreddits, Hot / New / Top / Rising, Home, Popular, sign-in) with
  its own bottom bar (Home, Subreddits) and search behind an icon; videos play in Yumeiro's player. The old feed broke
  because Reddit now requires approved API access.
- A short, quiet opening on phone and TV: the Yumeiro logo animates on the app's background, one colour from the system
  splash on, no black frame.

### New (Beta r27, owner list B1–B23, branch `beta-r27`)
- Live TV › Tools › Sports: live scores, yesterday / today / tomorrow, sport filters (football, cricket, basketball,
  volleyball, handball, tennis, rugby and more) and a match page with score and statistics where the feed has them.
  ESPN's public scoreboard first, TheSportsDB fallback; nothing invented (B15; emulator phones + TV 34/24).
- Find something has its own results page with filters; Genres and Streaming services have rows on Home and Yumix
  and pages of their own (B1–B3; emulator. Release builds need the Yumeiro Cloud hub deploy).
- Novel page starts on All sources, switches on a failing source with a note, category bar hides on scroll (B4).
- Manga and novels reopen at the exact chapter, page and line from every Continue row (B5).
- History: delete by range, extension, type or selection, with confirmation and Undo (B6).
- Compressor: more presets, Manual with every setting and knee, saved presets, reset (B8).
- BlackSource: more filters and a per-ecosystem source picker with an extra-time note (B9).
- Navigation bar editor: reorder with handles or Move up / Move down, add, remove, live preview, reset (B14).
- Animated splash: the moon and the play mark move separately for about 2 s, no logo left behind, still logo with
  Remove animations (B17; emulator; real-GPU 60 fps check is MANUAL_TESTS B17-FPS-REAL).
- SubDL card under Tracking: paste a free API key, checked live with SubDL (B19).
- Tracking cards use a ? help button instead of inline instruction blocks (B18).
- For You: shelves on Home and each category picked from what this profile watches, reads and listens to, each with
  its reason, Not interested, and a one-time "what did you think" after finishing (B20; emulator).
- Yumeiro AI (optional, your own key): Google Gemini, OpenRouter, Groq, Cloudflare Workers AI or any
  OpenAI-compatible server. The key is sealed with Android Keystore per profile; nothing needs AI (B20; emulator with a
  local test server. A real provider key is MANUAL_TESTS M-B20-AI-KEY).
- Assistant: ask in plain words; picks come from your taste and are checked against real catalogues before they are
  shown; chats are kept per profile (B21; emulator with a local test server).
- Translated subtitles: English subtitles into Bangla, Hindi, Arabic and more, on the phone with the on-device
  translator or with Yumeiro AI; translated, romanised or both lines. On TV this uses Yumeiro AI (B22; real on-device
  English → Bangla on the phone emulators).
- Password-locked backups that can carry keys and sign-ins and seal them again on restore (B20; emulator, phones and
  TV 34/24).
- Next episodes ready sooner: while an episode plays, links for the next ones are prepared in the background (fewer on
  mobile data, a hot phone or low memory; off in Settings › Quality & audio). If the episode's own extension has
  nothing, another extension or BlackSource is offered with Play alternative / Skip / Never show again; the playing
  source is never swapped silently. Preparation data older than 7 days is cleaned; history and downloads are never
  touched (B23; emulator phones + TV 34/24 with local test sources. Real extensions: MANUAL_TESTS M-B23-REAL-EXT).

### Fixed (Beta r27)
- Trakt linking opens Trakt's real sign-in and code pages (the old join address returned 404) (B18).
- Telegram: large withheld public videos play with the signed-in account from any entry point (B16).
- Just released / Deep focus: fixed-size skeletons, no "No sources" flash, faster moods (B12).
- Watch page without cast, About and trailers; Cast to TV stays (B7).
- Videos tab icon keeps its play mark when lit; every page lights its own bar item and sub-pages keep the bar
  (B11, B13).
- Extension list: 385 broken or author-disabled entries removed, automatic health check (B10).
- Yumeiro AI with a custom server: the model list now loads as soon as the address is saved (B20 device run).
- Fewer main-thread disk reads (subtitle translation, subtitle cleanup, Assistant chats), and a new subtitle no longer
  shows the last one's "Ready" translation status (B20–B22 device runs).

### New
- BlackSource: search anime by genre, tags and demographic from AniList, then find the copies in your own
  extensions (F14; emulator. Going live needs the Yumeiro Cloud update).
- Yumeiro Vault: keep a title from any website with the links on its page as a small file you own (F1; emulator).
- Languages: English, Bangla and Arabic (right-to-left), or follow the phone; Bangla and Arabic are previews (F2;
  emulator).
- Subtitles in any encoding, and Play a pasted link (video, magnet or info hash) from Search online (F3; emulator).

### Fixed
- 60+ extensions: Home no longer rebuilds itself and restarts its rows for every extension that loads, so the app
  stays responsive and video keeps playing while extensions install, load and search; large heap for many
  extensions, and Android 7.x keeps unloaded extension classes to avoid a runtime crash (B20-PERF-EXT; emulator with
  10, 30 and 60 real extensions on all four images).
- Each profile has its own search history, downloads and saved websites (B19, GitHub issue #47; emulator).
- Extension check pages: content and file access are turned off in an extension's own check WebView (security).

## v2.3.0: novels, rotation, profile pictures, a new splash and calmer loading

Follows 2.2.0. Update straight from 2.2.0, 2.1.0 or 2.0.0; profiles, history, downloads and settings carry over.
Every item says how it was checked: (CI) = unit / build tests in GitHub Actions, (emulator) = run on an Android
emulator with the real app (API 36, and API 33 low-RAM where it says so). Nothing below was checked on a real
phone yet. Where a check could not be run, the item says so.

### New
- Novels. Add LNReader's plugin list under Home › See more › Novels, install a source (for example AllNovel or
  Royal Road), browse, open a novel, read with A− / A+ text size, keep your place, Continue and Saved
  (NOVEL-1, CI + emulator device test on API 36 and API 33 low-RAM + emulator run with AllNovel: list, a novel
  with 3,956 chapters, chapter 1 text, "Continue · Chapter 1" and the Continue tab; the text-size buttons were not
  pressed in that run).
- A site that asks for a person check (Royal Road on some networks) now says so in Yumeiro's words and offers
  "Open <site>" and "Try again": you finish the check yourself on the site's page and the novel loads again. Nothing
  is solved for you (NOVEL-2, CI + emulator: Royal Road on GitHub's network showed this card).
- Rotate the video in 90° steps (90 / 180 / 270) from the player, and "Reset rotation" in More options, without
  reloading the video (ROT-1, emulator device test).
- A picture per profile: pick one from the gallery, change or remove it; profiles without one keep the default
  avatar, and it stays after a restart (PROFILE-PIC-1, emulator).
- A signature splash: the moon logo, "Yumeiro" and "Music · Video · Streams" in light and dark, then a crossfade to
  Home with no black or white flash. It is shorter (0.7 s, 0.3 s with reduced motion) and a tap skips it
  (SPLASH-2, emulator frame-by-frame).
- Skeleton loading on every feed (Home, Yumix, details, Live TV, novels): shaped placeholders instead of spinners,
  nothing flashes when the page is already cached, and "Remove animations" gives a still skeleton (SKELETON-2,
  emulator).
- Anime4K Enhancement V2 beside the classic one, with presets and an in-player control; Classic stays (A4K-2, CI).
- Source Finding V2 beside V1 for Yumeiro Catalog titles (FIND-2, CI).
- Tracking V2: tracker updates wait on disk until they are sent, titles are matched safely, and manga and novel
  chapters are tracked too. It is a switch in Settings (findable in Settings search); V1 stays (TRACK-2, CI +
  emulator for the switch).
- Live TV: search channels by name, a Country sheet with search and counts, and one genre row instead of two
  (LIVE-1, LIVE-1b, LIVE-1c, emulator).
- Yumix "Show videos from": 30 pins, a filter by source and the search behind an icon (YF-2, emulator: "Pinned 2 of
  30" stays after a relaunch).
- A picked extension opens on its own sections, each with "See all" (EXT-SEC-1, emulator: Watch32 → Trending Movies).
- Upcoming: a rotating "Coming up" card on Yumix and three filter buttons with countries and categories from the
  data (UP-BANNER-1, UP-FILTER-1, emulator).
- Extension Market Discover filters by source and repository from the loaded index (MKT-FILTER-1, emulator).
- Sources page split into Installed, Browse and Repositories (SRC-HUB-1, emulator).
- Websites: "+" reads the site's name, a search icon, recently visited sites, a browser bar with Back / Forward /
  Reload / Open in Chrome, and an element blocker (WEB-5, WEB-RECENT-2, emulator).
- Settings › Video player: switch any player button off and change the order (PC-1, emulator).
- Video details: release date, IMDb votes, director, writers, companies, cast and trailers, showing only what
  exists for that title, on the details page and on the watch page. "Reading video details…" no longer stays forever
  when nothing plays (META-1, META-1b, emulator: Interstellar showed release date, certificate, director, writers,
  companies, three cast members and two trailers).
- Skip intro on any cut and a new Skip outro, from AniSkip and IntroDB (SKIP-1, SKIP-2, SKIP-3, emulator).
- Manga translation reads the right language, says what it is doing, manages language packs and reads lines cut by
  a webtoon strip seam (TL-2, TL-3, emulator with on-device ML Kit).
- One place for every site security check: Extensions › Security checks lists each site with its state, "Check
  now" and "Forget". A passed check is reused instead of asking again; Yumeiro never solves a CAPTCHA for you
  (VERIFY-1, VERIFY-2, emulator: AnimePahe's popup no longer comes back).
- Link-chain helper in Yumeiro's browser for shorteners and ad chains: it follows the real redirects, sends media to
  the player, offers files as files and stops at a human check for you to pass. A short link that needs the page browser now says "This is a short
  link", and a site check says "The site asks for a check", instead of "a web page, not a media file"
  (ADCHAIN-1, ADCHAIN-2, ADCHAIN-3, emulator on test pages and on shrinkme.click / srnky.com; see Known limits).
- The built-in Yumeiro source has a legal free anime part; its episodes play in Yumeiro's own player (ANIME-1,
  ANIME-2, ANIME-3, emulator; see Known limits).
- DiskWala links open through a Telegram downloader bot's mini app inside Yumeiro (DW-BOT-1, CI).

### Fixed
- Settings pages no longer show the Settings home through them while they open (NAV-2, NAV-3, NAV-4, emulator
  device test and frame timing).
- Telegram: public videos play in Yumeiro instead of sending you to the Telegram app, and the page no longer shows
  the last website's shortcut (TG-PLAY-1, TG-TAB-1, emulator).
- "Up next" only lists the list the video came from, never unrelated Live TV channels (UP-NEXT-1, emulator).
- Seeking: an error right after a seek reopens the link at the place you sought to (SEEK-1, emulator device test).
- Torrents: shared info-hashes and magnet links are resolved and reach the torrent player, titled by their name;
  the built-in engine recovers from stuck pieces and long pauses (TOR-1, TOR-2, TOR-3, MAG-TITLE-1, B31-*, emulator).
- Downloaded manga chapters are in chapter order, and Previous / Next work offline (MANGA-ORDER-1, emulator device
  test).
- The stream finder finds playlists in every frame and no longer plays a site's logo (SD-1, SD-2, emulator).
- TeraBox plays the full video once you sign in, never the 30-second preview, under its file name (TB-PREVIEW-1,
  TB-PREVIEW-2, TB-LOGIN, emulator with a test account).
- Yumix "All" shows one card per title across extensions, and Home and Yumix show the same source count (DEDUP-1,
  COUNT-1, emulator).
- Multiline searches are kept and shown whole in search history (SEARCH-ML-1, emulator).
- The update popup names the real step and says "Update completed!" after installing; it never names the hosting
  service (UPD-MSG-1, emulator device test).
- The player error card fits the portrait player (ERR-CARD-1, emulator).
- An extension's invisible 1 × 1 web page can no longer take the focus or be read by screen readers (A11Y-EXT-1, emulator device test on API 36 and API 33 low-RAM).
- A YouTube refusal now says what happened in plain words (ANIME-3b, CI).

### Changed
- Bottom bar: labels, an active pill and a bar that stands off the page. Same tabs, same order, same destinations
  (NAV-BAR-2, emulator).
- Shorter README; internal notes moved out of the public repository (DOC-README-1, README-2, DOCS-MOVE-1).
- An unused library removed (DEP-1, CI).

### Known limits
- Signed-in Telegram (own avatar and name, chat counts, video gallery) needs a real account on the test phone:
  TG-8ABC-1 is CI-tested; the signed-in emulator check is listed in the manual test list.
- Some sites block GitHub's test network (animepahe.pw, MovieBox, Royal Road's Cloudflare check, YouTube for the
  anime part, shrinkme.click). Yumeiro reports this honestly on those networks; playback there was not shown on CI.

## v2.2.0: online at once, one Back, solid themes

Follows 2.1.0. Update straight from 2.1.0, 2.0.0 or 1.9.0; profiles, history, downloads and settings carry over.
Every item says how it was checked: (CI) = unit / build tests in GitHub Actions, (emulator) = run on an Android
emulator with the real app, (not yet on a real phone) where that is still open. Nothing below was checked on a real
phone yet; docs/UNVERIFIED-QUEUE.md lists the open real-device checks.

### Fixed
- Online pages work right after a fresh install or an update. Extension Market, YouTube, Yumix, online music and Live TV
  could stay unusable for 3 to 5 minutes: a push-notification sync re-queued itself without end and flooded Android's
  job queue (153,438 queue errors in 2.1.0, 4 now). Firebase notifications and Cloudflare DNS are kept
  (ONLINE-INIT-1, emulator).
- Start-up no longer waits on one slow DNS resolver: the built-in Cloudflare DNS gets 3.5 s, then the phone's own DNS
  (ONLINE-INIT-1, CI).
- Live TV lists loaded only after about 3 minutes on networks without IPv6. An IPv6-only DNS answer now asks again for
  IPv4 (IPv4 used at 17.5 s instead of 174.5 s) (LIVE-DNS-1, CI + emulator).
- Live TV on a slow or broken connection shows the saved list at once instead of "0 channels". The saved list is
  replaced only by a complete download, the smallest list loads first, and failed automatic updates wait 1, 2, 4 ...
  30 minutes; pulling to refresh always tries again. After a relaunch all 7,555 channels were back within 5 s
  (LIVE-SLOW-1, CI + emulator; real slow mobile networks not yet checked).
- Back works the same everywhere. The Back key, the 3-button bar, the swipe gesture and the edge swipe now close a page
  with the same slide as the on-screen arrow. No blank page or page bleeding through during the slide, and a page
  keeps its scroll and state after a quick Back (NAV-1, NAV-1b, CI + emulator recordings).
- One broken extension no longer holds the others: ten popular extensions installed together all loaded in
  parallel (ENGINE-1, emulator).
- HindiSubAnime and other extensions whose newest copy can't read the site any more: Yumeiro offers "Try vNN from
  <repository>", an older copy that still works. HindiSubAnime home, details, episodes and playback passed
  (LEGACY-EXT-2 / B-32b, emulator).
- Library: the "on device" size no longer shows as "Unkn..."; it shrinks to fit, and an empty library says "0 MB"
  (UX-LIB-1, CI + emulator).
- Live TV no longer shows the same country filter twice for Yumeiro Live (UX-LIVE-1, CI + emulator).

### Changed
- Glassmorphism removed. Every theme now uses solid surfaces for the dock, mini player, sheets and cards; text stays
  readable on any wallpaper or poster. The Kasumi (glass) theme is gone: if you used it, Yumeiro opens in Tsuki
  Night (THEME-1, CI + emulator on all five themes).
- Unsupported extensions now say why: the missing part, the library it needs (CloudStream API, NiceHttp, Rhino,
  Jackson ...), the version Yumeiro supports and what to do next (LEGACY-EXT-1, CI).
- Extension Market: tap a card to see the full details: description, authors, types, repository, other copies,
  compatibility and an install button (UX-MARKET-1, CI).
- Telegram page: a clear account card (Signed in / Sign in to Telegram), a note when Telegram sign-in isn't available
  for your processor, and wording about channels instead of websites in search, import, share and help. Telegram's
  own sign-in and security are unchanged (TG-PAGE-1, TG-PAGE-2, CI; signed-in search not yet checked).

### Faster and lighter
- No drawing while the app sits still: 0 idle frames on Home, Videos, Music and Library (PERF-IDLE-1, emulator).

### Security
- All 22 open code-scanning alerts reviewed. Fixed in code: the "Analyse link" temp file now lives in the app's own
  cache, and a kept website page can never read app files or content:// links. The rest are documented as by design
  in docs/security/AUDIT.md (crypto-js support for scrapers, third-party hosts, native libraries checked against a
  pinned SHA-256) (CQ-1, CI + CodeQL).

## v2.1.0: faster feeds, more sources, no freezes

Follows 2.0.0. Update straight from 2.0.0, 1.9.0 or 1.8.x; profiles, history, downloads and settings carry over.
Every item below was checked with an automatic test (unit tests in CI and/or emulator runs on a low-RAM phone, a
recent phone and Android TV). Things that still need a real phone are listed under "Still being checked" and in
docs/release-2.1/MANUAL-TESTS-2.1.md. The full list with every test run is docs/release-2.1/CHANGELOG-FULL.md.

### Fixed
- Android TV 7: opening Live TV from Home no longer ends on Music (TV-FP-1).
- Back on a portrait (vertical) video always works; it could do nothing once full screen was off (ST-17-BACK).
- 2.0.0 could freeze when you touched the screen while Home sat under the player ("not responding"). Home no longer
  re-checks every extension for 18+ on each draw, and other screens no longer rebuild the provider list (FREEZE-1, 2).
- A new automatic check walks Home, Videos, Live TV and YouTube on a low-RAM phone and fails on any frame over
  700 ms or any "not responding"; the slow frames it found are fixed: the Yumix opening, the Videos tab, the hero
  poster, first music start, and feed sections that arrive late now appear one per frame (GATE-1).
- TeraBox videos stopped at 0:30 (TeraBox's no-login preview). Yumeiro now plays the original file or the full stream
  when you are signed in to TeraBox in the web view, and asks you to sign in instead of playing a preview. DiskWala
  links no longer wait on a web page for ever: Yumeiro checks the share and hands it to the DiskWala app
  (B-29, B-30).
- Raw torrent info-hashes are accepted in Play Link and from Stremio add-ons (T-1).
- Continue reading and saved manga were shared by all profiles; extensions, repositories, pins and Live TV pins are
  now per profile too (PROF-1, F-19).
- "Forgot PIN" no longer accepts the phone's screen lock; profiles use security questions instead (B-19).
- The pinned-extension row that repeated on Yumix is gone; the same extension can no longer be installed many times
  from different repositories (PIN-1).
- Same-name extensions from two repositories now both show, each with its repository and ecosystem (PIN-2, F-21).
- When an extension "didn't load: nothing came back", Yumeiro now opens its site and says why: browser check, block,
  moved address (with "Use new address"), site error, no connection, or "the extension is probably out of date"
  (B-32).
- Movies and date-only episodes in Upcoming showed one day early west of New York (F-22).
- The proxy check called some unreachable proxies "wants a login" (NBUG-13).
- The filter sheet keyboard closed or showed late (NBUG-10).
- The player's top-right buttons now sit at the edge (OL-7).
- Online sources no longer fail after skipping the tour, on a fresh install or after an update: Cloudflare DNS is the
  default network when you never picked one; your own choice is kept (OWN-2, OWN-7).
- A fast double tap no longer opens a page twice or closes two pages; Yumix -> details no longer flashes the feed
  between the loading card and the page. Back on a page opened right after a Back now always closes it (OWN-1).
- Live TV: a channel list you removed is no longer added back after an update or a repair; Yumeiro Live is added
  once, only when you update from a version without it (E2-ALL).
- Opening a title from Yumix is faster: for sources that have a title page, the page opens at once and fills in
  (OWN-6).
- YouTube downloads always offer "Video" or "Audio only" again (OWN-11).
- Profiles: setting a first PIN asks for the security questions used by "Forgot PIN"; changing or removing a PIN asks
  for the current one first (OWN-12).
- TeraBox: Yumeiro asks the share's own site, retries once with a fresh session, and when TeraBox wants a human
  check it opens the share page so you can do it yourself (OWN-10).
- Vega, SkyStream and other single-source links work in the market's add box; Vega / Nuvio / SkyStream sources show
  in Extensions with their installed count and a Manage shortcut (OWN-4, OWN-5).
- A locked profile no longer force-closes or stays on the logo when you unlock it hours after the app was swiped
  away (OWN-15).
- Closing a page now uses the same motion as opening it, on every page (OWN-14).
- Upcoming: the "Offline, showing the last saved calendar" note stays above the list, so it is seen after a scroll.

### New: smaller downloads and an ARM check
- Each release now has per-processor APKs (arm64-v8a, armeabi-v7a) next to the universal one, for phones and TV.
- Settings → Updates shows the phone's processor, the installed build (one processor or universal) and the exact
  file and size the next update downloads. The updater always picks the file for your processor; a universal install
  moves to the smaller file on the next update.

### Faster
- Yumix and Home show the saved feed at once, even after a night away or an update, and refresh behind it (FE-1).
- With many extensions, only the ones you pick, pin and the fastest ones load live; the rest show their saved page
  (FE-4). Pages are refreshed in the background on Wi-Fi every 6 hours (FE-5).
- Fastest extensions first, slow or dead sites set aside, fewer background loads on low-RAM or hot phones (E4).
- Repeated searches answer from memory; a site with a known speed gets a timeout that fits it, so one slow site
  holds a search less (FE-S).
- YouTube and online music shelves load sooner (FE-7).

### New
- Nuvio scraper repositories run: their streams join the sources list of any opened title (F-05).
- SkyStream repositories can be added and their plugins run: rows, search and playback (F-05-S).
- Stremio add-ons that only give streams now add their links to any title from other sources; torrent results are
  marked "Torrent" (F-05-STREMIO).
- Downloader popup, redesigned: Offline / Permanent switch, real quality, audio language and subtitle choices for
  any stream, download one episode or a range, and a whole online-music playlist (OL-5, OL-6, OL-11, OL-12, NF-2b).
- One download popup everywhere: from the player, an episode list, a website, Telegram, and now YouTube videos,
  songs and YT Music playlists too ("Audio only" saves just the sound) (DL-ONE).
- Watch later and Favourite by long press (or the Menu key on TV) on every poster, also on Yumix feed cards, Top 10
  and Continue watching (F-09-FEED).
- A file link tapped inside a website opens the same download popup, with the file's real name (DL-WEB).
- Websites: one website tab stays open while a stream plays; the stream bar can be rescanned, collapsed or closed; it
  lists only the video playing now; downloads ask Offline / Permanent first; the helper note hides after 3 s
  (OL-1 to OL-4, OL-8).
- Vertical swipe player for Shorts and for any portrait video (F-12).
- Live TV: country filter in big playlists (Country).
- Separate Telegram page (F-02).
- Upcoming grouped by date, and Series by country (US, GB, JP, KR, IN and more, or Streaming) with a genre filter
  and country / genre badges, from TVmaze (F-22, F-22-C). Episode status on episode rows: Watched, minutes left, Fresh (NF-1).
- More Home shortcuts and more pages you can put on the navigation bar (OL-9, OL-10).
- About: Yumeiro on Discord, Facebook, Instagram, X, TikTok and Reddit, plus the developer's links (OL-13).
- Yumeiro Classics, an official built-in source: free public-domain films, film noir, sci-fi, silent films, cartoons
  and classic TV from the Internet Archive, on from the first start. Extensions now lists the official built-in
  sources (Classics and Yumeiro Drama) (OWN-9).
- Telegram sign-in: sign in to your own account to watch private channels and chats; you can use your own API ID and
  API hash from my.telegram.org (OWN-3, F-02 login).
- Episode batch downloads can pick a subtitle language (your Online subtitle language or English) (OWN-8).
- One built-in "Yumeiro" source, all in one, no install: drama, films, documentaries, cartoons, classic TV and films
  by country, with one switch, one home and one search (OWN-13).
- Yumeiro Hub: the Yumeiro source now also shows big catalog shelves (trending, anime, Korean, Chinese and Japanese
  drama, Hindi, Telugu, Tamil, Bangla and more) from Yumeiro Cloud. Press play and Yumeiro asks your installed
  sources for that title and plays the best match; sources that worked before are asked first (E1).
- Yumeiro Live: a second default Live TV list with every public channel that passed a check today (about 7,000).
  It is checked again every day; a channel that fails 3 days in a row is removed (E2-ALL).
- Upcoming: search box, filter icon, and filter lists built from the real data (genres, countries, days) (OWN-16).
- Every download popup shows size, quality, audio (sub / dub) and subtitles when the source gives them (OWN-18).
- Full-screen player shows only the main buttons; the rest are in the 3-dot menu (OWN-19).

### Still being checked (off or not proven yet)
- Telegram sign-in with a real account: CI can test it only up to Telegram's code check (Telegram has no public test
  accounts); the full sign-in is in the manual test list (OMT-63).
- The built-in torrent engine is built but off until its device checks pass.
- Separate curated Live TV lists per country are not published; Yumeiro Live (every country, with the Country
  filter) covers them.
- Yumeiro Hub plays through the sources you installed. With none installed, only public-domain titles from the
  Internet Archive play (exact title and year).
- Real-phone checks the emulators cannot do (GPU frame times, real YouTube quality, download speed on a real
  network) are in the manual test list.

## v2.0.0: the 1.9.0 features, without the crash

Replaces 1.9.0. Update from 1.9.0 or 1.8.x directly; nothing is lost (profiles, history, downloads and settings carry
over). Everything listed under v1.9.0 below is in this release.

### Fixed
- Opening any video crashed 1.9.0 on release builds ("VerifyError: Verifier rejected class ok6"). The video player
  had grown into one very large compiled method and the code shrinker (R8) produced code Android refuses to load. The
  player screen is now split so each part stays small, and every release build is checked automatically: it fails if
  any of our screens gets close to that size again (FINAL-49).
- 1.9.0 wrote a crash report "Closed to free memory" when Android closed Yumeiro while it sat unused in the
  background. That is normal Android behaviour, not a crash, and is no longer reported as one. Reports are still
  written when memory runs out while you are using the app, playing or downloading (FINAL-50).
- When Android asked the app to free memory, it logged the same request many times a second; now once per kind of
  request every few seconds (FINAL-50).
- The "where to find things" note in the Inbox is also shown to people updating straight from 1.8.x to 2.0.0.

## v1.9.0: yours, and fast

Released 2026-11-20 (planned as v1.8.2; it adds features, so it ships as 1.9.0). The final test ran every feature
once on a fresh install (the warm-start second pass was dropped on the owner's decision of 2026-11-20) on a low-RAM
phone, Android TV 14, Android TV 7 and a phone on Android 16 emulators; results per feature are in
docs/MASTER-CHECKLIST-FINAL.md. What still needs real phones is listed at the end (full list: docs/UNVERIFIED-QUEUE.md
and docs/OWNER-MANUAL-TESTS.md, which starts with the six mandatory tests for every tester).

Where things are now: Settings → You → Profiles · Settings → You → Your statistics · Settings → Sources & accounts →
Telegram & web sites · Settings → Downloads & library → Downloads (Private downloads) · Settings → Video → Video
quality & playback · Settings → Music → Music & sound.

### Profiles and privacy
- Settings reorganised by subject (FINAL-47): You (Profiles, Your statistics, Look & feel, Navigation bar), Video
  (Video player, Video quality & playback, Subtitles & intros), Music (Music & sound), Downloads & library, Sources &
  accounts (incl. Telegram & web sites), System, Help & about. Profiles, the 18+ switch (per profile) and Private
  downloads are no longer hidden inside Privacy; video quality is no longer inside the audio page. Settings search
  finds profiles, statistics, Telegram, Vega and script repos. After updating, one Inbox note says where everything is.
- Profiles (up to 8) with "Who's watching?". Each profile has its own watch history, lists, YouTube history and 18+
  setting. A profile can be locked with a 4–8 digit PIN and/or the phone's fingerprint / screen lock. Upgrading
  changes nothing: your data becomes the first profile.
- Nothing of the app can be reached with the remote behind "Who's watching?". Wrong PINs lock out for longer each
  time, also after the app is closed. A child's profile needs the main profile's lock to add profiles or turn 18+ on.
  "Forgot?" uses the phone's screen lock; without one, the PIN goes together with that profile's data.
- Private downloads: hide a finished video (eye button). It leaves every list and never appears in the gallery. Open
  Private (the lock at the top of Downloads) with the PIN or phone lock; it closes when you leave the app and can't be screenshotted. Stealth mode
  hides the entry (long-press the storage card).
- Honest limits: files are kept in Yumeiro's private storage, not encrypted; a rooted phone can read them.

### Look and player
- Accent colours: Gold, Ao (blue), Sakura, Matcha, Fuji.
- Hold the video for 2x; long-press the speed button to switch 1x / 2x.
- Shorts player, volume boost to 200 %, external players, Kasumi glass theme, statistics (on the device only).

### Faster
- Setup, feed, extensions and catalog show at once; extensions load behind, pinned ones first. An extension update
  no longer throws away the saved catalog. Starter extensions install side by side.

### Also new
- Watch Later and Favourite on posters; Upcoming movies and series; Yumix sections and Sub / Dub / dual-audio tags;
  your own website list; TV search online; episode watch status.
- Offline manga chapters; Live TV switches to the channel's other links when one fails; Now / Next from the
  playlist's guide.
- Website videos can be downloaded on TV and in landscape.

### Fixes
- Notices reach phones whose notification subscription failed (server side: live since the Yumeiro Cloud update of
  2026-11-20).
- Android TV: sheets with a search box (Yumix "Show videos from", extension and market filters) no longer open the
  full-screen keyboard by themselves; press OK on the box to type, one Back closes the sheet.
- Android TV boxes without an AC-3 / E-AC-3 decoder play those audio tracks through FFmpeg.
- "Show videos from" search shows every match; YouTube on TV shows a grid; M3U logos in single quotes and relative
  channel links; "1 track"; last-backup time kept.

### Security
- Last.fm: the app no longer carries Yumeiro's Last.fm shared secret. Yumeiro Cloud signs the built-in key's calls
  (SEC-LFM, ADR-048). Until the cloud update is live, built-in Last.fm sign-in waits and keeps your plays; your own
  Last.fm API key and secret (Settings → Last.fm) work without it.

### Sources and network (tenth cycle)
- Telegram: public channels play without a login (F-02). Private channels say they can't be opened.
- TeraBox and DiskWala share links that the site lets anyone open play or download (F-03); nothing behind a login
  is bypassed.
- Manga auto-translation in the reader, on the device (F-11).
- Script repos: add a Vega provider repository you trust and install its providers; they show in Home, Search and
  Source status, run in a time- and memory-limited sandbox with no access to your home network, and streams that need
  DRM keys are not played. Nuvio and SkyStream repositories are recognised but can't run yet.
- Your own HTTP or SOCKS5 proxy for the app and its web pages (NBUG-13).
- Automatic DNS fallback (Settings → Network, off by default): when your network's DNS fails, Yumeiro tries
  1.1.1.1, then 9.9.9.9, one at a time (NBUG-6).
- Airing alerts can reach phones that use Firebase push, not only UnifiedPush (F-AIR). The app side is in this build;
  the Yumeiro Cloud update with it went live on 2026-11-20. UnifiedPush alerts work as before.

### Not in this release
- Nuvio and SkyStream runtimes, per-feature DNS (rejected for its cost), Telegram login and private channels.

### Still to be proven on real phones (community tests)
- Profiles and Private with your remote and phone (OMT-44, OMT-45), hold for 2x (OMT-46), external players,
  volume boost, Shorts on a 2–3 GB phone, glass theme battery, statistics, Upcoming time zone, SVG logos,
  your extensions after the library update (OMT-35…OMT-43), and the earlier network / GPU cases (OMT-14…34).
- Tenth-cycle items are emulator verified, owner verification pending: DNS fallback on a dead-DNS network (OMT-47),
  a real Vega repository on phone and TV (OMT-48), Telegram (OMT-49), TeraBox / DiskWala (OMT-50), manga
  translation (OMT-51), airing alerts on a Firebase phone after the server update (OMT-52), your own proxy (OMT-53).
- Final-test items the emulators can't do: skip-intro times after the TV was offline (OMT-54), app lock with a PIN
  on a TV (OMT-55), last-backup time after a restore restarts the app (OMT-56), memory on an Android 7 TV after long
  drama browsing (OMT-57), the TV notification question after two "Don't allow" (OMT-58), smoothness on an
  Android 7–8 TV (OMT-59), Yumix "See all" loading a second page (OMT-60), a video right after installing over
  1.8.x and the TV keeping its data (OMT-61).

### Known imperfect in this release
- YouTube can answer "Sign in to confirm you're not a bot" and refuse to play; the emulators in CI always get this,
  so YouTube playback, quality list and endless Music Home were not checked there (OMT-29).
- On Android TV the system keeps asking for the notification permission after every "Don't allow"; the "Open
  settings" step after a block was checked on phones only (OMT-58).
- On the Android 7 TV emulator the feed-position test taps the phone bar, which a TV does not have (a test fault,
  TV-FP-1), and the TV emulators can't turn their network off, so offline checks on TV ran on phones only (OMT-54).
- A phone set to Layout = TV in portrait was not verified (FINAL-31).
- NOTICE does not yet name the Google SDKs the app uses (LIC-1).
- Built-in Last.fm sign-in stays off until the Last.fm shared secret is rotated and set on Yumeiro Cloud (SEC-LFM);
  your own Last.fm key works.
- Once, on the Android 7 TV emulator, memory rose from 61 to 479 MB during drama paging; two later runs peaked at
  94 and 95 MB with no freeze, and no heap dump was taken (FINAL-35, OMT-57).

## v1.8.1: every title plays

A correction release. Every item was re-tested instead of trusting earlier notes, and four
things that 1.8.0 described as working were not. They are named below.

### Corrections to earlier notes
- Yumeiro Drama did not open any title in 1.8.0 ("Unknown drama catalog"). CloudStream rewrote the internal drama id into a web address, so the studio could not be found.
- "Streams without quality options get Yumeiro's own ladder" (1.8.0) was not true: the YouTube and Yumix players still showed one quality for single-quality streams.
- Custom theme pictures were refused with "picture couldn't be opened" since 1.6: the size check always failed.
- Library showed demo playlists and an estimated play time, not your own data.

### Yumeiro Drama
- Every title opens and plays, tap to finish, for both new and saved (1.8.0) ids.
- Studio health check: a studio whose video server refuses or hangs is hidden (and re-checked later) instead of showing titles that cannot play. If one studio fails, the same title plays from another studio.
- 10 studios in the catalog; the ones that answer today are shown.

### Quality
- One source of truth: the player and the download sheet use the same quality list.
- Streams with a single quality get Yumeiro's own levels: lower levels scaled on the GPU, one upscaled level with Anime4K. Works for local videos too.

### Loading
- A neutral loader ("Getting it ready") is used unless the next screen is certain. Shaped skeletons appear only for direct video links, or when the same source opened the same kind of screen twice in a row.

### Yumix
- No extension header between feed sections; the extension name is on each shelf.
- The "Show videos from" list always has a search field.

### Home and Library
- Jump back in is filled when the app opens (it used to wait for Yumix to load).
- Library shows only your likes, your own playlists and play time measured from real listening.

### Heat and battery
- New heat guard: follows the phone's thermal status and battery saver. Position tickers slow down in the background and when the phone is warm, the video ticker runs fast only while the seek bar is visible, extension calls at once drop from 6 to 4 (warm) or 2 (hot), Anime4K pauses while the phone is hot, and backup sources stop being collected once enough are ready.

### Crash reports
- Crashes, freezes (ANR) and native crashes are saved on the phone. Settings, Crash reports: read, share or delete them. Nothing is sent anywhere.

### Custom theme picture
- Pictures open again (JPEG, PNG, WebP, GIF first frame, BMP, HEIC/HEIF, AVIF on Android 12+), with the accepted types and sizes shown, and a clear reason when a file is refused.

### Notifications
- "Keep notifications on time" guide (Settings, Background): checks notifications, background checks, battery optimisation, restricted background use and Android's standby restriction, each with a one-tap fix, then step-by-step settings for Xiaomi, Samsung, Huawei/Honor, OPPO/realme/OnePlus, vivo/iQOO, Tecno/Infinix/itel, ASUS, Nokia and Meizu with a button that opens the right page.
- The "notifications are held back" prompt now also appears on phones whose maker stops apps even with battery optimisation off.

### Tests
- 755 unit tests pass. New: drama health and live tap-to-play, quality engine, loader, library, heat guard, crash log, picture import (both decoders), notification guide.

## v1.8.0: player first

1.5.0 never showed "Yumeiro is not responding". 1.8.0 audits the player against it, moves heavy work off the main thread and rebuilds source handling, then fixes performance, Yumix, Music, Manga, backup and notifications.

### Player
- No more freezes or "not responding": source gathering runs on one background thread, the list publishes at most every 0.7 s, audio language detection is computed once per link (it ran thousands of regexes per re-sort on the main thread) and sorting uses precomputed keys.
- Video with no audio fixed: on phones the audio path is always decoded to PCM (some devices accepted a passthrough format and played silence) and FFmpeg is tried first for surround formats (AC-3, E-AC-3, DTS, TrueHD).
- The captcha page is blocked: a site check is solved silently in the background and never opens the blank interactive page.
- Automatic source rotation: one quick retry, then the next source. A source that shows no first frame (12 s, 10 s on fast links) or stalls for 25 s moves on by itself.
- Picking a language only changes the audio track of the video that is playing; it never switches to another source.
- Every video has a quality selector, YouTube included. Streams without quality options get Yumeiro's own ladder (snapped to 144p to 4320p) from the real track heights.
- Missing episode thumbnails are filled in from ani.zip and TVmaze.

### Sources
- Never all at once: 10 are shown, Load more fetches 10 more each time.
- Gathered silently in the background, staggered, never simultaneous. Playback starts the moment the first good source is ready; discovery never blocks it.

### Loading skeletons
- The skeleton matches what is opening: direct videos (only the player is coming), movies, series, and titles that open their own page first. Yumeiro remembers which sources open a page.

### Settings
- Settings → Player → Player info: a "Stats for nerds" overlay shown with the controls. Pick the fields: resolution, source, provider, quality, video codec, audio codec, frame rate, video bitrate, buffer, dropped frames, decoder, speed, audio track, subtitle track and audio boost.
- Settings → Audio → Quality and audio: default quality (Auto), default audio (Sub/Dub, Sub by default), default speed, video decoder (Hardware+ recommended), video renderer (Auto recommended), Anime4K enhancement (sharpen for clean 1080p sources), Anime4K GPU tier (mid-range by default), default player, player controls (reorder or hide buttons) and resume playback.

### Performance
- Smoother scrolling, especially on low-end phones: stable list keys, low-end devices (3 GB or less, 4 cores or less) skip crossfades and decode posters in 16-bit.
- The extension market no longer hangs: filtering and the source list are worked out off the main thread.
- Jump back in shows the real last-played item again, video or audio, at the correct position, as in 1.5.0.

### Yumix, Music and Manga
- Yumix: the extension bar hides when you scroll down and comes back on a small scroll up. Search inside "Show videos from" a section (it loads more pages as you search, up to 2000 titles). Yumix Drama is on by default.
- Music: Online by default when online, On-device when offline, switching automatically (a mode you pick yourself is kept while it works). The online feed is endless: after the home shelves end, "Similar to ..." shelves keep coming from your history and the songs on the page, spread over artists (concept from ArchiveTune).
- Manga: redesigned like Yumix, with a source strip, a source sheet with search and language filters, live search, Popular/Latest/Saved, and a bar that hides on scroll.

### Data and system
- Restore is at the top of the backup center: restore the latest backup, pick a file, or find the backup folder (Download/Yumeiro/Backups).
- Notifications work when the app is closed and arrive one at a time at their proper times (a background clock every 3 hours, at least 12 minutes between notifications, re-armed after reboot and update).
- A gallery photo theme now applies across the whole app (correct rotation, lighter scrim, shared decoded image).

### Build
- One universal APK per edition, with native libraries for arm64-v8a, armeabi-v7a, x86 and x86_64. `release-Yumeiro-v<version>.apk` for phones and tablets (Android 9 and newer) and `Yumeiro-TV-v<version>.tv.apk` for TVs (Android 7.0 and newer). No more per-processor files.
- Note: phones on Android 7 and 8 stay on 1.7.0 (the phone baseline is now Android 9).

## v1.7.0: bring back the legacy

1.5.0 was the release people loved; 1.6.0 felt slow, reloaded everything, lost data on restore and mixed the phone and TV experience. 1.7.0 goes back to what made Yumeiro good (fast, reliable, yours) and fixes those problems at the root.

### 1.6.0 vs 1.7.0

| Area | v1.6.0 | v1.7.0 |
|---|---|---|
| Loading | Home, search and details loaded from the network every time | Saved pages: opened pages show instantly from storage and refresh in the background; posters keep a large disk cache (2 % of free space, 64 to 512 MB) |
| Cache and cookies | Grew without limits, only manual clearing | Time limits like a browser: pages refresh after N hours, are deleted after N days, a size cap, and website cookies clear every N days (all adjustable) |
| Backup | One file, partial restore, often broke the running app | Backup v2: pick sections, saved on the phone (Download/Yumeiro/Backups), automatic backups, staged restore that applies on a clean restart, a safety backup before every restore |
| Reset | Clear data from Android settings | Reset center: clear cache, cookies, history, extensions or settings, each with a backup first; erase everything |
| Extensions after restore | Had to be found and added again | Restored with the backup, missing files downloaded again automatically |
| TV | One app for phone and TV | Two apps: **Yumeiro** for phones and tablets, **Yumeiro TV** for Android TV, Google TV and Fire TV, each tuned separately |
| Sources | Name only | Quality, release type, format, size and audio on every source; only the playing group opens; Show more paging so long lists never freeze |
| Audio and subtitle tracks | One long list | Grouped by language, only the playing language open, Show more paging |
| Video details | Missing size, duration and audio for streams | Real size, duration and audio |
| Yumix | Extension filter without search | Search box in the extension filter |

### Two apps: Yumeiro and Yumeiro TV
- Built separately (`mobile` and `tv` product flavors). Yumeiro TV always uses the ten-foot layout and is tuned for TV sticks: smaller memory image cache, 16-bit posters, no crossfades, a leaner video buffer, landscape only and no picture in picture.
- The phone app has no TV launcher entry any more. Installed on a TV, it offers Yumeiro TV through the updater; it installs over the phone app and keeps everything.
- Release files: `Yumeiro-v<version>-<abi>.apk` and `release-Yumeiro-v<version>.apk` for phones, `Yumeiro-TV-v<version>-<abi>.tv.apk` and `Yumeiro-TV-v<version>-universal.tv.apk` for TVs. Each app's updater takes only its own files (1.6.0 updaters never pick TV files).
- The TV home has a single Settings entry (at the bottom of the rail), with the Yumeiro logo at the top.

### Backup, storage and reset
- Settings, Backup, storage & reset: back up library, history, progress, extensions and repositories, settings, trackers and downloads list; choose a folder; restore any backup with counts per section.
- Restore is staged: it is written first and applied on a clean restart, so nothing is half restored. A safety backup is taken before every restore and reset.
- Automatic backups every few days (daily by default), skipped when nothing changed, keeping only the newest few.

### Speed
- Saved pages for home rows, searches (up to 1 hour) and details. A refresh still happens in the background.
- Larger poster disk cache sized from free space.

### Music player
- Codec details under the artist in Now Playing, live from the decoder: codec (Opus, AAC-LC, HE-AAC, MP3, FLAC, ALAC, Dolby...), bitrate, sample rate, bit depth and channels, with a Lossless badge for FLAC, ALAC and PCM. Song info adds the codec string and whether the decoder is hardware or software. Works for songs on the device and online songs.
- Online music search and song lists no longer show a download icon on every row. Long-press a song (or use the song options) to download it.

### Sources and tracks
- Each source shows quality, release (WEB-DL, BluRay, CAM...), format (HLS, DASH, MP4, MKV), size and audio when known; low quality copies are marked.
- Only the group that is playing is expanded; 10 at a time with Show more.
- Audio and subtitle choices grouped by language with Show more.
- The small "i" info icons were replaced with clearer icons everywhere.

### Video and Yumix
- Video details show the real size, duration and audio for streams (1.6.0 left them empty for most online videos).
- Yumix: a search box in the extension filter sheet, so long extension lists are quick to filter.

### Cache and cookies
- Saved pages work like a browser cache: each kind has a refresh age and a delete age, the whole cache has a size cap, and old entries clear themselves. Settings, Backup, storage & reset shows the size and lets you change the limits.
- Website cookies (used by sign-ins and site checks) clear every N days, or never.

### Security and privacy
- Extension install: the extension's manifest is read in memory, no temporary file in the shared temp folder.
- Private DNS (DNS-over-TLS): the resolver's certificate name is checked again after the handshake.
- Android cloud backup is off in both apps (`allowBackup="false"`). Yumeiro's own backup replaces it, keeps sign-in tokens out of Google Drive and still lets Android 12+ phone-to-phone transfer follow the rules in `data_extraction_rules.xml`.
- Saved page file names use SHA-256.
- CodeQL: the full scan of this release reports 0 open alerts (1.6.0 had 32). Accepted results are listed rule by rule, with reasons, in `docs/security/AUDIT.md`.
- No open Dependabot or secret-scanning alerts.

### Fixed
- Restore no longer breaks the running app: it is applied on a clean restart, and a backup that fails twice is dropped instead of looping.
- Extensions missing after a restore are downloaded again.
- Long source, audio and subtitle lists no longer freeze the watch page.
- Yumeiro TV no longer shows the phone/TV layout chooser or the extra Settings card on its home.

### Tests
- 640+ JVM / Robolectric tests, 0 failures. New: Backup v2 round trip, staged restore, resets, prune and saved pages (run on Android 7, 10, 14 and 16), both app editions, updater edition picking, source facts, language track groups, codec details and the music rows.
- CI builds, tests and lints the phone app and the TV app separately.

### For developers
- Gradle tasks: `assembleMobileRelease`, `assembleTvRelease` (and `Preview` / `Debug`). Edition switches live in `Edition.kt`.
- Handover: `docs/HANDOVER.md` §29 and `docs/TV-AND-PHONE.md`.

## v1.6.0: redesign (R1 to R11)

The redesign was built in a separate working repository on top of v1.5.0 (`af8349e`) and lands here in one pull request.

### Current (v1.5.0) vs new

| Area | Current: v1.5.0 | New: this release |
|---|---|---|
| Adding extensions | A separate add flow per format (CloudStream repo, Aniyomi/Mihon repo, Stremio, JavaScript, servers) | **Add anything**: one field, file picker or "Open with" link for every format; the app detects the kind and installs it in the right place |
| CloudStream compatibility | Plugins that need Jetpack Compose (their own settings UI) or extractors removed in CloudStream 4.8 failed to load | 2,247 of the 2,248 market plugins link against the app (audit in `docs/EXTENSION-COMPAT.md`); the one left drives CloudStream's own screens |
| Incoming links | Only media files and playlists | Also `cloudstreamrepo://`, `stremio://`, `aniyomi://`, `tachiyomi://`, `mihon://`, `mangayomi://`, `.cs3` and extension `.apk` files |
| Android versions | Android 9+ | Android 7.0+ |
| APKs | One universal APK | `arm64-v8a`, `armeabi-v7a` and universal |
| TV | Phone layout on a TV; some options unreachable with a remote (#25) | TV mode: left rail, visible focus, remote-first player |
| Home | Previous Home | Continue watching, colour shortcuts, Quick picks, endless For you feed |
| Yumix (online video) | Feed with extension rows | Hybrid feed, YouTube-style category bar (All, Anime, Movies, Series), filter sheet, resume banner, latest episodes, Sub/Dub per language |
| Player | Fixed picture size; captions could sit under the seek bar | Pinch to zoom 100 to 400 %, subtitle style editor, captions move above the seek bar while the controls show, playback facts |
| Watch page | Previous layout | Watch page under a docked player, source and subtitle pickers, download popup with keep options |
| First run | Extensions loaded at once | Welcome choice, explore tour, setup checklist; extensions wait until the guide is done |
| Background | Original gradient | Same original gradient and glow (painted scene experiments removed), or your own photo |
| Library | Tabs | No tabs: colour shortcuts, Videos and Reading pages |
| Notices | Pull only | Optional instant notices through Firebase Cloud Messaging |
| Antivirus | Flagged 2 / 67 on VirusTotal | 0 / 66 (preview) and 0 / 68 (release) |
| Security | See the fixes below | Login CSRF, private-file access, backup restore, stream finder and server abuse guards fixed |

### New
- **Add anything (auto-detect)**: Extensions menu and the Sources hub header take any link, short code (as in CloudStream) or file, and "Open with" from other apps lands there too. Detected: CloudStream plugin, repository or plugin list; Aniyomi or Mihon repository or extension APK; Stremio add-on; Mangayomi JavaScript repository; Jellyfin, Emby or Plex server (sign-in follows). A confirm dialog shows what was found before anything installs.
- **Extension compatibility**: restored the extractors CloudStream 4.8 removed (`GMPlayer`, `Okrulink`, `VidSrcExtractor`, `VidSrcTo`, `Vidguardto` 1 to 3, `Vidplay` and subclasses) and a JVM locale shim, and R8 now keeps the public Compose API that plugins with their own settings use. `scripts/extension_link_audit.py` re-checks every plugin against a built APK.
- **Yumix category bar**: All, Anime, Movies and Series as small chips under the header, like YouTube.
- **Video pinch to zoom**: two fingers zoom the picture 100–400 % and pan it without opening black edges; it snaps back near 100 %, shows the zoom level, and a *Reset zoom* pill appears with the controls. Only the picture scales, so subtitles and controls stay sharp. A second finger cancels a seek drag instead of jumping.
- **Subtitle style**: size (75–200 %), colour, outline / shadow / box / none, bold, height above the bottom, and *keep the file's own colours*. Live preview. In the player's subtitle menu and in Settings → Video player. The default still follows Android's caption settings.
- **Android TV, Google TV and Fire TV**: TV mode with a left navigation rail, visible focus on every control, and a remote-first player (seek, play/pause, controls, media keys, Back). Addresses "can't click all the options with the Firestick remote" (#25).
- **Android 7.0+** (was 9) and **one APK per processor**: `arm64-v8a`, `armeabi-v7a` and the universal APK.
- **First-run guide**: a welcome choice (music, video, anime, live TV), a tutor-style explore tour and a setup checklist.
- **Extensions wait for the guide**: on a first run nothing extension-related loads, installs, syncs or shows messages until the guide is finished or skipped. Returning users are not affected.
- **New Home**: *Continue watching*, colour shortcuts, Quick picks and an endless *For you* feed. **Library** without tabs.
- **Yumix** (the online video hub): hybrid feed, filter sheet, resume banner, categories, latest episodes, per-language Sub / Dub groups with an audio filter, and a built-in short-drama source.
- **New watch page** under a docked player; **Live TV hub**; smooth page transitions; *See more* rows.
- **YouTube / YouTube Music**: dynamic discovery, quick picks without a download button in the way, song downloads.
- **Link player auto-capture**: pages that hide their stream are opened in the background and the real stream is played.
- **Playback facts**: size, duration and audio format of what's playing.
- **Instant notices (optional)**: Firebase Cloud Messaging for announcements, updates and maintenance through the existing Yumeiro Cloud Worker. Preview and debug builds use separate topics.
- **Themed dialogs** with severity tones (info, warning, error), theme-legible warning / star / category tints, kana accents (optional).

### Fixed
- **Captions no longer hide under the seek bar**: they move up while the player controls show and go back down when they hide.
- **Backdrop**: the original Yumeiro gradient and glow again; the painted scenes (moon, sun, shapes) are gone. Older "Calm" settings map to it.
- **TV**: a single Settings entry (on the rail), the Yumeiro logo at the top of the rail, no stray glyphs.
- Seek bar jumps and scrubbing glitches; endless Yumix feed loading; smooth navigation between tabs.
- Manga extension install crash.
- A clean clone failed to build (bundled ISRG root certificate was ignored by git).
- Many edge cases from the R10 edge-case audit (`docs/EDGE-CASE-AUDIT.md`), including dock sizing and navigation crash paths (`AppNavigationCrashTest`).

### Security and privacy
- **Antivirus false positives** (v1.5.0 was flagged 2 / 67) fixed at the cause, without removing features: the preview build scans 0 / 66 and the release build 0 / 68 on VirusTotal. See `docs/security/VT-REPORT-r11.md`.
- **Tracker sign-in (login CSRF)**: any web page or app could open `yumeiro://anilist-login#access_token=…` and swap in another AniList account or sign the user out. Redirects are now accepted only within 10 minutes of tapping *Sign in* in the app, only once, and only if AniList accepts the token. MyAnimeList's PKCE verifier is single-use.
- **"Open with" private-file access**: other apps can no longer make Yumeiro open its own private files (`file:///data/data/…`).
- **Backup restore**: only writes to the known data folders; extension code is restored only when the user ticks it (a shared backup could carry code); 768 MB / 50 000-file limits stop zip bombs.
- **Stream finder**: a hostile page can no longer grow the capture list without limit through the JS bridge.
- **Yumeiro Cloud (server)**: a single phone can no longer move the shared airing timetable for everyone (changes to a confirmed time need two devices, each at least 3 days old); follow lists are written as diffs and at most once per 10 minutes per device, so nobody can burn the free plan's daily database write budget and stop push for all users. Needs migration `server/migrations/0003_abuse_guards.sql`.

### Tests
- `UniversalAddTest` (detection without a network), the extension link audit over 2,248 market plugins, a live load probe of the plugins that needed the restored extractors, and `RealAppShotsTest` tours with real SoraAnime and CineStream feeds.
- 590+ JVM / Robolectric tests (TV layout and mode, navigation crash paths, playback recovery, zoom maths, subtitle style, onboarding gate, intent and backup guards) and 20 server tests, all passing.
