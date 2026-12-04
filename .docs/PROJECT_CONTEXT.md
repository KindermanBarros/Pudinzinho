# PROJECT_CONTEXT — Pudinzinho

| Module | Runtime | Responsibility | Depends on |
|---|---|---|---|
| :app | Android API 26+ | Compose UI, auth, playback, lyrics, preferences | :core |
| :core | Kotlin/JVM | Account models, PKCE, lyrics timeline and playback policy | No project module |

AppContainer supplies repositories and player to PudinzinhoViewModel; StateFlow supplies UI state. SpotifyCallbackActivity receives authentication callbacks. OkHttp handles HTTP and App Remote connects to Spotify. ViewModel jobs manage session, search, lyrics and playback updates.

MemoryCardEntry in :core validates the 60 bundled entries; app MemoryCatalog parses assets/memories/catalog.json using kotlinx.serialization and MemoryCatalogRepository caches it off the main thread. MemoriesScreen renders native glass cards and local album artwork. SpotifyRepository sends positioned play in one Web API request; SpotifyPlayer waits for App Remote track confirmation before seeking. [Catalog provenance](Memories/memory_catalog.md).

Place screens, state, sharing, and floating overlay in app's ui subpackages, integrations and PreferencesStore in data subpackages, and platform-independent logic in core. Mirror production packages in src/test or src/androidTest.

Spotify requires configured Client ID and authorization; offline memories remain available without it. Confirmed physical-device matrix: Pending. Minimum SDK is not proof of device compatibility.

Existing plans: [docs/plan.md](../docs/plan.md) and [PLAN.md](../PLAN.md). Preserve ongoing changes. Product: [README](../README.md). Rules: [ARCHITECTURE](ARCHITECTURE.md).

FloatingLyricsService shares SpotifyPlayer SDK events and playback anchors with the Activity, retaining its own connection lease while enabled. It polls Web API only as a disconnected fallback and rejects stale snapshots. FloatingLyricsView renders the app palette and fonts, a draggable pudding bubble, pinch/edge resizing and expansion. OverlayBounds in :core clamps geometry to usable display bounds; size and positions persist in preferences. MusicSharing and LyricCardSharing use Android ACTION_SEND and a cache-only FileProvider. SharedLikesStore caches account-scoped URI snapshots received through Firebase or optional manual export/import; the current native Spotify queue is distinct from the editable playback sequence.

AlbumArtworkRepository resolves missing artwork through track metadata and Coil at export time. SpotifyPlayer caches SDK covers, retries missing images and exposes downloadable CDN URLs; Web API artwork can enrich matching tracks without changing playback anchors. Every music share sends PNG plus the song link. Navigation labels remain available as icon descriptions. The player header remains fixed; transport controls overlay the bottom of the lyrics, hide after five idle seconds or scrolling down, and return only on scrolling up.

TimedLyricsText supplies stable verse ranges for full-popup lyrics; FloatingLyricsView highlights the active range and follows it on line changes, seeks and window resizing. Untimed lyrics remain scrollable without a fabricated highlight.

Closing the overlay detaches its window without stopping the service or clearing its enabled state; the notification content intent restores the window through a service action. Notification Stop/settings explicitly deactivate it.

PlaybackCommandRouter uses real App Remote connectivity and an initial SDK state snapshot, waits silently when needed and falls back on API missing-device failures for supported controls and queue insertion. Automatic recovery never opens SDK authorization; explicit reconnect does. Late SDK connections clear matching stale playback-control warnings.

AlbumPalette in :core derives contrast-constrained ambient tones from sampled artwork. rememberAlbumVisuals resolves/caches artwork through the existing repository and extracts colors off the UI thread; Home, Settings and other screens use the album-derived Material background, matching their cards and controls. ArtworkAccent (`rememberArtworkAccent`) extracts per-card glow/tint/highlights from each track/playlist's own cover with an LruCache and neutral fallback. The player uses ArtworkFrostBackground: a 96px artwork texture twisted and blurred off-thread, layered in Compose with slow rotation while resumed and a theme scrim. The fixed two-row player header displays artist, album, share/lyrics/settings actions, and a dedicated song title row; bottom frosted controls overlay the lyrics, hide after five idle seconds or scrolling down, and return on scrolling up. MiniPlayer uses an album-tinted glass surface and skips next on left swipe, previous on right swipe. [Design guide](DesignSystem/design_guide.md).

LyricsTimeline.charProgress uses Enhanced LRC spans or estimated vocal cadence. PlayerScreen computes audible position from PlaybackAnchor on resumed VSync frames, applies estimated local audio latency for App Remote, and keeps the transport ticker at 250 ms. AudioOutputMonitor observes media routing/capabilities; exact Spotify format/latency remains private, and Web API playback gets no phone latency correction. FillingLyricText clips vivid accent fill/shine by character across wrapped rows; past lines retain the accent and blank rows render `...`. Manual offsets use 100 ms steps. Controls use 78%/84% dark/light opacity. LyricCardSharing uses ArtworkFrostSnapshot (AGSL API 33+, CPU fallback). SearchScreen hides its header on downward scroll.

LyricsContribution validates optional line timestamps before review; LyricsPublisher solves a fresh LRCLIB SHA-256 challenge off the main thread and publishes only on explicit submission. ViewModel snapshots track/draft, prevents duplicate submissions and retains drafts in PreferencesStore until successful publication.

WeeklyRecap aggregates seven-day deduplicated ListeningPlay observations. ListeningHistoryStore persists account-scoped history; ViewModel fetches up to 50 recent Spotify plays on foreground/manual/five-minute refresh. Spotify failures no longer block cloud transfer, and peer download failures do not block own uploads. Home separates sync status, recap coverage and each partner's full-width metrics/rankings. GoogleAccountPolicy, GoogleAuth (Credential Manager + Firebase Auth REST + isolated SecureStore), RecapCloudStore and SharedLikesCloudStore implement database-only cross-phone sync in pudinzinho (southamerica-east1, billing disabled). SharedLikesCloudStore exchanges atomic, versioned URI snapshots and SharedLikesStore caches them for “Nossas”; manual file transfer remains available. [Firebase sync](WeeklyRecap/firebase_sync.md).
