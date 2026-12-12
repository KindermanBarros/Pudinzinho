# PROJECT_CONTEXT — Pudinzinho

| Module | Runtime | Responsibility | Depends on |
|---|---|---|---|
| :app | Android API 26+ | Compose UI, auth, playback, lyrics, preferences | :core |
| :core | Kotlin/JVM | Account models, PKCE, lyrics timeline and playback policy | No project module |

AppContainer supplies repositories and player to PudinzinhoViewModel; StateFlow supplies UI state. SpotifyCallbackActivity receives authentication callbacks. OkHttp handles HTTP and App Remote connects to Spotify. ViewModel jobs manage session, search, lyrics and playback updates.

MemoryCardEntry in :core validates the 60 bundled entries; app MemoryCatalog parses assets/memories/catalog.json using kotlinx.serialization and MemoryCatalogRepository caches it off the main thread. MemoriesScreen renders native glass cards and local album artwork. SpotifyRepository sends positioned play in one Web API request; SpotifyPlayer waits for App Remote track confirmation before seeking. [Catalog provenance](Memories/memory_catalog.md).

Place screens, state, sharing, and floating overlay in app's ui subpackages, integrations and PreferencesStore in data subpackages, and platform-independent logic in core. Mirror production packages in src/test or src/androidTest.

PlaybackSession/QueueEntry and LibraryFilter/LibrarySort in :core own occurrence-based queue edits, revision state, and source-preserving local filtering/sorting. QueueSessionStore in :app persists account-scoped local intentions and managed playlist IDs; ViewModel feeds one global QueueEditor from library/player/mini-player, serializes playback through PlaybackCommandRouter, and backs Nossa Trilha 2.0 search/playlist/album/artist details and memory discovery. The old QueueDraft state/panel was removed. [Session contracts and delivery limitations](Playback/queue_sessions.md).

Spotify requires configured Client ID and authorization; offline memories remain available without it. Confirmed physical-device matrix: Pending. Minimum SDK is not proof of device compatibility.

App Remote authorization is independent of the Web API session. Player reconnect, controls, queue insertion, lyrics, observed statistics and SDK music lists work before Web login. SDK statistics share through verified Google identity alone; anonymous device observations stay local. Web profile/library/history guards remain; explicit Web logout clears playback but retains SDK history. [SDK statistics, cloud schema and request bounds](Listening/sdk_statistics.md).

Existing plans: [docs/plan.md](../docs/plan.md) and [PLAN.md](../PLAN.md). Preserve ongoing changes. Product: [README](../README.md). Rules: [ARCHITECTURE](ARCHITECTURE.md).

FloatingLyricsService shares SpotifyPlayer SDK events and playback anchors with the Activity, retaining its own connection lease while enabled. It polls Web API only as a disconnected fallback and rejects stale snapshots. FloatingLyricsView renders the app palette and fonts, a draggable pudding bubble, pinch/edge resizing and expansion. OverlayBounds in :core clamps geometry to usable display bounds; size and positions persist in preferences. MusicSharing and LyricCardSharing use Android ACTION_SEND and a cache-only FileProvider. SharedLikesStore caches account-scoped URI snapshots received through Firebase or optional manual export/import; the current native Spotify queue is distinct from the editable playback sequence.

AlbumArtworkRepository resolves missing artwork through track metadata and Coil at export time. SpotifyPlayer caches SDK covers, retries missing images and exposes downloadable CDN URLs; Web API artwork can enrich matching tracks without changing playback anchors. Every music share sends PNG plus the song link. Navigation labels remain available as icon descriptions. The player header remains fixed; transport controls overlay the bottom of the lyrics, hide after five idle seconds or scrolling down, and return only on scrolling up.

TimedLyricsText supplies stable verse ranges for full-popup lyrics; FloatingLyricsView highlights the active range and follows it on line changes, seeks and window resizing. Untimed lyrics remain scrollable without a fabricated highlight.

Closing the overlay detaches its window without stopping the service or clearing its enabled state; the notification content intent restores the window through a service action. Notification Stop/settings explicitly deactivate it.

PlaybackCommandRouter uses real App Remote connectivity and an initial SDK state snapshot, waits silently when needed and falls back on API missing-device failures for supported controls and queue insertion. Automatic recovery never opens SDK authorization; explicit reconnect does. Late SDK connections clear matching stale playback-control warnings.

AlbumPalette in :core derives contrast-constrained ambient tones from sampled artwork. rememberAlbumVisuals resolves/caches artwork through the existing repository and extracts colors off the UI thread; Home, Settings and other screens use the album-derived Material background, matching their cards and controls. ArtworkAccent (`rememberArtworkAccent`) extracts per-card glow/tint/highlights from each track/playlist's own cover with an LruCache and neutral fallback. The player uses ArtworkFrostBackground: a 96px artwork texture twisted and blurred off-thread, layered in Compose with slow rotation while resumed and a theme scrim. The fixed two-row player header displays artist, album, share/lyrics/settings actions, and a dedicated song title row; bottom frosted controls overlay the lyrics, hide after five idle seconds or scrolling down, and return on scrolling up. MiniPlayer uses an album-tinted glass surface and skips next on left swipe, previous on right swipe. [Design guide](DesignSystem/design_guide.md).

LyricsTimeline.charProgress uses supplied word starts/ends and whole-line timestamp highlighting when word data is absent. PlayerScreen computes audible position from PlaybackAnchor on resumed VSync frames; output latency remains estimated. Explicit span ends hold fill through pauses and verse ends preserve instrumental gaps. The player labels word/line timing and links Unison/curator credits; floating lyrics and PNG shares retain attribution. Manual offsets remain 100 ms. [Source contracts, parsing and fallback](Lyrics/lyrics_sources.md).

LyricsContribution validates optional line timestamps before review; LyricsPublisher solves a fresh LRCLIB SHA-256 challenge off the main thread. Manual submissions use a reviewed draft. ViewModel snapshots track/draft, prevents duplicate submissions and retains drafts in PreferencesStore until successful publication.

User-authorized background timing upgrades reuse LyricsPublisher with Lyricsfile word timing. LyricsAutoPublisher runs on existing lifecycle scopes; LyricsPublicationStore atomically reserves recordings in Firebase before upload and enforces a shared ten-per-UTC-day quota. LyricsCache retains private word timing across restarts. [Publication safeguards and state schema](Lyrics/background_contributions.md).

UnisonProvider queries the Spotify track ID first and accepts valid rich TTML; LrclibProvider prefers hasWordSync/lyricsfile YAML before legacy LRC/plain lyrics. Repository selection prioritizes word sync, then line sync, then plain text; provider order breaks ties. TtmlParser and LyricsfileParser in :core preserve source boundaries; XML uses platform DOM APIs and YAML uses bounded SnakeYAML SafeConstructor with YAML 1.2 boolean resolution. Both parse off the UI thread. LrcParser retains explicit empty/end markers. [Source details](Lyrics/lyrics_sources.md). [Eight-track timing audit](Lyrics/word_sync_audit.md).

WeeklyRecap derives seven-day rankings/activity and optional observed listening time. ListeningHistoryStore keeps SDK and imported Web data in separate namespaces. Home uses SDK observations and Google-only cloud sync; optional Web imports remain explicit rather than automatic five-minute polling. GoogleAuth, RecapCloudStore and SharedLikesCloudStore retain paired ownership and database-only sync in pudinzinho. Shared likes remain account-verified; manual import/export is available. [Legacy Firebase sync](WeeklyRecap/firebase_sync.md).

External-provider sessions use a separate encrypted SecureStore namespace. Shared acquisition, bounded refresh/retry and persisted cooldowns protect lookups across Activity/overlay calls and app recreation; cancellation and the six-second provider budget remain intact.

Profile HTTP 429 remains a structured HttpFailure so existing Retry-After/quota messages and repository cooldown apply. ViewModel resumes identification using a saved, sufficiently scoped token after a failed profile check, including cached-partner sessions, without creating another PKCE flow. Account verification remains required for personal data. AppContainer accepts optional HTTP/client-ID dependencies for deterministic integration tests.

LyricsTranslator in `data/lyrics/` uses on-device ML Kit Language Identification and Translation to translate lyrics to Brazilian Portuguese on demand, preserving `startMs`/`endMs` line timings and caching results in memory per track. PlayerScreen wraps lyrics in a two-page `HorizontalPager` so swiping left shows the translated lyrics with the same visual design, seek-on-click, and auto-scroll.

SharedGames in `:core` and `GamesStore`/`GamesScreen` in `:app` implement the four standalone Nossos Jogos activities (Dois Lados da Mesma Música, Cápsula de Som, Adivinha Quem Deu Play, Me Mostra Uma) with private reveal, server-time capsule rules in `firestore.rules`, and zero in-game Spotify playback per Spotify TOS. Primary navigation uses four icon-only tabs (Início, Nossa Trilha, Nossos Jogos, Lembranças).
