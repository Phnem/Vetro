# Vetro changelog

## v3.8.14-Alpha — January 2, 2027

App version: `v3.8.14-Alpha`. Android version code: `394`.

### New

- A second design update behind the "New design" switch in the developer menu, off by default. It keeps the current colours and changes the shapes: corners, nested corners and spacing follow one grid, text uses fewer sizes, and some motion is different.

### Changed

- The design introduced in 3.8.12 is now permanent. The "New design" switch no longer brings the older look back; it turns on the update above instead.

### Known limits

- The second design update is a preview. It has been checked on an emulator, not on a phone.
- "Similar to …" on recommendation cards is hard to read over light covers, in both looks.

### Downloads

- `app-release.apk` is the universal build (arm64-v8a and armeabi-v7a). The in-app updater takes this one.
- `vetro-arm64-v8a.apk` is for 64-bit ARM phones and `vetro-armeabi-v7a.apk` for 32-bit ones.

## v3.8.13-Beta — December 30, 2026

App version: `v3.8.13-Beta`. Android version code: `393`.
Everything since 3.8.12-Beta.

### Manga auto-translation

- Japanese text is read by a new recognition model, PP-OCRv6_manga. On a public test set of independent artists' pages it read 91% of speech balloons without a single mistake, up from 79% for the previous model. Handwritten and decorative lettering improved the most, from 48% to 76%. On cleanly printed manga both models read about 95% of balloons perfectly, and the new one gets half as many characters wrong.
- The models take 34 MB instead of 128 MB. If auto-translation is already on, the new ones download by themselves the next time a page needs translating, and the old files are then deleted.
- Reading a balloon is faster: 74 ms instead of 121 ms on average on a Xiaomi 13, counting the models alone.
- Small readings printed beside kanji (furigana) are left out of the text that goes to the AI.
- Pages translated earlier are translated again with the new model the next time you open them.

### Books

- Books on the shelves are now three-dimensional by default, with curved spines and textured bindings (Android 10 and newer). The "New books" switch in the developer menu brings the flat ones back. If you have already set that switch yourself, your choice is kept.
- New and experimental: AI narration. A round button next to "Listen" turns a book's text into an audiobook with your own Gemini or OpenRouter key, in Russian or English. The size, the length and an approximate price are shown before it starts, and an interrupted job continues without paying twice for finished parts.

### Known limits

- AI narration has not been tried on a full book yet, so start with a short one. Time and price are estimates.
- The "On my PC" narration mode needs a Vetro Mind version that is not out yet; 1.0.1-Beta does not support it.
- The new recognition model can still lose the second mark in "!!", mix up similar kana and misread emoticons.

### Downloads

- `app-release.apk` is the universal build (arm64-v8a and armeabi-v7a). The in-app updater takes this one.
- `vetro-arm64-v8a.apk` is for 64-bit ARM phones and `vetro-armeabi-v7a.apk` for 32-bit ones.

## v3.8.12-Beta — December 24, 2026

App version: `v3.8.12-Beta`. Android version code: `392`.
Everything since 3.7.2-Beta, including the 3.7.4 to 3.8.11 Alpha builds.

### New design

- The reworked interface is now on by default: home, settings sheets, search, filters, books, statistics header, floating docks and a warm light theme with a sand accent. The "New design" switch in the developer menu brings the previous look back. If you have already set that switch yourself, your choice is kept.
- The cover on a title or book page fades into the page, and a book page takes its colour from the cover.
- Details: "Watch" is a wide button next to round Download and Favorite, the status and the notification bell share one line, and the trailer is a play button on the cover.
- Statistics is redrawn as coral cards. Tap a column, a segment, a day or a row for an explanation, and tap a card to flip it to its description. The overview can be limited to the last year or month.
- The dark theme background is #141211.

### Smoother screens

- Opening a title, going back to the home screen and opening the sort sheet no longer build the whole screen in a single frame. On a Xiaomi 13 the longest frame of these transitions became about a third shorter or better.
- Opening search is smoother: hidden screens and closed sheets no longer follow the keyboard.
- Hidden animations no longer keep the screen redrawing while nothing moves.

### Books

- Books can be read in the app: EPUB, FB2, TXT and PDF from legal open libraries, with chapters, a saved position, pages or a continuous strip, light, sepia and dark pages, font size and hyphenation.
- Catalogue books that have no audio have their own page.
- Books without a cover look like cloth-bound volumes, and spines on the shelves are matte cloth.
- The book player on the home screen hides after 24 hours without playback.

### AI on your own key

- Connect almost any AI provider with your own key. Vetro recognises the key, shows where it will be sent and asks you to confirm the address before any request leaves the phone.
- The AI agent, subtitle translation and cloud speech recognition run on that key. Without a key they ask you to connect AI in Settings.
- The agent searches the Vetro catalogue, shows title cards and can add a title to your collection. The full chat is a screen of its own.

### Collection

- Every content type can be switched off in Settings: anime, manga, films, series, books and games. Nothing is deleted.
- Films and series are separate categories with their own filter, search and icon.
- A games category, off by default, with search and a page for each game.
- Public anonymous reviews under catalogue titles, checked by an AI moderator.

### Player and downloads

- The subtitles menu has four items: Off, Search subtitles, Generate subtitles, OpenSubtitles. Generated subtitles appear while the episode is still being recognised.
- Downloads can be paused, resumed and cancelled, in the app and in the notification. A resumed download continues from where it stopped, and one interrupted by closing the app waits for "Resume".
- Torrent downloads show real progress, fail with a clear message when nobody seeds the file, and no longer crash on Android 17.
- On Android 14 and newer, downloads are no longer cut off by the 6-hour daily limit for background work.
- Playing an episode first looks in the downloads folder.
- Short messages in the top capsule tell what is happening while an episode looks for a stream.

### Fixed

- Watching a torrent no longer fills the phone's storage; what earlier versions left behind is removed on the first start.
- A title just added from search no longer opens with every episode marked as watched, and no longer gets the "Watched" status on its own.
- "You haven't watched it in a while" no longer offers a title whose last episode is already watched.
- The episode list scrolls under the status bar without a hard edge.
- A sheet opened after a back gesture no longer has its top corners cut off.

### Known limits

- The player, sheet motion and tab transitions are still the old ones in the new design.
- Items saved earlier as series that are really films appear only under Series and All.
- Games in the collection stay on the device and are not synced to the cloud yet.
- Footnotes in books cannot be opened yet, and books without a text file in an open library cannot be read.
- While a torrent file is being copied to the Movies folder, it needs twice its size in free space.

### Downloads

- `app-release.apk` is the universal build (arm64-v8a and armeabi-v7a). The in-app updater takes this one.
- `vetro-arm64-v8a.apk` is for 64-bit ARM phones and `vetro-armeabi-v7a.apk` for 32-bit ones.

## v3.8.11-Alpha — December 24, 2026

App version: `v3.8.11-Alpha`. Android version code: `391`.

### New

- "New design" switch in the developer menu, off by default. It turns on a reworked interface: home, settings sheets, search, filters, books, statistics header, floating docks and a warm light theme with a sand accent. With the switch off, the app looks as before.
- With the new design on, the cover on a title or book page fades into the page, and a book page takes its colour from the cover.
- With the new design on, book spines on the shelves are matte cloth, and the AI Connect steps after entering a key (provider, address, check, model) have new cards and search.

### Changed

- The mascot animations in the support reminder take less space: 19.9 MB instead of 24.4 MB.

### Known limits

- The new design is a preview: the player, sheet motion and tab transitions are still the old ones.

## v3.8.10-Alpha — December 22, 2026

App version: `v3.8.10-Alpha`. Android version code: `390`.

### New

- Every content type can be switched off in Settings: anime, manga, films, series, books and games. A switched-off section disappears from the collection, type filter, search, genre tiles, image search, calendar, recommendations, statistics explanations, notifications and the AI chat. With books off, their dock button and player are hidden too. Nothing is deleted, and at least one section other than books stays on.
- Films and series are now two separate categories, each with its own filter, search and icon. A film or series added by hand is saved with its own type.
- Tapping a game in search opens its page with the catalogue details.

### Changed

- Books without a cover look like cloth-bound volumes with gilded rings, and the other book models got a fold line and finer texture.
- The book player on the home screen hides after 24 hours without playback.
- The support reminder shows one of four new mascot animations, never the same twice in a row.

### Fixed

- AI Connect: tapping a model now saves the key and closes the sheet.
- Books without a cover no longer flicker on a fast swipe from the home screen.
- The reader panel no longer breaks its corners when collapsing, and its page slider turns pages.
- The alpha update channel now stays on after installing an alpha build, until you switch it yourself.

### Known limits

- Items saved earlier as series that are really films now appear only under Series and All.

## v3.8.9-Alpha — December 17, 2026

App version: `v3.8.9-Alpha`. Android version code: `389`.

### New

- Books can be read in the app. The book page has a "Read" button for books that have a text file in a legal open library; the file is downloaded once and kept on the phone.
- EPUB, FB2, TXT and PDF. For text books: chapters and contents, a saved reading position, pages or a continuous strip, light, sepia and dark pages, font size and hyphenation.
- Books from the catalogue that have no audio now have their own page, with covers from the catalogue.
- Experimental: 3D books with curved spines on the shelves. Off by default — Settings, developer section, "New books" (Android 10 and newer).

### Changed

- The manga and book readers share one set of bottom controls: clock, strip/pages switch, two buttons, and an expanded panel with the page slider and previous/next chapter. In manga, tap "Page" again to change the reading direction.
- On the book page "Read" is now the main button, with the audiobook and like buttons next to it.

### Known limits

- Footnotes in books cannot be opened yet.
- Some books list service pages such as "Titlepage" and "Imprint" in their contents.
- Books without a text file in an open library cannot be read.
## v3.8.8-Alpha — December 14, 2026

App version: `v3.8.8-Alpha`. Android version code: `388`.

### Fixed

- Watching a torrent no longer fills the phone's storage. Only the title being watched is kept, as cache, and what earlier versions left behind is removed on the first start.
- A torrent download could crash the app on Android 17. Torrents are now downloaded into the app's own storage and copied to the Movies folder when the file is ready.
- "You haven't watched it in a while" no longer offers to continue a title whose last episode is already watched and has no sequel series.
- The same reminder is no longer sent for titles left for more than 90 days.

### Changed

- On Android 14 and newer, downloads are no longer cut off by the 6-hour daily limit for background work. Where the system still stops one for that reason, it is paused and continues when the app is opened.
- A paused torrent download continues without checking everything already downloaded again.
- Torrents ask all their trackers at once, so peers are found sooner.

### Known limits

- While a torrent file is being copied to the Movies folder, it needs twice its size in free space.
- The storage and crash fixes were not checked on the Samsung phone where the problems were seen.
## v3.8.7-Alpha — December 13, 2026

App version: `v3.8.7-Alpha`. Android version code: `387`.

### New

- Video downloads can be paused, resumed and cancelled: on the episode and season buttons and in the download notification. A resumed download continues from where it stopped.
- A games category, off by default. One switch in Settings adds games to search, to the content type filter and to the genre tiles. Games come from the Vetro catalogue and have a page with a play status.

### Changed

- A download interrupted because the app was closed or killed now stays paused and waits for "Resume" instead of starting again on its own.
- The series category is written "TV/series" everywhere it has a name.
- The developer switch for the coral accent is gone.

### Fixed

- A stuck download could not be stopped and was restarted on every launch, which could crash the app again and again.
- Downloading a film or a series shows the percent, on the screen and in the notification.
- AI connection: "All providers" opens with an animation, and closing it returns to the key screen instead of closing the whole sheet.

### Known limits

- On a phone the release build was checked with one episode download: pause, resume, cancel, and reopening after the app was killed. The notification buttons, season queues, films and torrents were not checked. The cause of the reported crash is not confirmed by a crash log.
- If a source link expires during a long pause, the download ends with an error and has to be started again.
- Games added to the collection stay on the device and are not synced to the cloud yet.
- Game search does not find some titles by their Russian spelling.

## v3.8.6-Alpha — December 12, 2026

App version: `v3.8.6-Alpha`. Android version code: `386`.

### New

- An experimental "Coral accent" switch in the developer settings swaps the brand orange for the statistics coral across the whole app. It is off by default.
- AI connection: a key can be taken straight from the clipboard on the Settings card. The key screen names the provider as soon as the key is typed, takes your own OpenAI-compatible address, and shows the host the key will be sent to.

### Changed

- The AI connection card and the AI Connect screen are laid out anew: a single close button, the full mascot on the key form, a paste button and an eye inside the key field, and one group with your own address, all providers and the link to get a key.

### Fixed

- The period menu in statistics is drawn like the rest of the cards instead of looking like a system menu.
- The "All time" pill and the filter labels in statistics have white text.
- The explanation bubble in statistics sits above the tapped row or tile and no longer covers the card.

### Known limits

- The new AI Connect screen was checked on a phone in the dark theme, in Russian, with a made-up key. A real connection, the connected state of the card and the light theme were not checked.

## v3.8.5-Alpha — December 12, 2026

App version: `v3.8.5-Alpha`. Android version code: `385`.

### New

- Statistics is redrawn. Every block is its own coral card with white columns, ring, tiles and line. Tap a column, a ring segment, a day, a month or a row: it turns black and a bubble explains it; tap again to clear. Tap the card itself to flip it to the description.
- Genre labels on the charts are two letters; the back of the card spells them out. The colour legends are gone.
- The collection overview can be limited to the last year or month (by the date a title was added), and the monthly chart shows half a year, a year or all time.

### Changed

- Details: "Watch" is now a wide button next to round Download and Favorite; the status chips and the notification bell share one line; the trailer is a play button on the cover.
- Menus on Details have outlined icons, and the quality menu is glass like the others.
- AI connection: the separate "AI Connect" row and the agent switch are gone, the card at the top of Settings does it all, and the agent is on whenever a key is connected. The key step has the mascot, which covers its eyes while a hidden key is typed. "Done" is a button, the provider links are one plaque, the system Back gesture steps back inside the sheet.
- Tile icons are neutral instead of orange.

### Fixed

- A sheet opened after a back gesture no longer has its top corners cut off.
- The calendar for watch dates now opens with an animation.

### Known limits

- The new statistics was checked on a phone in the dark theme, in Russian. The light theme and English were not checked, and genre charts with several columns were not seen on real data.
- The "OK" button at the bottom of statistics still has the old orange style.

## v3.8.4-Alpha — December 11, 2026

App version: `v3.8.4-Alpha`. Android version code: `384`.

### Fixed

- Downloading from a torrent source no longer spins forever. The file is now downloaded the way a normal torrent client does it: the chosen file is fetched in full, the progress is real, and when nobody seeds it for three minutes the download fails with a clear message instead of running for half an hour. A cancelled or failed download removes the torrent and its partial file.
- Torrent metadata is now taken from the magnet link with trackers or the `.torrent` file found by the search, not from the bare hash, which often never arrived.
- The "Show more" pill on the Details screen is hidden when the description already fits in five lines.

### Changed

- Playing an episode first looks in the downloads folder: if the episode is there, the local file plays even when the screen has not scanned the folder yet.
- The book mini player is back to the previous design; the island around the camera is removed.

### Known limits

- The end of a torrent download (moving the finished file into place and playing it from the folder) has been checked in code only, not on a phone with a finished file. The start of a download was checked on a phone.
- The episode row still shows a spinner without a percentage while a torrent downloads.

## v3.8.3-Alpha — December 10, 2026

App version: `v3.8.3-Alpha`. Android version code: `383`.

### Fixed

- A title you have just added from search no longer opens with every episode marked as watched, and an episode you have watched only a third of is no longer marked either. The episode counter of a new title is the total number of episodes, not what you watched, so the episode list now reads progress only from playback and your manual marks.
- A new title whose season has fully aired no longer gets the "Watched" status on its own; it stays "Not started" until you watch something.
- Progress pulled from Shikimori and AniList is written as watched episodes for new titles, and a push sends the number of episodes you actually watched instead of the total.

### Changed

- Subscriptions are gone. The AI agent, subtitle translation and speech recognition run on your own key; without a key they ask you to connect AI in settings. Subtitle search and files are served to every install by the server.
- The card at the top of Settings is now "AI connection": it shows the connected provider or "None" with a "Connect" / "Change" button.

### New

- The agent on your own key works with Gemini and Cohere keys (tool calls).
- Cloud speech recognition works on any own key that supports it: OpenRouter, Groq, OpenAI, Together, DeepInfra, Mistral and Gemini.
- The collapsed audiobook pill is tappable right under the status bar, and its keyline takes the colour of the cover.

### Known limits

- Not tried on a phone yet: the watched marks on new titles, the sync of progress for new titles, the pill tap zone.
- A count typed by hand into a new title in the edit screen is ignored by the episode list; mark episodes in the list instead. The cloud backup and MyAnimeList sync still carry the old counter.

## v3.8.2-Alpha — December 10, 2026

App version: `v3.8.2-Alpha`. Android version code: `382`.

Note: the earlier alphas published as v3.7.10-Alpha and v3.7.11-Alpha now carry the tags v3.8.0-Alpha and v3.8.1-Alpha.

### New

- The AI agent on your own key now searches the Vetro catalogue, shows title cards with covers and "Details" / "Add" buttons, and can add a title to your collection. Collection answers are cards too, with "Open" and, for duplicates, "Keep this one".
- The agent on your own key sees attached images when the connected model supports images (OpenAI-compatible and Anthropic).
- Audiobook mini player: the collapsed state is a pill around the front camera with the cover on one side and the sound bars on the other; the expanded card sits under the camera.
- A swipe or a tap on anything else while the player is expanded collapses it back to the pill.
- Island notifications get a thin adaptive keyline on dark backgrounds, tinted with the colour of the activity (orange while playing, white when paused); on light backgrounds the island stays plain black.

### Changed

- The dark theme background is now #141211 by default. The black shade switches and the AMOLED island switch are gone from the Developer section.

### Known limits

- Not tried on a phone yet: the pill geometry around the camera on different devices, the outside-touch collapse, the keyline colours, catalogue search and images in the agent on your own key.
- No Gemini or Cohere keys in the agent yet; speech recognition on other providers' keys is still missing.

## v3.7.11-Alpha — December 9, 2026

App version: `v3.7.11-Alpha`. Android version code: `381`.

### New

- Universal BYOK: connect almost any AI provider with your own key. AI Connect recognises the key, shows where it will be sent and asks you to confirm the address before a single request leaves the phone; keys go only to a confirmed address, redirects are not followed, and keys are excluded from backups.
- Everything that needed a subscription now also works on your own key, with no quota: AI subtitle translation (any text provider), cloud subtitle generation (OpenRouter, Groq or OpenAI key) and the AI agent (OpenAI-compatible providers and Anthropic). Without a key the subscription path works as before.
- Public anonymous reviews under catalogue titles, checked by an AI moderator.
- Subscription card at the top of Settings: Free with "Upgrade", Pro and Ultra with "Renew".
- Player warms the stream up while search phrases are shown, so the video opens ready.
- Developer section: three exclusive black shades for the interface and an experimental audiobook mini player in a dynamic island.

### Changed

- The AI island is removed: pull-to-refresh on the home screen and the AI button next to the search field work as before.

### Known limits

- The agent on your own key works with your collection only: no catalogue search, no adding new titles, no image attachments, no Gemini or Cohere keys yet.
- Keys of newly supported providers are not synced to the cloud.
- Providers beyond the built-in ones were not tested live.

## v3.7.10-Alpha — December 6, 2026

App version: `v3.7.10-Alpha`. Android version code: `380`.

### Changed

- The subtitles menu in the stream player is rebuilt around four items: Off, Search subtitles, Generate subtitles, OpenSubtitles.
- Search looks in the file first (embedded tracks), then in Wyzie. If anything is found in any language, the row slides up and opens a language list. A language that exists in the file or in Wyzie is delivered as is; any other language is translated by AI.
- Generate sends the audio to cloud Whisper (large-v3-turbo, through the Vetro server) and offers a language too: if it differs from the language of the video, the transcript is translated by AI. Cues appear progressively while the episode is being recognised.
- Subscription only: cloud recognition and AI translation use the monthly quota, one episode takes one slot however long it is. Generated subtitles restored on the next episode count against it as well.
- On the phone the only local model left in the player is the small one that checks whether audio and text match (Synchronization). The local Whisper models and translation packs are gone from the player menu; audiobooks keep theirs.

### Added

- Server routes `/v1/subs/transcribe` and `/v1/subs/file` on api.vetrostudio.bid (cloud Whisper and Wyzie files without spending quota), with an audio cap per episode.

## v3.7.9-Alpha — December 6, 2026

App version: `v3.7.9-Alpha`. Android version code: `379`.

### New

- AI island (experimental, off by default; switch "AI island" in the Developer section). It replaces pull-to-refresh on the home screen and the quick-AI button next to the search field: pull the list down and a black drop stretches out of the camera; release past the threshold and it unfolds into the quick chat window, closing folds it back into the camera.
- The empty AI chat now greets you with a large "Hello! How can I help you today?" and four topic cards.

### Changed

- Both AI chats follow the details page more closely: your messages and the send button are black in the light theme and white in the dark theme, with orange kept for accents.
- The sync notification no longer pops up on every launch: at least 30 minutes pass between appearances.

### Fixed

- "Stats" in the "..." menu was dimmer than the other rows because the last of seven rows was still fading in; all rows now settle at full brightness.
- The title pill in the AI chat header was thinner than the round buttons beside it; it now matches their height.
- With the keyboard open, the second row of topic cards was squeezed into a thin strip; the chat now shows only the rows that fit.

## v3.7.8-Alpha — December 6, 2026

App version: `v3.7.8-Alpha`. Android version code: `378`.

### Changed

- The full AI chat is a window of its own, like a title's details page: it slides in from the right, goes back with the same swipe, and no longer sits on top of the home screen as a pop-up. It has its own header with a back button, conversation history and a new-chat button.
- The quick question from the search bar opens full screen too, instead of a small panel. Neither chat is glass any more: solid backgrounds in the style of the details page, which is also lighter on slower phones. Only the round button next to the search field keeps its glass.
- Every time you open the quick chat it starts clean. The previous question is already saved in the history of the full chat, and the "Full chat" button in the header continues the current conversation there.
- Choosing a title to attach is now a proper sheet: a search field in the style of the app, filter chips by type, and rows with the cover, the title and "type · year · status".

### Fixed

- The "+" attach menu was drawn on a baked background and did not look like glass or like the rest of the app; it is now a plain solid menu.
- An attached title showed up in the sent message as bare text in square brackets. It now appears as a chip with an icon, also in conversations restored from the history.
- Once a title was attached, the text you typed no longer fitted into the input field. The text now takes the whole width of the field, with the chips above it and the buttons below.

## v3.7.7-Alpha — December 5, 2026

App version: `v3.7.7-Alpha`. Android version code: `377`.

### New

- Admin access for testing. A new "Admin access" row in the Developer section asks for a PIN on a numeric keypad of its own (the system keyboard never opens). When the server accepts it, this device alone gets an unlimited plan for 90 days: the AI agent shows "Unlimited", the monthly question quota and the ten-questions-in-ten-minutes pause no longer apply. The row also shows how long the access lasts and lets you remove it.
- The server checks the PIN, not the app, and guards it against guessing: five wrong tries lock the device for 15 minutes, and sixty wrong tries across all devices lock new devices for an hour (devices that already had admin access are not affected). The PIN itself lives only on the server, as a hash.

### Changed

- The AI agent answers in the language of the question, and picks and orders the title cards itself: a request for "Мастер и Маргарита" shows Bulgakov's novel first.

## v3.7.6-Alpha — December 3, 2026

App version: `v3.7.6-Alpha`. Android version code: `376`.

### Fixed

- The player no longer dies when you generate or translate subtitles. In the 3.7.4 and 3.7.5 builds the first generation killed the app process the moment speech recognition reported progress (and, a minute later, when the translator ran), which looked like the player closing and the episode list coming back. Both release-only crashes are fixed.

### New

- Subtitles show up almost at once. Speech recognition now starts with a short stretch right where you are watching (8 seconds), then 12, 20, 30 and 45, and settles into the usual minute-long batches once it is ahead of playback. The beginning of the episode is filled in afterwards. Every next batch is taken from the place you are watching at that moment and is at least one and a half times as long as the previous one took, so the recognition catches up with playback instead of trailing behind it.
- A "Generating subtitles…" pill with a spinning ring appears the moment you turn generation on, and stays on screen while the current place is not recognized yet, so it is clear the subtitles are on. If recognition fails, the pill says so instead of staying silent.
- The app remembers how you watch each title. The next episode of the same title starts the same generated subtitles on its own: the same speech language and the same translation. Turning the subtitles off, or picking another subtitle track, stops it. It only happens when the speech model (and the language pack, for a translation) is already on the phone; nothing is downloaded behind your back.
- English is in the translation list. Whisper writes English natively, so it needs no language pack and works right away.

### Changed

- The selected subtitle row now carries a checkmark that draws itself in, in every list. Only one choice is selected at a time: switching from the original to a translation, or from one language to another, stops the previous generation instead of running both.
- The language download ring is smoother: progress arrives five times a second and the ring glides between the values, instead of jumping with a spring on every update.

## v3.7.5-Alpha — December 3, 2026

App version: `v3.7.5-Alpha`. Android version code: `375`.

### Fixed

- Downloaded speech and translation models no longer ask to be downloaded again. A model you have once is kept for good: a new version of the app, a re-published language pack on our server or an older model file from a previous release no longer throws it away.
- A model download that finished but was interrupted before the file check (the app was closed or killed at that moment) now completes on the next try instead of failing for good.

## v3.7.4-Alpha — December 3, 2026

App version: `v3.7.4-Alpha`. Android version code: `374`.
Includes the changes of 3.7.3, which was never released as a build of its own.

### New

- Subtitle translation on the phone. Pick a language in the subtitle menu and the app downloads a small translation pack once, then translates the speech of any episode without a network: Whisper turns the audio into English sentences and an on-device translator renders them in your language. 55 languages are available; Korean, Tamil and Georgian are still marked "soon".
- Each language plate shows the state of its pack: a download icon that turns into a progress ring while it loads, and "soon" for languages that have no pack yet. Packs are shared between related languages, so the second one is ready instantly.
- Developer settings: "Alpha update channel". When it is on, Alpha builds arrive as updates like any other version, and the app checks again the moment you flip the switch. Off by default.

### Changed

- Packs come from our own storage and nothing about your video or subtitles leaves the phone: recognition and translation both run locally.

## v3.7.3-Beta — December 2, 2026

App version: `v3.7.3-Beta`. Android version code: `373`.

### New

- While an episode looks for a stream, the capsule at the top shows short messages that change every two seconds ("Browsing the catalogs...", "Warming up the player...") with the dots of the ellipsis bouncing in a wave. It folds back into the camera as soon as the stream is found.

### Fixed

- The episode list now scrolls under the status bar. Before, it was cut off along the strip the status bar sits on, which left a hard edge.

## v3.7.2-Beta — December 1, 2026

App version: `v3.7.2-Beta`. Android version code: `372`.
Everything since 3.6.6-Stable, including the 3.6.7 to 3.7.1 Alpha builds.

### New notifications

- Short messages and sync progress now appear as animated capsules instead of system toasts. They come out of the camera line, open below the status bar so its icons stay visible, and go back into the camera.
- While new episode cards are at the top of the home screen, the capsules appear at the bottom so they do not cover them.
- System messages are still used when the app is not on screen, for example while the video player is open.
- The old "Sync" pill at the top of the home screen is gone.

### Collection and episodes

- Hold a card or an episode, slide your finger onto an action and release to run it. You can also tap the buttons after the menu opens.
- Select several episodes to mark them watched or unwatched, or to rate them together.
- After you confirm a deletion, the card folds into the trash button and the list closes the gap.
- Digits roll when ratings, statistics and progress counters change.
- A dot on an anime cover marks a new episode notification.

### Search and the Vetro catalog

- Titles found in the Vetro catalog are labelled "Vetro" and shown once instead of twice.
- Their results show the episode count, rating, genres, description and studio, and the catalog fills these in when another database lacks them.
- A title you have already saved is recognised by any of its ids, so it is not offered again.
- Announced seasons are marked as announcements in search and in Details instead of "N/A" and a placeholder season.
- A title that is not linked to any database and cannot be found by name now offers "Pick title" in Details.

### Secret folder

- A padlock replaces the sliding bolt.
- The fingerprint prompt opens as soon as the folder does. When your finger is read, the lock squeezes, lights up and opens.

### Fixed

- An episode you already finished in the app is not announced again.
- Opening a title from a notification, or leaving the player through it, marks the notification as read, so the same push does not come back.
- The new episode push says what came out instead of "marked in your collection".
- Notification cards show the cover even when it loads late.
- No "you haven't watched it in a while" reminder when nothing follows the last watched episode.
- Manga details say "Read" and show reading statuses.
- Adding a title no longer replays the add animation every time you return from picture-in-picture.

### Downloads

- `app-release.apk` is the universal build (arm64-v8a and armeabi-v7a). The in-app updater takes this one.
- `vetro-arm64-v8a.apk` is for 64-bit ARM phones and `vetro-armeabi-v7a.apk` for 32-bit ones.

## v3.6.6-Stable — November 26, 2026

App version: `v3.6.6-Stable`. Android version code: `366`.
A hotfix on top of 3.6.5-Stable.

### Fixed

- Opening a bookshelf: each book now lands exactly on its cover and appears as a whole, with the cover and the page edge together.

### Under the hood

- A disk cache for streaming playback is wired into the player but switched off until it is checked against real sources, so playback behaves as before.
- Added a device check for video enhancement support through Google Play services. There is no enhancement feature yet.

### Downloads

- `app-release.apk` is the universal build (arm64-v8a and armeabi-v7a). The in-app updater takes this one.
- `vetro-arm64-v8a.apk` is for 64-bit ARM phones and `vetro-armeabi-v7a.apk` for 32-bit ones.

## v3.6.5-Stable — November 26, 2026

App version: `v3.6.5-Stable`. Android version code: `365`.
Changes since 3.6.4-Beta. This release is about fixes and performance, following a deep review of the whole app.

### Downloads

- `app-release.apk` is the universal build (arm64-v8a and armeabi-v7a). The in-app updater takes this one.
- `vetro-arm64-v8a.apk` is for 64-bit ARM phones and `vetro-armeabi-v7a.apk` for 32-bit ones. On-device subtitles, manga translation and torrent audiobook sources need arm64, as before.
- x86 and x86_64 libraries are no longer shipped: their partial set made x86_64 devices with ARM translation crash.

### Privacy and data safety

- "Share" no longer attaches the whole collection database; it sends the link only.
- Covers from private servers whose address carries access parameters (Audiobookshelf, Subsonic) are no longer synced or contributed.
- Deleting a title is now sent to the cloud, so a sync no longer brings it back, and its update alerts go with it.
- The edit form no longer loses data: the IMDb id survives, a new form does not inherit the previous cover, typed text survives a screen rebuild, and an abandoned comment draft does not come back.
- Saving a playback source no longer wipes installed add-ons.

### Crashes and stability

- Fixed calls that crashed on Android 8 to 13.
- Playback no longer hangs when a provider dies without answering.
- Cancelled work is no longer reported as a failure, and cleanup runs when work is cancelled.
- Downloaded episodes are no longer truncated, and TS to MP4 conversion and audiobook playback errors are handled correctly.
- Offline book index, cover import and chapter recovery are safer: a failed update keeps the old index, large files are read with a limit, and restarts do not race.
- Fixed duplicate-key crashes and false "already added" results in search.

### Manga extensions

- Mihon extensions install and load again in release builds (checked with MangaDex).
- The built-in MangaDex search no longer fails when a title has no external links.
- The chapters header shows the source name instead of its internal id.

### Foldables and wide screens

- The collection is shown in two columns from 600 dp.
- Sign-in, the edit form, the calendar and author shelves keep a comfortable width.
- The expanded audiobook player and the open search bar survive folding, unfolding and theme changes.

### Interface

- "Share" and "comment" are on the title page only, not on the chapters and episodes page.
- The extensions sheet is no longer covered by the page buttons.
- Back closes the card menu instead of leaving the app, and a double Back no longer leaves an empty screen.
- The empty collection text is no longer hidden behind the dock.
- Sort, filters, favourites order, quality selection, notifications and the share card got a series of smaller fixes.

### Accessibility

- Switches, range sliders and rating work with TalkBack, and the card menu buttons are labelled.
- A setting applies on a completed tap, not on touch.

### Performance

- A new baseline profile: the app starts faster and the first swipes are smoother.
- Less work on the main thread: downloaded episode checks, file reads and animations that ran while idle.
- Tighter code shrinking rules and removed dead code and resources.

## v3.6.4-Beta — November 25, 2026

App version: `v3.6.4-Beta`. Android version code: `364`.
Changes since 3.6.0-Beta. This build rolls up the Alphas 3.6.1 to 3.6.3 (the in-app updater ignores Alpha tags, so this is the first update that carries them) and adds the new sign-in screen.

### New sign-in screen

- The background is the app gradient that now flows slowly and shimmers. The title "VETRO COLLECTION" is set in a heavy two-line face (Russo One, SIL OFL), midnight ink on the light theme and burnt orange on the dark one.
- The mascot sits on the title with its legs hanging, whistles and looks around. While you type your password it covers its eyes, and now and then peeks.
- Three buttons at the bottom: Google, GitHub and email, plus "Continue as Guest". Email opens the fields in place, with "Forgot password?" and a way back to the other options.

### Fingerprint offer after sign-in

- After signing in to an account the app offers to open by fingerprint or face, with the mascot showing a thumb with a fingerprint. It appears only if the phone has biometrics set up and the app lock is off. Guests and people already signed in are not asked.
- "Add fingerprint sign-in" opens the system prompt; on success the button turns into a check mark and the home screen opens through a lens transition. "Not now" goes straight to the home screen. The lock can be turned on or off later in Settings.

### Details from search

- Tapping a result in search opens a title page with the poster, name, chips, genres and description taken from the search result. There is no Watch, Download or timers there: first add the title, then work with it. Audiobook results behave as before.
- The "+ Add" pill glints now and then; on tap the plus slides to the centre and spins while the title is being saved, then turns into a check mark.
- Right after the check a NameDrop-style effect plays: the screen is pulled up and blurred, a lens wave runs down from the top, and under its cover the page is replaced by the usual title page. A mini notification says that the title was added to your collection. A title that is already in the collection opens the usual page at once.
- The lens is a shader and runs on Android 13 and newer. On Android 12 it is a simple pull with blur, and on older versions a plain pull. The same applies to the transition after the fingerprint offer.

### New bookshelves

- The audiobook shelves are redrawn. Books are thin boxes: the cover and the spine are separate planes drawn with true perspective, with a hinge, a page edge and a contact shadow.
- A shelf with up to 3 books shows them thin and slightly turned. A shelf with more shows every book spine out, standing on the shelf line, and a row that does not fit scrolls sideways.
- Opening a shelf turns the books to nearly flat and flies them one after another into their places in a two-column grid; closing flies them back.
- The old shelves are gone, and there is no switch.

## v3.6.3-Alpha — November 25, 2026

App version: `v3.6.3-Alpha`. Android version code: `363`.
Changes since 3.6.2-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.
Only the "New bookshelves" experiment (Settings, For developers, off by default) changed.

### New bookshelves (experimental)

- Books are now real boxes: the cover and the spine are separate planes drawn with true perspective, so the edges meet at any angle. A shelf with up to 3 books shows them thin and turned; a shelf with more shows every book spine out, standing exactly on the shelf line (before, the spines grew about 8% and stuck out below it).
- Opening a shelf of any size now turns the books from their pose (turned, or spine out) to nearly flat and flies them one after another into their places in the grid; closing flies them back. The strip of spines on the opened page is gone, the books themselves do that job.
- Fixed the jump at the end of the flight. The landing place used to be measured while the grid cards were still shifted down by 24 dp, and the return place while the list was shifted by 12 dp, so the books landed off the final spot and snapped. The spring no longer stops about 1% short of its target (the last pixels used to be added in one frame) and has critical damping, so there is no bounce.
- The flying book and the cover in the grid look identical: the title on a cover without a picture, the hinge, the corners and the shadow are all sized from the cover width and drawn by the same code, and the handoff is a short fade after the books stop, not a swap in one frame.
- Captions under the books in the grid appear only when their book has landed, so a landing book no longer covers them. When closing, the list, the author card and the bottom bar come back from 65% of the way, not after the books stop. Books are clipped to the author card while they come back to the shelf.
- With the switch off the shelves are exactly as in 3.6.0-Beta.

## v3.6.2-Alpha — November 24, 2026

App version: `v3.6.2-Alpha`. Android version code: `362`.
Changes since 3.6.1-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.
Only the "New bookshelves" experiment (Settings, For developers, off by default) changed.

### New bookshelves (experimental)

- Fixed a shelf with 3 books: the shadow under each book stretched its column to most of the shelf width, so the first book sat in the middle and pushed the others out of the card. Each book now takes only its own width.
- The tilt of the thin books is now drawn with real perspective (the right edge is a little closer to you), as in the reference; before, only the narrowing was applied.
- A shelf with up to 3 books opens the way it did before: the three covers fly from the card into the shelf page. Only a full shelf (more than 3 books) opens with the strip of spines rising to the top.
- The strip of spines now grows out of the shelf card smoothly: it fades in from nothing while the shelf on the card fades out, instead of popping in on the first frame.

## v3.6.1-Alpha — November 24, 2026

App version: `v3.6.1-Alpha`. Android version code: `361`.
Changes since 3.6.0-Beta. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.
Both features below are experiments: each has its own switch in Settings, For developers, and both are off by default, so nothing changes until you turn them on.

### Details from search (experimental)

- With the "Details from search" switch on, tapping a result in search opens a title page with the poster, name, chips, genres and description taken from the search result. There is no Watch, Download or timers there: first add the title, then work with it. Audiobook results still behave as before.
- The "+ Add" pill is alive: it glints now and then; on tap the label disappears, the plus slides to the centre and spins while the title is being saved, then slows down and turns into a check mark.
- Right after the check an iOS NameDrop-style effect plays: the screen is pulled up and blurred, a lens wave runs down from the top, and under its cover the page is replaced by the usual title page with Watch, Download, the bell and the rest. Then a mini notification says that the title was added to your collection.
- The effect is a shader and runs on Android 13 and newer. On Android 12 it is a simple pull with blur, and on older versions a plain pull. A title that is already in the collection opens the usual title page at once, with no animation.

### New bookshelves (experimental)

- With the "New bookshelves" switch on, the audiobook shelves are redrawn. Books become thin and strict instead of the old chunky low-poly ones: a slice of the cover for the spine, a hinge, a page edge and a contact shadow.
- A shelf with up to 3 books shows them thin and slightly turned, in real perspective. A shelf with more than 3 books becomes a real shelf: every book stands spine out, the cover shows through the shade, the title runs along the spine, and a row that does not fit scrolls sideways.
- Inside an opened shelf the books lie almost flat in a two-column grid. A strip of spines on top flies in from the shelf card; tapping a spine highlights the book and scrolls the grid to it.
- With the switch off the shelves are exactly as in 3.6.0-Beta.

## v3.6.0-Beta — November 22, 2026

App version: `v3.6.0-Beta`. Android version code: `360`.
Changes since 3.4.9-Stable. This build rolls up every Alpha from 3.5.0 to 3.5.9 (the in-app updater ignores Alpha tags, so this is the first update that carries them) and adds the share-card and title-page polish made after 3.5.9.

### Audiobooks: the Vetro book catalogue

- A new first source for audiobooks: a catalogue of about 176,000 books. It keeps a search index on the phone, so lookups work offline and instantly, and asks the server only when the local index is not enough. The index is refreshed to version 3.
- The book page and the library show the catalogue details: description, genres, series, the original title and the rating. Covers come from the same catalogue (about 1,000 new ones). If the index cannot be refreshed, the reason is written to the log instead of being swallowed.
- The app proves to the catalogue server that it is the real Vetro (Android Key Attestation, no Google services needed) and gets an install token for 30 days. Phones without hardware attestation, and builds the server does not know, keep working with the sources used before. The token goes only to the catalogue host, and tokens are refused for devices whose attestation certificates Google has revoked.

### Search, catalogue linking and recommendations

- Search by direction asks the Vetro catalogue first: Anime looks only in the anime database, TV Series in series and films (each result keeps its own type), so an anime query no longer returns books or series. A film found under the TV Series tab is labelled as a film. Manga and Books work as before.
- First start of this version: a short screen with the mascot links the titles of your collection to the Vetro catalogue, first by the ids they already have (AniList, MAL, Shikimori, TMDB, IMDb), then by name, and downloads a cover where a title lacks one. If the network is down nothing is marked and it tries again next launch; after 30 seconds you can continue in the background. Titles are linked once; new ones are linked quietly when recommendations refresh.
- Recommendations use the same algorithm, but candidates are also checked against the catalogue: a title that is already in your collection under other ids or another name is no longer offered, and records of one title from different sources are merged by the catalogue id.

### Smart models and local AI

- Three small model packs now run on the phone: Identity (title matching across anime, films, series, manga and audiobooks), Catalog (file-name parsing for audiobook folders, person names, title language, genre aliases) and Experience (genre associations and a ranker that learns from your own ratings and picks). They start in observation mode and change nothing until you turn an effect on.
- Settings has a Smart models section with one switch per model: title matching, files and genres, taste recommendations. All are off until you turn them on, and each switch also enables what that model can change (search order, genre aliases, recommendation order). Together they are one "Local AI" row with a single switch; the developer section has one "Local AI" row with the "previous version" switches and the observation counters.
- "Files and genres" also recognises the stock picture some sources serve instead of a cover (Shikimori's "404 not found" girl): it is no longer saved as a cover, and covers already in your collection are checked once and replaced from the Vetro catalogue or removed so the usual cover search takes over. Nothing changes if the catalogue cannot be reached.
- "Help improve Vetro" is off by default and asks for your consent before it turns on. Once a day it can send anonymous numbers about how the models work, plus the public facts of books that other sites returned but the catalogue lacks. Search queries and your collection are never sent, and "Show the exact text of the next upload" lives in the option's details. It exists only in builds signed by the developer.

### Player and notifications

- "Not dubbed yet" screen: when an anime source stays silent twice in a row and the episode has fewer than 4 dubbing studios and came out at most 2 days ago, the player shows the mascot with "Looks like the studios haven't dubbed this episode yet" and three buttons: Exit, Settings and retry.
- New switch Availability threshold (off by default): a new episode with fewer than 4 dubbing studios and at most 2 days since release gives no notification and no card until either condition stops holding. The audit repeats every 6 hours.
- A bell button on the title screen switches notifications of that title off and on: no push, no Home card, no notification-centre entry, no waiting for dubbing; the release calendar still shows it. The setting stays on the phone, series keep counting episodes so nothing floods in later, and the words "Notifications on / off" are only for screen readers.
- Quiet reminders: a gentle notification when you left a title for 3 weeks or more after at least 2 episodes or chapters and there is still something released to continue. Completed and Dropped titles, titles with the bell off and titles in the secret folder are skipped. It has its own low-priority channel, comes at most once in 3 days between 10:00 and 21:00, never about the same title within 45 days and at most twice for one pause. Tapping it opens the title; there is a switch in Settings.

### Settings

- Press and hold any setting, including the developer section and the smart models, to read what it does in a bottom sheet with a grey "Back" button and an orange "Turn on" / "Turn off" / "Open" button. Rows without a written description get one built from their title and subtitle.
- Coming from the player's "Settings" button scrolls to the option and flashes it; the first time, a pointer also shows how to hold a row.

### Text fields and mini notifications

- Every text field got a new feel: each letter drops in with a bounce, deleted letters float away, the caret glides and stretches with its speed, the label rises above the text and the frame thickens on focus. With "Remove animations" on, the letters simply appear. The drop is about a quarter gentler than in the first Alpha.
- Mini notifications (experimental, Settings, For developers): short messages and sync progress appear as a compact pill at the bottom that grows and shrinks like Dynamic Island, centred and above the floating dock, instead of toasts. It can unfold into a card with a title, a tag and a subtitle for sync, switching the source, list sync, saving and sign-in errors, and it replaces the old "Sync" pill at the top.

### Share card: "Now watching"

- A share bubble next to the "⋯" menu on a title opens a preview of a frosted-glass post frame you can send to friends: the logo, your nickname and the type, the cover with progress and your rating, a 10-segment progress bar, the current episode or chapter, a short text and a footer, on a soft backdrop that takes its colours from the cover. It follows the app theme and language and has "Save PNG" (Pictures/Vetro) and "Share".
- The text under the title is your own note, or the cleaned description of the title if there is none.
- The nickname is edited in its own sheet with the Letter Limit field (a ring, a counter, letters spilling out), so the keyboard never covers it, and it is remembered.
- Data level and the comment are round icon buttons with animated icons, like the notification bell: Full / Minimal data, and show / hide the comment.
- The preview is drawn live with springs. Switching Minimal / Full stretches the backdrop and the card smoothly with no empty space under the content: the episode line, the note and the genres grow and shrink, the text rises into place or settles away, and the rating and the progress percentage fade in. The saved picture is drawn by the same code.
- A comment of up to 52 characters (spaces and punctuation included) is drawn as a thought bubble above the card; turning it on or off stretches the backdrop and the bubble pops out of its tail like a small cloud.
- The comment is now saved per title. The title page shows it as a "My comment" section: tap it to edit, or use the trash button, confirm, and the section turns red and flies off the screen.

### Title page

- The description sits in a rounded card with a "Show more" button inside; the card grows with a spring.
- "Next episode in:" (when there is a schedule) and the "Where to watch" source icons are one block. The countdown switches to a compact form ("13h 36m 40s") instead of wrapping when the line is too narrow.

### Fixes

- Returning to Vetro from Recents no longer starts a full sync every time (the account session re-announced "signed in" on each token refresh).
- This build contains the model files of Title matching, Files and genres and Taste recommendations; an earlier Alpha shipped without them.

## v3.5.9-Alpha — November 22, 2026

App version: `v3.5.9-Alpha`. Android version code: `359`.
Changes since 3.5.8-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Share card: "Now watching"

- A new share bubble next to the "⋯" menu on a title opens a preview of a picture you can send to friends or post. It is drawn as a frosted-glass post frame: the logo, your nickname and the type of the title, the cover with the progress and your rating, a 10-segment progress bar, the current episode or chapter, a short text and a footer. A soft backdrop takes its colours from the cover.
- The card follows the app theme (light or dark) and the app language, not the system ones.
- The text under the title is your own note for the title; if there is none, it is the description of the title, cleaned of markup.
- The preview has a nickname field (remembered), a Full data / Minimal data switch, "Save PNG" (saved to Pictures/Vetro) and "Share".

### Card comment

- Another bubble next to Share (a speech bubble with a plus) adds a comment of up to 52 characters, spaces and punctuation included. It uses the Letter Limit field: a ring and a counter show what is left, and extra letters spill out under the field.
- The comment is drawn as a thought bubble above the card (light on dark theme, dark on light) and goes into the saved picture; the picture grows by the height of the bubble.

### Quiet reminders about unfinished titles

- A gentle notification when you left a title for 3 weeks or more after at least 2 episodes or chapters, and there is still something released to continue. Titles the app already shows as Completed or Dropped, titles with the bell switched off and titles in the secret folder are skipped.
- It has its own low-priority channel (no sound, no pop-up), comes at most once in 3 days between 10:00 and 21:00, never about the same title again within 45 days and at most twice for one pause. Tapping it opens the title. There is a switch in Settings.

### Mini notifications (experimental)

- The pill can now unfold into a card with a title, a tag and a subtitle for sync, switching the source, list sync, saving and sign-in errors (while the "Mini notifications" switch is on).

## v3.5.8-Alpha — November 21, 2026

App version: `v3.5.8-Alpha`. Android version code: `358`.
Changes since 3.5.7-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Mini notifications (experimental) fixed

- The pill is now centred: the icon and the text used to stick to its top edge and poke out of it.
- It sits higher, above the floating dock and the bottom buttons, instead of overlapping them.
- Copying a title in the edit screen now shows the pill ("Copied!") instead of the system toast.
- Sync progress now appears as the pill ("Syncing…", then "Synced") on the Home screen and replaces the old "Sync" pill at the top, while the "Mini notifications" switch in Settings, For developers is on.

## v3.5.7-Alpha — November 20, 2026

App version: `v3.5.7-Alpha`. Android version code: `357`.
Changes since 3.5.6-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Settings: hold for details works everywhere

- Holding a row in Settings now opens its details on every item, including the developer section and the smart models. Rows that had no written description get one built from their title and subtitle; the main ones (local AI, data collection, each developer switch) have full explanations with a Turn on / Open button.
- "What will be sent" is no longer a separate row. The exact text of the next upload now sits inside the details of "Help improve Vetro" (hold the row, then "Show the exact text of the next upload").

### Local AI is one item

- The three local models (title matching, files and genres, taste recommendations) are now a single "Local AI" row with one switch that turns all three on or off. The details explain what each of the three does.
- In the developer section the five separate AI rows (TitleMatch observations, MicroML packs and three "previous version" switches) are replaced by one "Local AI" row: its subtitle shows the state of the models, and tapping it opens a window with the "previous version" switches and the observation counters.

### Small fixes

- The bell on the title screen no longer shows "Notifications on / off": the colour and the icon are enough. The words stay only for screen readers.
- The letters in the new text fields drop in about a quarter more gently: smaller offset, tilt and bounce.

## v3.5.6-Alpha — November 20, 2026

App version: `v3.5.6-Alpha`. Android version code: `356`.
Changes since 3.5.5-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Notifications can be turned off per title

- A new bell button on the title screen, next to the trailer, switches notifications of that title off and on. The bell swings when you switch it on and goes quiet, crossed out, when you switch it off.
- A title with notifications off gives no push about new episodes or chapters, no card on the Home stack, no entry in the notification centre, and does not wait for dubbing. The release calendar still shows it. The setting stays on your phone and does not touch cloud sync. For series the episode counter keeps counting, so nothing floods in when you turn notifications back on.

### Text fields

- Every text field in the app got a new feel: each letter drops in with a bounce, deleted letters float away, the caret glides and stretches with its speed, the label rises above the text, and the frame thickens on focus. With the system "Remove animations" setting on, the letters simply appear.

### Mini notifications (experimental)

- New switch in Settings, For developers: "Mini notifications" (off by default). When on, short messages and the sync progress appear as a compact pill at the bottom of the screen that grows and shrinks like Dynamic Island, instead of system toasts.

## v3.5.5-Alpha — November 18, 2026

App version: `v3.5.5-Alpha`. Android version code: `355`.
Changes since 3.5.4-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Fix: the smart models are in the build again

- v3.5.4-Alpha was built without the model files of Title matching, Files and genres, and Taste recommendations, so their switches in Settings did nothing. This build contains them again.

### Smart models: stock images instead of covers

- "Files and genres" now also recognises the stock picture some sources serve instead of a cover (Shikimori: a girl with a raised hand and "404 not found" on her shirt). Such a picture is no longer saved as a cover, and the ones already in your collection are checked once: a stock picture is replaced by the cover from the Vetro catalogue, or removed so the usual cover search takes over. If the catalogue cannot be reached, nothing is changed. It works only while the "Files and genres" switch is on.
- The model is tiny (10 KB) and learned from this one picture; other stock pictures are not recognised yet.

### Search

- A film found under the TV Series tab is now labelled as a film, not as a series.

## v3.5.4-Alpha — November 18, 2026

App version: `v3.5.4-Alpha`. Android version code: `354`.
Changes since 3.5.3-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Search: films and series from the Vetro catalogue

- Search by direction now asks the Vetro catalogue first: Anime looks only in the anime database, TV Series in series and films (each result keeps its own type), so an anime query no longer returns books or series. Manga and Books work as before.

### First start: your collection meets the catalogue

- On the first launch of this version a short screen with the mascot appears while the app links the titles of your collection to the Vetro catalogue: first by the ids they already have (AniList, MAL, Shikimori, TMDB, IMDb), then by name. Where the catalogue has a cover that a title lacks, it is downloaded. If the network is down, nothing is marked and the screen simply tries again next launch. After 30 seconds you can continue in the background.
- Titles are linked once and stay linked; new ones are linked quietly when recommendations are refreshed.

### Recommendations

- The algorithm is the same, but candidates are now also checked against the catalogue: a title that is already in your collection under different ids or another name is no longer offered. Records of one title from different sources are merged by the catalogue id.

## v3.5.3-Alpha — November 16, 2026

App version: `v3.5.3-Alpha`. Android version code: `353`.
Changes since 3.5.2-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Player: "not dubbed yet" screen

- When an anime source stays silent twice in a row (the second "Source no longer responds"), the player first checks the episode. If it has fewer than 4 dubbing studios and came out no more than 2 days ago, you now see the mascot with "Looks like the studios haven't dubbed this episode yet" instead of the same error again.
- The screen has three buttons: a grey "Exit" capsule (opens the title), an orange "Settings" capsule (opens Settings on the new Availability threshold option) and a translucent retry bubble.

### Settings: Availability threshold

- A new switch, off by default. When it is on, every time a tracked title gets a new episode the app runs a quick audit: how many dubbing studios offer it and how long ago it came out. With fewer than 4 studios and at most 2 days since release there is no notification (and no card in the app). As soon as either condition stops holding, the notification arrives. While an episode waits, the audit repeats every 6 hours.

### Settings: explanations

- Press and hold a setting to read what it does, in a bottom sheet with a grey "Back" button and an orange button that replaces the control: "Turn on" / "Turn off" for switches, "Open" for everything else. Available for the main settings; the Smart models switches and the Developer section do not have descriptions yet.
- When you come from the player's "Settings" button, the page scrolls to the option and flashes it softly. The first time only, a pointer also shows how to hold a row, the description opens, and a hint explains the gesture.

## v3.5.2-Alpha — November 15, 2026

App version: `v3.5.2-Alpha`. Android version code: `352`.
Changes since 3.5.1-Alpha. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Settings: Smart models

- A new section in Settings (no longer inside Developer) with one switch for each on-device model: title matching, files and genres, taste recommendations. All three are off until you turn them on; each switch also turns on everything that model can change (search order, genre aliases, recommendation order).
- "Help improve Vetro" is off by default and asks for your consent in a dialog with OK and Cancel before it turns on. When it is on, once a day the app sends anonymous numbers about how the models work, and the public facts (title, authors, narrators, cover link) of books that other book sites returned in a search but the catalogue does not have, so the catalogue can grow. What you type in a search and what is in your collection is never sent. "What will be sent" shows the exact text of the next upload.
- The option exists only in builds signed by the developer.

## v3.5.1-Alpha — November 14, 2026

App version: `v3.5.1-Alpha`. Android version code: `351`.
Changes since 3.5.0-Alpha (v3.5.0 shipped without the on-device models by mistake). This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### On-device models (MicroML)

- Three small model packs now ship inside the app and run on the phone: Identity (title matching across anime, films, series, manga and audiobooks), Catalog (file-name parsing for audiobook folders, person names, title language, genre aliases) and Experience (genre associations and a ranker that learns from your own ratings and picks).
- They start in observation mode: the app compares what a model would do with what it does today and changes nothing. Settings → Developer has a switch and a rollback for each pack; the effects you can turn on are search order, exact genre aliases and recommendation ranking.
- Nothing is sent anywhere. The optional, off-by-default contribution to model training exists only in builds that have a collector address configured, and this build has none.

### Catalogue

- The catalogue grew: more descriptions, genres, series and covers (about 1,000 new covers), and the on-phone search index is refreshed to version 3.
- Install tokens are refused for devices whose attestation certificates Google has revoked.

## v3.5.0-Alpha — November 14, 2026

App version: `v3.5.0-Alpha`. Android version code: `350`.
Changes since 3.4.9. This is a pre-release: the in-app updater ignores Alpha tags, install it by hand.

### Audiobooks: the book catalogue

- A new first source for audiobooks: a catalogue of about 176,000 books. It keeps a search index on the phone, so lookups work offline and instantly, and asks the server only when the local index is not enough.
- The book page and the library show the catalogue details: description, genres, series, the original title and the rating. Covers come from the same catalogue.
- If the index cannot be refreshed, the reason is written to the log instead of being swallowed.

### Catalogue access

- The app now proves to the catalogue server that it is the real Vetro (Android Key Attestation, no Google services needed) and gets an install token for 30 days. Phones without hardware attestation, and builds the server does not know, keep working with the sources used before; nothing is lost.
- The token is sent only to the catalogue host, never to other sites.

## v3.4.9-Stable — November 7, 2026

App version: `v3.4.9-Stable`. Android version code: `349`.
Changes since 3.4.8.

### Manga: Mihon extensions inside Vetro

- The "Mihon extensions" button no longer sends you to GitHub. It opens a sheet with the Keiyoushi catalogue: one button installs the recommended sources for your app language (13 Russian or 9 English general catalogues), the rest of the catalogue is searchable, and installed extensions can be updated or removed. NSFW extensions are filtered out.
- Nothing is installed on the system. An extension is downloaded into the app's own storage, checked (package name, extension library 1.6 and the Keiyoushi signing certificate), made read-only and loaded by Vetro. Its sources are searched together with the built-in ones, and the source picker searches again right after an install.
- An extension that turns out to be incompatible fails its own search instead of closing the app.
- Remanga works again: it moved to its v2 API after v1 started answering 404, so it had silently disappeared from catalogue search and from the reader's source picker. Chapter dates are read correctly again.
- The built-in InkStory source is removed: the site no longer has a stable API. InkStory is still available as a Mihon extension.

### Audiobooks: books as 3D models

- Books on the shelves and on the home screen are drawn as small 3D models: a real binding with light, spine and page edges, the cover laid on the front board, and the back cover tinted from the cover's own colour. Books without a cover get a placeholder with the title.
- The edge of the model is smooth instead of stair-stepped, and the large books on the shelf use a sharper texture than the small ones on the home screen.
- A book added from a folder on your device now opens the same details page as any other book: facts, description and cover from the library record, chapters and their lengths from the files.
- The dark rim around the mini player capsule is gone.

### Release calendar: a week view

- Tap a day to fold the month into that day's week; the freed space fills with the same release cards as on the home screen. A Month/Week switch appears with it, arrows page by week, and the handle under the week pulls the month back open.

### Your collection

- A title you add without any progress now reads as **Not Started** instead of Completed. Titles that were already in your collection keep their status, and a status you set yourself always wins.
- Cover cards on the home screen get a light haze and dark text in the light theme instead of the dark shading meant for the dark theme.
- Empty screens have a small animated mascot: on the first run, in an empty folder or search, in notifications, the release calendar, the secret folder, books and manga. It holds still when the system asks for reduced motion.
- Search by frame is redrawn in the app's own style: a warm gradient, a frame zone with an orange "Choose a frame" button, and mascot scenes while it loads or when it fails.

### Fixes

- Returning to Vetro from Recents no longer flashes the update sheet for a moment.
- The new navigation and the swipe-back animation are now the only option; their developer switches are gone.

### Under the hood

- Kotlin 2.4, OkHttp 5, kotlinx-serialization 1.11 and kotlinx-coroutines 1.11, the versions Mihon extensions are built against.

## v3.4.8-Beta — November 3, 2026

App version: `v3.4.8-Beta`. Android version code: `348`.
Changes since 3.4.7.

### Audiobooks: a live mini player

- The mini player is now a small capsule, two cells wide and one tall on the widget grid: cover, a wave and play/pause. It sits above the dock only while a dock is on screen. To close it, flick it off the bottom edge of the screen, like the YouTube mini player.
- The wave is alive: it follows the sound of the book itself. The microphone is not used and no permission is asked. The loudness (RMS and peak) of the audio that the player sends to the output is measured about every 20 ms, joined into a smooth curve, and the seven bars read that curve 35 ms apart, so the picture runs together with the narrator's voice. Bars rise in about 12 ms and fall in about 90 ms, the same on 60 and 120 Hz screens, and they settle when you pause.
- The wave keeps time between the player's position reports, which arrive about once a second, so it no longer freezes and jumps.

### Audiobooks: playback that recovers

- If the sound disappears because the output died (a Bluetooth hiccup, for example), the player now notices after 2.5 seconds without audio and recreates the output where it left off. The output buffer grew from 0.5 to 2 seconds, so short stalls no longer empty it.
- A streamed book that goes silent without an error is reopened: after 12 seconds of buffering (5 seconds when it claims to be ready) the player steps 3 seconds back and asks the source again. Torrent sources re-request the missing pieces every 3 seconds, and a silent peer is dropped after 10 seconds instead of 50.

### Audiobooks: the book page

- The book page has the same "..." menu as a title page: mark as listened, change the cover, edit author and narrator, "wrong source".
- Author and narrator can be edited, with a swap button. The names are saved to the work, so the book moves to the right shelf, and they are remembered when you reopen the book at its source.
- The cover picker offers matches by title, other works by the same author, results for your own query and a picture from the gallery.
- With your own AI key connected, a Russian title and author are translated into the English title and Latin names for the cover search, and the AI picks the right work among the author's works. Nothing is sent without a key.

### A new startup animation

- "Vetro" collapses into the app's mark: the right leg of the V closes like scissors, the letters e, t and r are pulled into the o, and the o flies to its place on an arc and fills with colour with a glow and ripples. It plays in full on the first launch after you install or update, and about twice as fast on every launch after that.
- The old animation is still there: Settings → developer options → "Legacy startup splash" (takes effect on the next launch).

### Video player

- "Retry" after the connection was lost now really retries. Before, sources that had failed stayed marked as dead until you reopened the episode, so Retry showed the same message again. Now Retry clears those marks, searches again without excluding anything, and reloads the current link if nothing else is found. When the internet comes back while the message is on screen, the retry starts by itself.
- Fill-to-screen is kept when the player switches to another source.
- Switching sources on a stall is calmer: the watchdog waits 20 seconds at the start of a source and 12 seconds during playback, does nothing while the phone is offline, and a switch it makes no longer removes the source from the dub list (it only leaves the fallback pool for that episode).

### Title page

- Hold an episode or a season to lift it with round glass buttons: rate, not watched, watched. Season actions apply to every episode in it. The old hold-and-drag rating gesture is gone.
- The audio button in the player opens its sheet even when there is one track or none.

### Statistics

- The three-card deck is replaced with ordinary tiles, like the insights below them. Tap a tile to flip it to a back with the description of the metric and the AI comment. Charts, bars, the heatmap and rings grow in when the tile first comes into view.

### Under the hood

- A small on-device model for matching titles across catalogues ships in the app. For now it runs in the background in a shadow mode and does not change search or enrichment results.

### Roadmap

- **Vetro API.** We are planning an API of our own, so that the app asks one service for its data instead of many sites. It starts with books, then movies, anime, series and manga follow. Nothing changes in this build; sources you connect yourself keep working as they do now.

## v3.4.7-Beta — October 27, 2026

App version: `v3.4.7-Beta`. Android version code: `347`.
Changes since 3.4.6.

### Recommendations: rate with a swipe

- Swipe a recommendation card up to approve it (it turns green on the way) or down to reject it (it turns red). The verdict is saved as the card leaves the deck, an Undo button brings the last card back, and the ratings stay on the device.
- Your verdicts now shape the picks: genres of approved cards count for you, genres of rejected ones count against you (the effect fades over about a year), a title you have already judged never comes back, and a title whose picks keep getting rejected loses weight as a source of new ones.

### Movies and series in recommendations

- Recommendations now include movies and series, not only anime. The mix follows your collection: an anime-only library gets anime picks, a mixed one gets both, interleaved in the deck, and each card carries a small type label. Movies and series come from TMDB.
- Movies and series in your collection that have no TMDB id now get one automatically. The title is searched by name, year and type, and the match is checked: the name must match, the year may differ by at most one, and when two candidates fit equally (same-name remakes) nothing is guessed. Titles that do not match are not searched again for two weeks.
- Ranking was reworked: scores are normalized, every pick is weighed by how strongly it is tied to the titles you rated highly, and the deck is built so it is not six near-copies of one show. The random shuffle between sessions is much smaller, so the picks are steadier.
- Two more sources, Trakt and TasteDive, are built in but switched off until they are verified on real collections.

### Fewer repeats in recommendations

- Anime you already have are no longer offered under another name: sequels, later seasons, movies, spin-offs and other adaptations of the same story are filtered out through the AniList relations (for example, season 2 of a show whose first season is in your collection). On a test collection none of 40 anime picks was already covered by a franchise you own; before the change about a quarter were.
- Titles are also compared without the format, year or season marker, so "Hunter x Hunter (2011)" is recognised as "Hunter x Hunter".
- A network failure never empties the deck: if the relations cannot be loaded, the picks are shown unfiltered.

### Movies and series: the source is picked for you

- Opening a movie or an episode no longer asks you to choose from a list of torrent releases. The best-ranked source is used and you are asked only for the quality, the same as for anime. Downloads use the same flow.
- The list of sources and audio is still there when you want to change it, behind the quality button. It is now titled "Source and audio"; it used to say "Watch", even for downloads.

### Player

- Playback speed in the local player is now a ruler sheet like in the audiobook player, and the sheet stays open while you drag.

## v3.4.6-Stable — October 25, 2026

App version: `v3.4.6-Stable`. Android version code: `346`.
Changes since 3.4.5.

### New episodes, checked hourly

- Titles that are airing right now and your favorites get their own check every hour, separate from the full collection check that runs every few hours. A push about a new episode now arrives soon after it comes out, not at the next big pass.
- The hourly pass touches only those titles and keeps the "airing now" progress of all the others intact.

### Seasons, countdown and calendar

- A season that AniList has only announced is no longer shown as a real one. "The Apothecary Diaries" showed a fourth season that does not exist yet (it is "Season 3 Part 2", not released); because of it the title had no next-episode countdown and was missing from the release calendar. Both are back, and announced or cancelled entries stay out of the season list.
- The airing season is now picked as the last season that is actually airing, so one extra row after it can no longer hide the countdown.

### Audiobook covers and English titles

- More places to find a cover when the book site has none: the same book on other sites, Apple's audiobook catalogue (square covers up to 600×600), Open Library and Google Books. Covers are checked against the title (and the author when the alphabets allow it), so a wrong cover is better skipped than shown.
- Alternative English titles for Russian books: Wikidata, then Open Library, then your AI provider if one is connected. A Russian title is also searched under its English name in the catalogues and on English sites.
- Books in your library that have no cover look for one on their own; a book page without a cover does the same. "Refresh cover" now tries all of these sources.

### Faster polling of sources

- The search trick (sources in parallel, a hard limit each, the answer as soon as there is something to show) now applies to the other places that ask many sources at once.
- Playback: once a source returns a playable video, the others get a few more seconds instead of the full wait (up to 24 seconds for the slowest). Sources that were let go early are not marked as failed.
- "Find more" for seasons, manga search and audiobook search stop waiting for the slowest source after the first answers arrive.
- Cover search runs its branches in parallel and stops at the first working cover; found lists are cached for 15 minutes.

### Settings and fixes

- The "Collection Enrichment" item is gone from Settings. Background enrichment is always on (every 6 hours and when you add a title); the old switch no longer exists, and anyone who had switched it off gets it back on.
- The "Source is no longer responding" panel in the player now has rounded corners like the rest of the interface.
- The audio (dub) menu in the player scrolls again: it was swallowing swipes. While the menu is open, swipes no longer seek or change brightness underneath it.

## v3.4.5-Stable — October 24, 2026

App version: `v3.4.5-Stable`. Android version code: `345`.
Changes since 3.4.4.

### Secret folder

- A new folder to the left of Home. Swipe right on the Home page: the edge stretches like rubber and resists more the further you pull. Let go early and it springs back; pull almost to the far edge and it breaks free with a haptic click and opens full screen.
- The gesture adapts to where your finger starts. The barrier breaks at 85% of the distance your finger can still travel, and a start too close to the right edge does not trigger it at all, so a short accidental swipe cannot open the folder.
- Every opening starts with a bolt screen that asks for your fingerprint or face through Android's system prompt, the same as the app lock. Content is not even loaded until the bolt is open.
- After the bolt: the folder itself, in an orange-and-mono palette that differs from the main screen, or a short animated empty state when nothing has been added yet.
- Add a title from the "⋯" menu in Details (manga included); the same item returns it to the collection. Secret titles disappear from the main feed, statistics, the new-episode tray and push notifications.
- The folder closes with the Back gesture, the close button, a swipe left, or when the app goes to the background, and asks for biometrics again next time.

### Faster search

- Anime and manga sources are queried at the same time instead of one after another, each with a 5-second limit. Search time is now the time of the slowest source, not the sum of all of them, and one stuck source no longer holds up the results.
- Results appear as soon as the first source answers and fill in as the others arrive.
- Finished searches are cached for 10 minutes, so repeating or retyping a query answers instantly. Incomplete results (a source timed out) are not cached.
- The pause before a search starts is shorter (300 ms instead of 400 ms). The Russian "via the English title" fallback now runs its three requests in parallel.

### Redesigned settings panels

- Account settings, AI Connect and Collection Enrichment now use the same card layout as Additional sources: a header with "Done", rounded cards with a tinted icon tile, a title, a description and an accent status.
- Input fields are pill-shaped with a round icon tile and a raised eye button for showing the key or password. Secondary buttons are raised pills with an icon instead of bare text.
- Account settings is split into cards: cloud sync, sign-in methods with one card per provider, and the email password.
- "Get" in AI Connect now opens the OpenRouter key page instead of OpenAI's.

### Fixes and defaults

- Details: pulling the sheet down now stops at the bottom edge of the cover instead of exposing a black gap.
- Search: after adding a title and then deleting it from the collection, the result no longer keeps the "Added" button. The added state now follows the real collection, including titles hidden by the current filters.
- The favorites strip (formerly "Experimental grid") is now on by default. Turn it off in Developer Settings if you prefer the old layout.
- Bottom sheets: the thin light rim is brighter and wider, with a highlight on the top corners.

## v3.4.4-Stable — October 23, 2026

App version: `v3.4.4-Stable`. Android version code: `344`.
Changes since 3.4.3.

### Title ratings from episode scores

- Added a star button next to the watch status in Details. Choose **Auto rating** or **Manual rating**.
- **Auto rating** keeps the existing behavior and uses your title rating.
- **Manual rating** calculates the arithmetic mean of all rated episodes across seasons. Unrated episodes and removed scores of 0 are excluded. For example, scores of 8, 9 and 10 produce a title rating of 9.0.
- The calculated rating appears in Details and on the collection card, and is used when sorting by rating.
- Manual mode requires at least one rated episode. Otherwise, the app explains why it cannot be enabled.
- Changing an episode score updates the title rating. Removing the final episode score returns the title to Auto and displays a notice.
- While Manual mode is active, the title rating cannot be edited directly from its card. Edit the episode scores or switch back to Auto in Details.
- Switching back to Auto restores the original title rating; the episode average does not overwrite it.

### Watch start and finish dates

- Added a clock button next to the rating controls for automatic or manual watch dates.
- Auto records the start date when you first open the first episode. It records the finish date when you open the final episode, provided the total episode count is known and the title has finished airing.
- Opening the final episode marks the title as **Completed**. Reopening episodes does not overwrite saved dates.
- For ongoing titles or titles with an unknown episode count, the latest available episode is not treated as the final episode.
- Manual dates are selected in a calendar inside the bottom sheet. You can save a start date alone, add a finish date later, or remove the finish date.
- A finish date cannot be earlier than the start date. Saving a manual finish date also marks the title as Completed.
- Saved dates appear on the button in Details. Automatic and manual dates are stored separately, so you can switch between modes.
- The watch-date calendar is separate from the episode release calendar.

### Fingerprint and face app lock

- Added an optional app lock in Settings using Android's system biometric prompt.
- Fingerprint or face authentication is available according to your device's hardware and enrolled biometrics.
- When enabled, authentication is requested at launch and when returning from the background. Navigating between screens does not require repeated authentication.
- Direct entry into a player or reader is protected too: content stays behind the lock screen until authentication succeeds.
- Enabling or disabling the lock requires biometric confirmation. If biometrics are unavailable or not enrolled, the app explains what to do.
- App lock is off by default and applies only to the current device.

### Experimental favorites strip

- Added **Experimental grid** in Developer Settings, off by default.
- When enabled, favorite titles appear in a horizontal strip above the rest of the collection.
- The strip has a localized **Favorite** heading with a theme-appropriate text color and a title count.
- Cards use full-cover artwork and show their position, media type, title, available year and genre, and rating.
- Favorites are not duplicated in the regular list. The strip follows the current search, filters and sort order.
- Opening Details preserves the cover transition. Long-press actions remain available: toggle favorite, delete, edit and open Details.
- The action menu fits narrow portrait cards, keeping all four buttons within the screen.
- No empty section is shown when the current selection has no favorites. Turning the setting off restores the previous collection layout.

### Audio selection in the player

- Replaced the audio-selection wheel with a bottom sheet listing the available options.
- Open it from the player's audio button; the current selection is highlighted.
- The new selector is available in both the streaming player and the downloaded-episode player.

### Bottom sheets and frosted glass

- Watch status, rating mode and watch-date mode in Details now use the shared iOS-style bottom sheet.
- The manual watch-date calendar opens inside the same sheet.
- Restored the background recession effect when opening sheets in Extera back mode.
- Exposed margins continue the current page's edge colors, including cover artwork and backgrounds after scrolling, while preserving the scale animation.
- Margin rendering reuses the page background instead of recording the whole screen with its glass controls again.
- Fixed frosted glass on the top dock. Its live backdrop refreshes after the dock finishes appearing and after the card menu closes.
- Checked sheet margins in both light and dark themes.

### Season and volume animations

- Added a reveal animation for section rows, including the final season or volume at the bottom of the list.
- Opening the final section makes room for its first rows above the bottom dock.
- Removed competing row-movement animations and the reset to zero when reopening a section.
- Closing now plays the reverse animation. Rows remain in the list until it finishes, then disappear.
- Quickly reopening a section continues from its current animation position.
- Long sections render rows as needed. Tested with a 500-chapter volume, including access to its final chapter.

### Data and defaults

- Rating modes and watch dates are saved locally. Existing synchronization of individual episode scores is unchanged.
- Automatic dates do not replace manual dates, and episode averages do not overwrite the original title rating.
- App lock and the experimental grid are separate opt-in settings, both off by default.
