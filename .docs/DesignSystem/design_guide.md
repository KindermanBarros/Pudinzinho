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

- **Frosted surfaces (`memoryFrost`):** Translucent white veil (`8%` dark / `60%` light), directional sheen, radial accent glow, and `1.dp` lit gradient border. Used on `MiniPlayer`, `PlayerScreen` controls, `WeeklyRecapPanel`, `SearchScreen` track cards, and `TogetherScreen` playlist cards.
- **Home cards:** Separate full-width frosted cards for cross-phone sync status, recap period/coverage, and each partner's metrics/rankings. Partner cards stack vertically so titles and timestamps have room. Sync status includes the data disclosure, cached-failure notices, likes status and manual retry.
- **Lyric fill:** Vivid, saturated album hue for completed glyphs and past lines; neutral unfilled text and a white shine at the character boundary. Enhanced LRC timing takes precedence; fallback cadence is estimated. Use resumed VSync frames and 100 ms manual corrections.
- **Instrumental intervals:** Explicit empty/end word markers hold the fill; terminal markers create a timed `...` row through the outro. Unmarked endings use nearby verse cadence as an estimate, preserving the playback clock rather than stretching the final vocal to track end. [adb outro capture](Screenshots/player_instrumental_outro.png), [end-marker convention](https://mono-o-o.github.io/synced-plus/).
- **Player controls:** Surface opacity is 78% dark / 84% light before the existing frost/sheens, preserving the glass border with readable labels over bright artwork.
- **Review captures (adb):** [Player accent/controls](Screenshots/player_accent_controls.png), [Home sync status](Screenshots/home_sync_status.png), [Separate partner cards](Screenshots/home_partner_cards.png).
- **Mini-player gestures:** Swipe left skips to next track; swipe right returns to previous track.
- **Player background & share export:** `ArtworkFrostBackground` renders the AGSL fluid shader + Gaussian blur (CPU frost fallback below API 33); `ArtworkFrostSnapshot` exports deterministic static frames for sharing.
