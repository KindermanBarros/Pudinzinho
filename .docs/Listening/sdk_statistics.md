# SDK listening and request bounds

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md). Stack: [TECH_STACK](../TECH_STACK.md).

## Available without Spotify Web login

Home starts with the paired now-playing cards, before seven-day listening insights in full-width frosted cards: measured minutes, counts, partner comparison, shared songs/artists, top recording and daily/hourly activity. Missing partner data and unmeasured minutes remain explicit. Local SDK observations work without Web login; authorized Spotify imports enrich the cached presentation. Recent/top local music supports filtering/playback; ContentApi supplies recommendations/child lists. Full Web search/library remains optional.

The SDK does not provide complete account history or prove account identity. Only confirmed SDK snapshots are recorded while Activity, explicit floating-service or background-tracking leases maintain the connection. Time is credited conservatively from monotonic time and advancing playback position; pauses, seeks and gaps over 15 seconds are not credited. Recent reconnects/process restoration within 30 seconds retain the observed session. These are observations, not official Spotify play counts or complete listening time.

## Local and Google sharing

`SdkListeningTracker` is pure core logic. `SdkListeningStore` uses private `sdk_listening` preferences and existing ListeningHistoryStore, bounded to 14 days and 10,000 events locally. The recent history and cloud sync paths use the latest seven days. Local checkpoints are coalesced to 15 seconds, with pause/track/disconnect flushes; abrupt process loss can lose the latest interval. Anonymous device history stays local and is not retroactively assigned after Google login.

Verified paired Google identity alone owns newly observed SDK cloud data. This attribution can differ from the Spotify account open on the device. SDK and imported Spotify history remain in separate storage namespaces. ListeningInsights merges them only for presentation under the same owner: matching recording intervals keep one play, measured observations enrich imported entries, and separate replays retain their timestamps. Shared-song/artist comparisons use cached histories. Anonymous device observations stay local. Imported-history cloud sync and shared likes retain paired-account guards; no five-minute Web history loop runs on Home.

`observedRecaps/{pairedId}` contains server `updatedAt`; `/plays/{sha256}` contains track URI/title/artists JSON, album, track duration, observed start/end, observed milliseconds and server `recordedAt`. Existing RecapCloudStore uses an isolated collection/preference namespace, fingerprints mutable observations, skips unchanged writes and sends at most 200 pending observations per cycle. Old records are pruned using the existing seven-day policy.

`observedNowPlaying/{pairedId}` contains track URI/title/artist/album, duration, position, playing, observed time and server update time. Rules enforce owner writes, paired reads, exact fields/bounds and at least 15 seconds between now-playing writes. A remote record is shown as live only within 90 seconds; otherwise it is a last observation. The visible live label expires on the existing local timer even without another cloud response; track changes replace the cached card contents, including while a service retains observation ownership.

Cloud sync has one owned job and a persisted 30-second minimum between attempts; failures wait at least a minute and respect numeric Retry-After. It runs during Activity/floating-service/background-tracking leases and bounded native insights jobs. Missing Google login sends no SDK history to Firebase. Progress animation is local, not a per-second database write. Both phones need this version for SDK sharing.

## Scheduled and manual insights refresh

ListeningInsightsSyncService owns persisted JobScheduler jobs: a periodic six-hour job requires network and battery-not-low, while manual requests use a separate network-constrained job and can survive Activity closure. Android chooses the actual execution time; six hours is an inexact cadence, not an exact alarm. Work is bounded to 90 seconds and cancelled with the service/job lifecycle.

ListeningSyncPolicy persists attempt gates before HTTP: scheduled imports wait six hours, manual imports at least 15 minutes, and failures respect the later of 15 minutes or numeric/HTTP-date Retry-After. One mutex coalesces repository work; cached data remains visible during failure or cooldown. Foreground rendering refreshes local statistics without history HTTP; visible covers use the shared cached artwork resolver. Healthy SDK connections skip Web playback status polling; disconnected fallback waits at least 15 seconds, with server cooldowns taking precedence even for forced reads.

Each eligible Spotify import makes one `me/player/recently-played` request with `limit=50` and an overlapping `after` cursor, merges at most 50 entries and never follows a next-page cursor. Existing history, SDK observations and response artwork provide metrics and covers; there is no per-track metadata fan-out. Google identity matching the authorized Spotify owner gates imported-history cloud sync, which can proceed from cached data after a Spotify failure. SDK cloud sync remains separately governed by its existing Google-only policy.

## Continuous background observations

ListeningTrackingService keeps an SDK lease after the screen stops and shares a single observation collector with Activity/floating callers. SDK snapshot checks run every ten seconds; existing guarded Google sync checks run every 30 seconds. It adds no Web playback polling. The private specialUse foreground service has an ongoing notification with Stop; Stop persists an opt-out, configurable in Settings. Android 13+ notification permission is requested from Settings before background tracking. The service starts only from visible UI after SDK readiness; Android/user process termination can interrupt observation, and it does not silently restart after force-stop.

The weekly chart compares recorded plays and distinct tracks, artists and albums from Monday through the current local time with the matching interval in the prior week, in `America/La_Paz`. The app shows current counts while building the historical baseline after the upgrade. An unavailable baseline or zero denominator has no percentage.

Monthly trends keep only summed SDK-observed milliseconds per local account and calendar day when an observation ages out of the local store. The aggregate and pruning are written together. The chart combines those totals with the remaining observations and uses `America/La_Paz` dates. It keeps the current calendar year and the preceding December for January's baseline. A running month compares the same first days in both months, bounded by the shorter month. Months with no observed time have no percentage. The partner charts accumulate observations received by this device through the existing weekly sync. Historical months start with the observations still on the device or received from the weekly window, and missing months are omitted. Daily aggregates stay on the device.

## API request audit

Every AppContainer HTTP client and derived lyrics client shares ApiRequestGuard. It fails fast on exhausted host budgets/concurrency, honors numeric/date Retry-After on 429/503 and uses a shared dispatcher capped at 12 asynchronous requests, three per host. These are conservative app limits, not published provider allowances or guarantees against provider throttling.

| Host/service | Requests/minute | Guard concurrency |
|---|---:|---:|
| Spotify Web API | 30 | 2 |
| Spotify oEmbed | 20 | 2 |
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

The unified library has a plain header retaining loaded/local counts and starts on No Spotify: Buscar ? No Spotify ? Curtidas ? queue/recent/top and local rankings. Web-only chips are disabled without authorization, and local recent history is hidden when Web access is available. SDK child navigation restores cached pages on Back.

SDK ContentApi caches 32 pages for five minutes and serializes requests. Web collection pages use a separate 32-entry, five-minute cache (queue: 30 seconds), keyed by account, collection, query, playlist and cursor; identical active loads are ignored. Pagination remains explicit. Returning to the SDK tab preserves its loaded content.

Artwork reuses bounded album bitmap caches and known SDK image references before direct image URLs and the MusicBrainz/Cover Art Archive fallback. It does not make Spotify metadata requests only to find covers. Metadata retries for the same recording wait at least a minute. Cards without artwork have centered text and no placeholder icon; cards with artwork keep left-aligned, vertically centered text. Album visuals retain their previous colors until the next artwork palette is ready. Choosing a liked song plays it and sequentially enqueues the remaining already-loaded liked tracks; no full-library fetch is required.

## Missing album covers

MusicBrainzArtworkRepository sends only album/primary-artist search terms with the app/version/project-contact User-Agent. Exact unambiguous matches with high search scores resolve approved front thumbnails (500px preferred) from Cover Art Archive. One global cancellable queue spaces metadata starts by at least one second, including CAA JSON; automatic metadata redirects/retries are disabled. Persisted mappings last 30 days, missing matches 24 hours, and transient/server failures pause at least one minute plus Retry-After. The lookup cache holds at most 1,000 album records. RoomMusicCache stores up to 1,000 recently used MusicTrack metadata records and indexes up to 1,000 album-scoped JPEG files (512px, quality 85, at most 512 KiB each), bounded by 300 MiB. Least-used entries/files are evicted; tracks and covers have independent limits. File writes are atomic; corrupt/missing files drop their index entry and interrupted-write orphans are reconciled on first access. Disk operations run on IO; database schema v1 is exported. AppContainer owns one shared instance. Local artwork is read before SDK/network and successful supplied/SDK/downloaded images persist across recreation; the shared bitmap LRU remains 8 MiB. Cache population is lazy, never a 1,000-track fetch or audio download. Existing Coil caching remains available for other URL images.

AlbumCover reuses the application repository on composed/visible song cards and cancels on lifecycle stop or track changes. Song images are bound to the current recording; the previous palette can remain while a new image loads, without displaying the old album against the new song. Settings disclose the album/artist lookup and link both sources. Missing or ambiguous records retain placeholders; provider availability and image-cache eviction can prevent a cover from appearing offline.
