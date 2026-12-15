# Design guide

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md).

## Typography

- **Display, headlines, song titles, hero metrics:** Bundled `Pixelify` (`R.font.pixelify_regular`, `R.font.pixelify_bold`). Used for `displaySmall`, `headlineLarge`/`Medium`/`Small`, the player's dedicated song title row (`titleLarge`), partner names, and weekly recap hero counts/rank numbers.
- **Body, metadata, labels:** System sans-serif for high legibility at small sizes (`titleSmall`/`bodySmall` for artist/album, `labelSmall` for timestamps and coverage). Truncate single-line metadata with `TextOverflow.Ellipsis`; allow up to 2 lines for the player's dedicated song title.

## Colors & artwork lighting

- **Base palettes:** Blush/cream light (`#FFF8F6` background, `#A43D63` primary) and midnight-plum dark (`#21191F` background, `#F2ADC6` primary) in `Theme.kt`.
- **Global ambience:** `AlbumPalette` + `albumColorScheme` tint screen surfaces from the active track's cover while keeping contrast constrained.
- **Per-card lighting:** `ArtworkAccent` (`rememberArtworkAccent`) extracts each song/playlist card's own glow/tint/border accent off-thread with an `LruCache`, falling back to a neutral glass tone when unloaded or coverless—never inheriting the active player track's color.

## Spacing & scroll rhythm

- **Screen gutters:** `20–24.dp` horizontal padding; `12–20.dp` card padding; `6–12.dp` element spacing.
- **Scroll-reactive chrome:** `SearchScreen` uses a compact header that collapses on downward scroll and reveals on upward scroll. `PlayerScreen` overlays frosted controls at `Alignment.BottomCenter`, hiding after 5s idle or downward scroll and returning on upward scroll.

## Components & glass effects

- **Listening insights Home:** Now playing precedes full-width frosted seven-day cards: large Pixelify measured-minute counts, track/artist/album/activity totals, partner comparison bars, shared songs/artists, top recording artwork, daily activity and rankings. Missing partner observations and unmeasured time are stated explicitly. SDK observations remain available without Web login; the UI uses cached owner-scoped projections. Local/Web counts explain coverage without claiming complete Spotify history. [Earlier local SDK capture](Screenshots/sdk_statistics_local.png), [Google-only sharing](Screenshots/sdk_statistics_google.png). Music lists start on No Spotify with local recent/top filters.

- **Profile rate limit:** The existing message banner retains quota reason and Retry-After instead of asking for another login. [adb component capture](Screenshots/spotify_profile_limit.png).

- **Background contribution disclosure:** Settings explains public LRCLIB contributions and the Firebase quota ledger. [adb capture](Screenshots/lyrics_background_settings.png).

- **SDK-only player:** Show playback reconnect before Web login; floating lyrics remain available with platform permissions. [adb capture](Screenshots/sdk_only_player.png).
- **Word timing verification:** Live payload replay displays partial glyph fill and the word mode label. [adb capture](Screenshots/lyrics_word_audit.png), [recording audit](../Lyrics/word_sync_audit.md).

- **Frosted surfaces (`memoryFrost`):** Translucent white veil (`8%` dark / `60%` light), directional sheen, radial accent glow, and `1.dp` lit gradient border. Used on `MiniPlayer`, `PlayerScreen` controls, `WeeklyRecapPanel`, `SearchScreen` track cards, and `TogetherScreen` playlist cards.
- **Home cards:** Paired now-playing cards precede the insights section. Insights use the existing StatsCard/memoryFrost treatment, active album ambience, readable body text and Pixelify hero metrics. Cards stack vertically; compact widths or enlarged text stack summary details to avoid clipping. The sync card states the inexact six-hour Android schedule, saved-data availability, last update, active work, cooldown and manual refresh. Presentation unions source histories without changing their separate storage; statistics do not request history/Spotify metadata; visible covers use the shared cached artwork resolver.
- **Lyric fill:** Vivid album hue for completed glyphs; neutral unfilled text and a white shine at the boundary. Animate only supplied TTML/Lyricsfile/Enhanced LRC word timing; line-only lyrics highlight the entire verse at its timestamp. “Por palavra”/“Por verso” identifies the available precision. Use resumed VSync frames and 100 ms corrections.
- **Instrumental intervals:** Supplied word ends hold the fill through silence; supplied verse ends create `...` rows through gaps/outros. Missing ends use the next available source boundary, without guessed vocal cadence. [adb outro capture](Screenshots/player_instrumental_outro.png), [end-marker convention](https://mono-o-o.github.io/synced-plus/).
- **Source credits:** Unison lyrics include linked provider and submitter credits below the lyrics; the floating view retains both links, and exported cards/captions include names and URLs. [Provider contract](../Lyrics/lyrics_sources.md).
- **Rich timing review:** [Unison word timing and credits](Screenshots/unison_word_timing.png), [line-only fallback](Screenshots/lrclib_line_fallback.png).
- **Player controls:** Surface opacity is 78% dark / 84% light before the existing frost/sheens, preserving the glass border with readable labels over bright artwork.
- **Review captures (adb):** [Player accent/controls](Screenshots/player_accent_controls.png), [Home sync status](Screenshots/home_sync_status.png), [Separate partner cards](Screenshots/home_partner_cards.png).
- **Mini-player gestures:** Swipe left skips to next track; swipe right returns to previous track.
- **Player background & share export:** `ArtworkFrostBackground` renders the AGSL fluid shader + Gaussian blur (CPU frost fallback below API 33); `ArtworkFrostSnapshot` exports deterministic static frames for sharing.

- **Nossa Trilha:** Unified SDK/Web chips, optional disabled Web actions, frosted SDK content cards and a plain child-list header with Back. Artwork cards align text left and center it vertically; image-free cards center text without placeholder icons. Previous album colors remain until the next palette is ready. Track cards show cached album/duration with larger covers and two-line titles; the plain header distinguishes local history from loaded SDK items. Review captures are exported as frosted-library-local and frosted-insights-home/couple/common/large-text by the Android tests, alongside adb review captures.

- **Background statistics:** Settings uses a plain control row with an explicit switch and notification permission action. The native ongoing notification opens the app and offers Stop; its lifecycle/control and settings capture are covered by Android tests.

- **Song covers:** AlbumCover shares cached artwork in track cards, both now-playing cards and shared/top-song highlights and song/album ranking rows. Shapes/sizes remain 48/64/72/96dp as appropriate. Missing artwork uses the existing music-note fallback while resolving. A song change clears its old pixels immediately while retaining the prior ambient palette; image loads stop with the owning lifecycle. Settings disclosure and Nossa Trilha header stay plain.
