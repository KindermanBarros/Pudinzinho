# SDK listening and request bounds

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md). Stack: [TECH_STACK](../TECH_STACK.md).

## Available without Spotify Web login

Home shows now playing, SDK cover/metadata, pause/progress and supplied library state. Seven-day observed statistics include starts, distinct songs/artists/albums, observed minutes, top songs/artists/albums and daily/hourly activity. Recent/top local music supports filtering/playback; ContentApi exposes Spotify-provided recommendations and child lists. Full Web search/library remains optional.

The SDK does not provide complete account history or prove account identity. Only confirmed SDK snapshots are recorded while Activity/explicit floating-service leases maintain the connection. Time is credited conservatively from monotonic time and advancing playback position; pauses, seeks and gaps over 15 seconds are not credited. Recent reconnects/process restoration within 30 seconds retain the observed session. These are observations, not official Spotify play counts or complete listening time.

## Local and Google sharing

`SdkListeningTracker` is pure core logic. `SdkListeningStore` uses private `sdk_listening` preferences and existing ListeningHistoryStore, bounded to seven days/10,000 events. Local checkpoints are coalesced to 15 seconds, with pause/track/disconnect flushes; abrupt process loss can lose the latest interval. Anonymous device history stays local and is not retroactively assigned after Google login.

Verified paired Google identity alone owns newly observed cloud data, as explicitly requested. The app states that this attribution can differ from the Spotify account open on the device. SDK data never mixes with imported Web history. Old Web history/shared-likes guards remain; their automatic five-minute history refresh and duplicate legacy last-played upload were removed from Home.

`observedRecaps/{pairedId}` contains server `updatedAt`; `/plays/{sha256}` contains track URI/title/artists JSON, album, track duration, observed start/end, observed milliseconds and server `recordedAt`. Existing RecapCloudStore uses an isolated collection/preference namespace, fingerprints mutable observations, skips unchanged writes and sends at most 200 pending observations per cycle. Old records are pruned using the existing seven-day policy.

`observedNowPlaying/{pairedId}` contains track URI/title/artist/album, duration, position, playing, observed time and server update time. Rules enforce owner writes, paired reads, exact fields/bounds and at least 15 seconds between now-playing writes. A remote record is shown as live only within 90 seconds; otherwise it is a last observation.

Cloud sync has one owned job and a persisted 30-second minimum between attempts; failures wait at least a minute and respect numeric Retry-After. It runs during Activity/floating-service leases, not from an independent background worker. Missing Google login sends no SDK history to Firebase. Progress animation is local, not a per-second database write. Both phones need this version for SDK sharing.

## API request audit

Every AppContainer HTTP client and derived lyrics client shares ApiRequestGuard. It fails fast on exhausted host budgets/concurrency, honors numeric/date Retry-After on 429/503 and uses a shared dispatcher capped at 12 asynchronous requests, three per host. These are conservative app limits, not published provider allowances or guarantees against provider throttling.

| Host/service | Requests/minute | Guard concurrency |
|---|---:|---:|
| Spotify Web API | 30 | 2 |
| Spotify token endpoint | 6 | 1 |
| Mobile lyrics session provider | 10 | 2 |
| Unison | 20 | 2 |
| LRCLIB | 30 | 2 |
| NetEase | 20 | 2 |
| lyrics.ovh | 10 | 1 |
| Firestore REST | 120 | 4 |
| Firebase token/identity endpoints | 6 each | 1 each |
| Other hosts using this client | 60 | 4 |

Same-track Activity/overlay lyrics lookups serialize and reuse results. Source retries retain finite attempt/time budgets and cancellation. SDK content loading is explicit, single-flight, throttled to two seconds and capped at 500 displayed items with no automatic pagination loop. API import queries and cloud batches remain bounded. SDK IPC, Credential Manager/browser traffic and Coil CDN downloads are outside this HTTP guard; existing SDK refresh/artwork policies coalesce their requests.

## Validation

Core observation and HTTP budget tests, Android persistence/Google-only sync/unchanged-write/coalescing/UI tests, and 16 Firestore emulator tests cover the new contracts. SDK/local and Google-only screenshots are in [DesignSystem](../DesignSystem/design_guide.md). Play-policy audit is advisory; Play Console foreground-service/account-deletion configuration requires developer review before broad distribution.

## Nossa Trilha browsing

The unified library starts on No Spotify: Buscar ? No Spotify ? Curtidas ? queue/recent/top and local rankings. Web-only chips are disabled without authorization, and local recent history is hidden when Web access is available. SDK child navigation restores cached pages on Back.

SDK ContentApi caches 32 pages for five minutes and serializes requests. Web collection pages use a separate 32-entry, five-minute cache (queue: 30 seconds), keyed by account, collection, query, playlist and cursor; identical active loads are ignored. Pagination remains explicit. Returning to the SDK tab preserves its loaded content.

Artwork reuses bounded bitmap caches and known SDK image references before direct image URLs and optional Web metadata fallback. Metadata retries for the same recording wait at least a minute. Cards without artwork have centered text and no placeholder icon; cards with artwork keep left-aligned, vertically centered text. Album visuals retain their previous colors until the next artwork palette is ready. Choosing a liked song plays it and sequentially enqueues the remaining already-loaded liked tracks; no full-library fetch is required.
