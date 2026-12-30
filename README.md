# Vetro

<p align="center">
  <img src="images/promo/vetro-banner-16x9.png" alt="Vetro — your whole library: anime, movies, series, manga and audiobooks in one place" width="760" />
</p>

<p align="center">
  <strong>One place to collect, watch, read, listen to and remember the stories you love.</strong><br />
  Anime · Movies · TV series · Manga · Manhwa · Audiobooks
</p>

<p align="center">
  <a href="https://github.com/Phnem/Vetro/releases/latest"><img src="https://img.shields.io/github/v/release/Phnem/Vetro?include_prereleases&style=flat-square&label=release&color=E85002" alt="Latest release" /></a>
  <a href="https://github.com/Phnem/Vetro/releases"><img src="https://img.shields.io/github/downloads/Phnem/Vetro/total?style=flat-square&color=333333" alt="Downloads" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-333333?style=flat-square" alt="MIT License" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-34C759?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
</p>

<p align="center">
  <a href="https://github.com/Phnem/Vetro/releases">Releases</a> ·
  <a href="#whats-new-in-360">What's new</a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="#roadmap">Roadmap</a> ·
  <a href="#what-vetro-does">Features</a> ·
  <a href="#screens">Screens</a> ·
  <a href="#install">Install</a> ·
  <a href="https://drive.google.com/drive/folders/1pUrXV6LYuEcoi6fMrsQpk9VXlWUhVo5f?usp=sharing">Community sources</a> ·
  <a href="https://docs.google.com/forms/d/e/1FAIpQLSeov9HZLYJvjpecngntqbXifCwdSXPf_t5G0PLqaob0t6pb-A/viewform">Submit a source</a> ·
  <a href="PRIVACY.MD">Privacy</a>
</p>

Vetro is an Android media library. Build a personal collection, follow new episodes as they air, then watch, read or listen without leaving the app. Search, episode checks, enrichment and media sources work over the network; an account and cloud sync are optional, and your saved collection stays readable offline.

Vetro does not host any media. It connects to catalogues and sources that you choose, including your own servers.

> **Latest release:** [`v3.8.13-Beta`](https://github.com/Phnem/Vetro/releases/tag/v3.8.13-Beta), with more accurate manga auto-translation, three-dimensional books on the shelves and experimental AI narration. Download `app-release.apk` (works on any ARM phone); `vetro-arm64-v8a.apk` and `vetro-armeabi-v7a.apk` are smaller or single-architecture builds. The app is actively evolving; source availability can vary by region.

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## What's new in 3.6.0

<p align="center">
  <img src="images/readme/whats-new.svg" alt="What's new in Vetro 3.6.0: a catalogue of about 176,000 audiobooks, smart models that run on your phone, a share card for what you are watching, and quieter per-title notifications" width="880" />
</p>

<table>
  <tr>
    <td width="50%" valign="top">
      <b>A catalogue of 176,000 audiobooks</b><br />
      The first Vetro source for books keeps a search index on the phone, so lookups are instant and work offline. Search by direction and recommendations now ask the Vetro catalogue too, and your collection is linked to it on the first start.
    </td>
    <td width="50%" valign="top">
      <b>Smart models on your phone</b><br />
      Title matching, file and genre parsing and taste recommendations run on the device and stay off until you switch them on. Hold any setting to read what it does.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <b>A card for what you are watching</b><br />
      A frosted-glass picture with your nickname, the cover, progress and rating, and a thought-bubble comment of up to 52 characters. Switch between full and minimal data, then save a PNG or share it.
    </td>
    <td width="50%" valign="top">
      <b>Quieter notifications</b><br />
      A bell on every title switches its notifications off, quiet reminders nudge you about titles you paused, and the availability threshold waits for dubbing studios before it pings you.
    </td>
  </tr>
</table>

<p align="center"><sub>Also in this build: a "not dubbed yet" screen in the player, letters that drop into every text field, experimental mini notifications, a description card and one block for the countdown and where to watch on the title page, and no full sync every time you return from Recents.</sub></p>

<p align="center"><a href="CHANGELOG.md">Detailed 3.6.0 changelog</a></p>

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## At a glance

<table>
  <tr>
    <td width="33%" valign="top"><b>Collect</b><br />Anime, films, series, manga and audiobooks in one library, with scores, notes, tags and watch status.</td>
    <td width="33%" valign="top"><b>Track</b><br />Progress by season, episode alerts as notification cards and a release calendar.</td>
    <td width="33%" valign="top"><b>Watch</b><br />A built-in player with smart source ranking, subtitles, downloads and casting to a TV.</td>
  </tr>
  <tr>
    <td width="33%" valign="top"><b>Read</b><br />Manga and manhwa with offline chapters, and optional page-by-page translation.</td>
    <td width="33%" valign="top"><b>Listen</b><br />Audiobooks with chapters, smart rewind, sleep timer and Android Auto.</td>
    <td width="33%" valign="top"><b>Make it yours</b><br />Spring-physics motion, frosted glass, light and dark themes, your own sources.</td>
  </tr>
</table>

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Trailer

<p align="center">
  <a href="images/promo/vetro-trailer.mp4">
    <img src="images/promo/vetro-trailer-preview.webp" alt="Vetro — 15-second trailer: the library, episode alerts, the player, the manga reader, audiobooks, settings and the rating face" width="320" />
  </a>
  <br />
  <sub>▶ Tap to watch the full trailer — 1080 × 1920, 60 fps, with sound.</sub>
</p>

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## What Vetro does

### Your collection

- Anime, films, TV series, manga, manhwa and audiobooks in one library.
- Add titles from search with cover art, genres, descriptions and a 0.0–10.0 score; favourites, notes and watch or reading progress.
- A watch status on every title: Planned, Watching, Completed, Rewatching, On Hold, Dropped or Not Started. Left unset, it follows your progress: Watching for titles you are partway through, Completed for finished ones, and Not Started for a title you added without any progress.
- Sort and filter in one sheet: by content type, status and genre (up to three each), release year, rating and number of episodes with two-handle sliders; search locally or online.
- Rate more than titles: hold an episode or a season to rate it or mark it watched or not watched, or tap the score on a card to change it in place. Episode scores sync with your account.
- Share what you are watching: a frosted-glass card with your nickname, the cover, progress and rating, and an optional thought-bubble comment saved with the title. Choose full or minimal data, then save a PNG or share it.
- Statistics with short AI-written explanations (optional), plus insights: an activity heatmap, a month-by-month curve, rewatch/reread/relisten counts, finished-vs-dropped rates per genre and your last 90 days against the whole collection. A recommendations deck you swipe through.
- Background enrichment fills in missing titles, IDs and links, and keeps episode counts current.

### Always know what's new

- Episode checks across several anime and TV catalogues.
- Progress is counted by season: cards show `S3 E12` instead of a franchise-wide total. A new episode is never marked as watched for you: the counter moves only when you (or the player) move it.
- New episodes arrive as a stack of notification cards. They fold into a bell next to the dock and open as a notification centre.
- A bell on every title switches its notifications off: no push, no card, no waiting for dubbing. Quiet reminders nudge you, at most once in three days, about a title you left unfinished for three weeks or more. An optional availability threshold holds a new episode back until at least four dubbing studios have it.
- Titles that are airing or have unread episodes stay at the top of the library, under favourites.
- A release calendar in the dock's menu: every airing title on its day, a stack of covers when several come out together. When no source names the day of a dub's next episode, Vetro learns it from the weekdays of the episodes that already came out. Tap a day to fold the month into its week with that day's release cards.
- Details show a countdown to the next episode, a trailer, critic ratings, the title logo, backdrop art and Russian dub studios.

### Watch

- A built-in player with picture-in-picture, episode navigation, auto-next and intro skipping.
- Gestures: double-tap seek that accumulates, hold for 2×, pinch to zoom, brightness and volume on vertical swipes, and undo for an accidental seek.
- If a source fails mid-episode, playback moves to another one and keeps the chosen dub.
- Source Intelligence: Vetro scores every source on your device (answer rate, speed, startup, buffering, real resolution, dub continuity) and tries the ones that work best for you first.
- Films and series have their own source cascade, separate for Russian and English.
- Add your own sources: direct links, WebDAV, self-hosted media servers, add-on catalogues and declarative provider packages. Imported packages run sandboxed and are signature-checked.
- **Play on…**: send an episode to a TV over DLNA, or over Google Cast in the GitHub build, and control it from Vetro. A secure local proxy handles streams the TV can't open directly.
- A system media card with poster, `S2 E5`, seek and episode buttons.
- Download single episodes or whole seasons for offline playback, with resumable HLS downloads.

### Subtitles

- Search and pick subtitles online, including with your own subtitle account and API key.
- Generate subtitles on the device with Whisper (whisper.cpp). Models are downloaded in the app; recognition runs locally on arm64 phones.
- No model on the phone? With an OpenRouter key connected in AI Connect, Whisper Large V3 Turbo recognises the speech in the cloud. A downloaded model always comes first.

### Listen to audiobooks

- A separate Books section with shelves from Russian and English sources, cross-source search and automatic fallback when a source goes down.
- The Vetro book catalogue: about 176,000 books with descriptions, genres, series, ratings and covers. It keeps a search index on the phone, so lookups work offline, and the app proves it is the real Vetro to the catalogue server without any Google services.
- A Books tab in the main search: find a book across all sources and add it to your library in one tap.
- Some sources stream while the file is still downloading.
- Books are drawn as small 3D models with the cover on the front board.
- Add your own audiobook folders; the library then groups them into one shelf per author, and each book opens its own details page.
- Sleep timer, skip silence (Off / Light / Normal / Aggressive), playback speed, bookmarks, undo seek and a mini player: a small capsule whose wave moves with the narrator's voice (no microphone), closed by flicking it off the bottom edge.
- Smart rewind: after a long pause the book steps back 5–30 seconds, more the longer you were away.
- Android Auto: browse Continue listening and your Library from the car screen and start a book where you stopped.
- Chapters are recovered for books that ship without them: from CUE sheets, pauses in the audio or speech recognition.
- Subtitles from the book's own text, kept in sync with the narrator.
- A rich system media card: book, author, chapter, cover, speed and favourite buttons.
- Your own covers: **Reload cover** finds another picture for a book, **Import cover** takes an image from a file. An imported cover is uploaded to your cloud and shows up on every device.

### Read manga and manhwa

- Chapters from supported sources, offline downloads, and vertical webtoon or paged layouts.
- Mihon extensions: install sources from the Keiyoushi catalogue inside Vetro, one tap for the recommended set in your language. They are signature-checked, stay in the app's own storage and are searched together with the built-in sources.
- Auto-translation (**in testing and refinement**; official GitHub builds with your own AI key): when the next chapters haven't come out in your language yet, Vetro finds them in Japanese on the publishers' own free-to-read sites, or in English on MangaDex, and translates them page by page in the reader. Only chapters a site gives to everyone without signing in are used. Japanese pages are read on the device and only the recognised lines go to your AI provider, with the title and its description as context; English pages are read by your AI provider, so the page image is sent to it. The small recognition models (about 34 MB) are downloaded from Hugging Face when you switch it on. Chapters that already have a translation in your language are always read as published.
- Page direction, layout and scan-margin cropping are remembered per title; reading progress shows on library cards.

### Make it yours

- Light and dark themes, English and Russian interface.
- Smart models that run on your phone: title matching across catalogues, file-name and genre parsing, and a recommendation ranker that learns from your own ratings. All three are off until you switch them on, and nothing leaves the device unless you opt in to the optional anonymous statistics. Press and hold any setting to read what it does.
- iOS-style motion throughout: spring physics, swipe back from Details and frosted-glass surfaces.
- Optional cloud account with sync and backup, plus import and export of lists from popular trackers.
- Optional Bring Your Own Key (BYOK) AI provider for AI-assisted features.
- A shareable PDF export of the collection, plus database maintenance and diagnostics in Developer Settings.

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Screens

<p align="center">
  <a href="images/preview/01-library.png"><img src="images/preview/small/01-library.jpg" alt="All in one: anime, movies, series, manga and audiobooks in one library" width="31%" /></a>
  <a href="images/preview/02-episodes.png"><img src="images/preview/small/02-episodes.jpg" alt="Never miss an episode: progress by season and a countdown to the next one" width="31%" /></a>
  <a href="images/preview/03-watch-read-listen.png"><img src="images/preview/small/03-watch-read-listen.jpg" alt="Watch, read and listen: the video player, the manga reader and the audiobook player" width="31%" /></a>
</p>
<p align="center">
  <a href="images/preview/04-books.png"><img src="images/preview/small/04-books.jpg" alt="Every story on a shelf: the Books section" width="31%" /></a>
  <a href="images/preview/05-rate.png"><img src="images/preview/small/05-rate.jpg" alt="Rate it: the 10-point rating face and Settings" width="31%" /></a>
</p>
<p align="center"><sub>Tap any screen to open it in full resolution.</sub></p>

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Install

Choose the distribution channel you prefer:

<p align="center">
  <a href="https://github-store.org/app?repo=Phnem/Vetro"><img src="https://img.shields.io/badge/Get%20it%20on-Komi%20Store-007ACC?style=for-the-badge&logo=github&logoColor=white" alt="Komi Store" height="40" /></a>
  <a href="https://f-droid.org/packages/com.phnem.vetro"><img src="https://img.shields.io/badge/Get%20it%20on-F--Droid-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="F-Droid" height="40" /></a>
  <a href="obtainium://app/add?url=https://github.com/Phnem/Vetro"><img src="https://img.shields.io/badge/Get%20it%20on-Obtainium-orange?style=for-the-badge" alt="Obtainium" height="40" /></a>
</p>

The F-Droid build contains no proprietary Google libraries, so Google Cast is available only in the GitHub, Obtainium and Komi Store builds; DLNA works everywhere.

Updates follow the signature, not a switch. A build signed with the author's key updates itself: Vetro checks the releases in the background, downloads a new one over Wi‑Fi, verifies its size, SHA-256 and signature, and installs it. **Settings → Check for updates** shows what is happening. A build signed with any other key, such as the F-Droid one, never updates itself and the option cannot be turned on: F-Droid delivers its updates. Versions are compared by their numbers alone: the suffix (Beta, Stable) does not matter, and a tag marked Alpha is never offered.

Vetro runs on Android 8.0 (API 26) and newer. On-device subtitle recognition and torrent-based audiobook sources need a 64-bit ARM (arm64) device.

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Build from source

Requirements:

- Android Studio with JDK 21
- Android SDK 36, plus the NDK and CMake 3.22.1 (SDK Manager → SDK Tools)
- An Android device or emulator running Android 8.0 (API 26) or newer

whisper.cpp is a git submodule, so clone with submodules:

```bash
git clone --recurse-submodules https://github.com/Phnem/Vetro.git
cd Vetro
./gradlew assembleDebug
```

On an existing checkout, run `git submodule update --init` first. On Windows, use `gradlew.bat assembleDebug`. The debug APK is written to `app/build/outputs/apk/debug/`.

### Optional service configuration

Copy `local.properties.example` to `local.properties` and fill in only the integrations you plan to use. OAuth and cloud-account values are read from environment variables first, then from `local.properties`. Catalogue and enrichment keys (the full list is in `local.properties.example`) are read from `local.properties`. An empty value switches the related feature off. Never commit this file, API keys or signing keys.

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Architecture

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.1-E85002?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-UI-333333?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/SQLDelight-data-333333?style=flat-square" alt="SQLDelight" />
  <img src="https://img.shields.io/badge/Media3-ExoPlayer-333333?style=flat-square" alt="Media3" />
  <img src="https://img.shields.io/badge/Koin-DI-333333?style=flat-square" alt="Koin" />
  <img src="https://img.shields.io/badge/Ktor-network-333333?style=flat-square" alt="Ktor" />
  <img src="https://img.shields.io/badge/whisper.cpp-NDK-34C759?style=flat-square" alt="whisper.cpp" />
</p>

Vetro is a Kotlin and Jetpack Compose Android application with unidirectional state flow and separate data, domain and UI layers.

- **Modules:** `:app`, `:core:network` (catalogue, source and enrichment clients), `:baselineprofile`, and `build-logic` for convention plugins.
- **UI:** Jetpack Compose, Navigation Compose, a custom iOS-style design system (spring motion tokens, frosted glass), Material 3 where it fits.
- **State and DI:** immutable UI state, Kotlin Flow, ViewModels and Koin.
- **Data:** SQLDelight, DataStore, small JSON file caches, and WorkManager for downloads, sync and background checks.
- **Network:** Ktor on a single shared OkHttp client, Apollo GraphQL, per-host rate limiting and circuit breakers.
- **Playback:** AndroidX Media3 / ExoPlayer; DLNA (and Google Cast in the GitHub build) for remote playback; libtorrent4j for streaming torrent sources.
- **Native:** whisper.cpp built with the NDK for on-device speech recognition.
- **Performance:** a shipped baseline profile, narrow R8 rules and ast-grep UI guardrails (`scripts/lint-ui.sh`).

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Roadmap

- **Vetro API: our own API.** Today the app talks to many catalogues and sites, and each of them can change or go down. We are building an API of our own so that Vetro asks one service. It already serves **books** (the audiobook catalogue), the **Anime** and **TV Series** search tabs and the linking of your collection to the catalogue; **manga** and the rest follow. Nothing changes for you until each part is ready, and sources you connect yourself keep working as they do now.
- Further work follows the [changelog](CHANGELOG.md): each release lists what has already shipped.

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>

## Privacy

Vetro does not require an account to manage a collection. Network requests happen when you use online search, episode checks, media sources, enrichment, sync or backup, update checks, or an optional AI provider. Credentials for your own servers and accounts are stored encrypted on the device. See [PRIVACY.MD](PRIVACY.MD) for the full policy.

## Contributing

Issues and pull requests are welcome. Before proposing a change, please read the existing architecture, and keep secrets, signing keys, build output and personal `local.properties` files out of commits.

## License

Vetro is released under the [MIT License](LICENSE).

<p align="center"><img src="images/readme/divider.svg" alt="" width="880" /></p>
