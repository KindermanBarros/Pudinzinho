# TECH_STACK — Pudinzinho

Snapshot of the current working tree, including existing uncommitted changes.

Queue sessions reuse :core Kotlin/JUnit, existing JSON/SharedPreferences, coroutines and Compose. The playback_sessions preferences retain the managed playlist ID per Spotify account. Existing playlist-read-private and playlist-modify-private scopes support the editor. Legacy local drafts are not replayed. There is no new library, module, backend or Android permission. Short ordered starts reuse the Web API with position_ms; transport operations share the existing router's mutex. [Queue synchronization and device checks](Playback/queue_sessions.md).

SDK-observed statistics reuse App Remote 0.8.0, core Kotlin reducers and private SharedPreferences (14 days and 10,000 events locally, seven days for cloud sync). Google-only sharing reuses Firestore REST/rules in isolated SDK collections; no new backend, library or permission. Shared OkHttp host budgets/concurrency caps and server cooldowns bound API requests. SDK ContentApi supplies recommendations/children, not full account history/search. [Schema, retention and request limits](Listening/sdk_statistics.md).

Game artwork reuses AlbumArtworkRepository, Coil and the guarded OkHttp client. Resolved covers are stored by track URI in Coil's bounded disk cache, including bitmaps supplied by the SDK. Spotify oEmbed provides public thumbnails for valid Spotify track URLs when SDK, stored and Web API artwork are unavailable. The request carries no OAuth token, uses the open.spotify.com host budget and accepts HTTPS Spotify CDN thumbnails. [Coil DiskCache](https://github.com/coil-kt/coil/blob/2.7.0/coil-base/src/main/java/coil/disk/DiskCache.kt), [Spotify oEmbed reference](https://developer.spotify.com/personal/documentation/embeds/reference/oembed).

| Item | Value | Source |
|---|---|---|
| Gradle | 9.9.3 | gradle/wrapper/gradle-wrapper.properties |
| AGP | 9.5.3 | gradle/libs.versions.toml |
| Kotlin JVM / Compose / serialization plugins | 2.4.21 | gradle/libs.versions.toml |
| Compose BOM | 2026.06.00 | gradle/libs.versions.toml |
| Navigation 3 | 1.2.2 | gradle/libs.versions.toml |
| Daemon JDK / core toolchain / app Java target | 17 | gradle/gradle-daemon-jvm.properties and module build files |
| App namespace / applicationId | com.kinderman.pudinzinho | app/build.gradle.kts |
| min / target / compile SDK | 26 / 37 / 37 | app/build.gradle.kts |
| versionCode / versionName | 6 / 0.1.5 | app/build.gradle.kts |
| Spotify App Remote | 0.8.0 local AAR | app/libs |

Dependencies and exact versions: [catalog](../gradle/libs.versions.toml). Scopes: [app build](../app/build.gradle.kts), [core build](../core/build.gradle.kts). Includes Material 3, Lifecycle, coroutines, serialization, OkHttp, Gson, Coil, JUnit and AndroidX test. Record new dependency decisions here before implementation.

Release enables R8 optimization (`optimization { enable = true }`). No flavors are declared. Release is signed with the same permanent configuration; CI verifies/uploads release separately and GitHub releases consume app-release.apk, preserving universal ABI compatibility. Debug signing uses PUDINZINHO_DEBUG_KEYSTORE; PUDINZINHO_REQUIRE_FIXED_SIGNING enforces its presence. OAuth uses SPOTIFY_CLIENT_ID. Do not record credential or keystore values.

Current build and README target SDK 37.

Weekly recap uses Firebase project `pudinzinho` (`841040865805`), Firebase Auth/Firestore REST through existing OkHttp, and Google login restricted to the two user-specified verified emails. Credential Manager `credentials`/`credentials-play-services-auth` 1.6.0 and `googleid` 1.2.1 selected from Google Maven metadata for the account chooser; no Firebase Android SDK. Firestore region southamerica-east1; database-only scope, billing disabled. Tokens use an isolated encrypted SecureStore namespace.

Shared likes now reuse the same authenticated REST stack with atomic, SHA-256-versioned URI snapshots under `sharedLikes/{spotifyId}/parts`. Each part holds at most 500 track URIs, with at most 100 parts (50,000 tracks). Manifest checks skip unchanged uploads/downloads and shrinking snapshots delete obsolete parts. Audio latency estimates use platform AudioManager media routing (API 33+ anticipated route, older-device output fallback), format capabilities and buffer properties; no new dependencies or permissions.

Firestore rule tests use Node's test runner, `@firebase/rules-unit-testing` 6.0.0 and `firebase` 13.4.0 (npm registry confirmed), scoped to `firebase/` as development dependencies; the Firebase CLI runs the local emulator. A development-only `@grpc/grpc-js` 1.14.7 override replaces the SDK's vulnerable 1.9.16 pin (npm audit and registry verified). No production JavaScript service.

Windows commands: `./gradlew.bat :app:assembleDebug`, `./gradlew.bat :app:assembleRelease`, `./gradlew.bat :app:installDebug`. Other systems use `./gradlew`. APK: `app/build/outputs/apk/debug/app-debug.apk`.

Checks: [VALIDATION](VALIDATION.md). Signing and setup details: [README](../README.md).

Unison rich lyrics reuse OkHttp and Spotify track IDs with no API key: https://unison.betterlyrics.org/lyrics (contract https://docs.betterlyrics.org/unison). TTML is parsed off the UI thread with existing Java/Android XML DOM APIs, bounded input and rejected DTD/entities. Supplied syllable start/end times replace word estimates; LRCLIB/lyrics.ovh remain fallbacks. Unison HTTP/TTML adds no library or Python runtime; linked Unison/submitter attribution is included in lyric views and exports. The YAML dependency is recorded below.

LRCLIB word sync uses its `hasWordSync`/`lyricsfile` response and Lyricsfile 1.0 YAML (https://github.com/tranxuanthang/lyricsfile/blob/main/SPECIFICATION.md). Selected `org.yaml:snakeyaml:2.7` for :core (Maven Central latest/release metadata verified 2026-12-04), with SafeConstructor and duplicate-key, alias, depth and size limits; no custom-object loading. This is the only new library for rich-lyrics integration; missing/invalid YAML falls back to existing LRC/plain data.

Music sharing uses Android Sharesheet/FileProvider and Canvas; floating lyrics use WindowManager TYPE_APPLICATION_OVERLAY and a special-use foreground service with notification controls. No new third-party dependencies.

Lyrics lookup uses structured concurrent coroutines with six-second provider budgets and existing SharedPreferences for a private 32-entry/seven-day word cache. Automatic contributions reuse SHA-256 proof-of-work and Lyricsfile JSON-form YAML, GoogleAuth, Firestore REST atomic preconditions/server timestamp transforms, and existing lifecycle scopes. Shared quota: 10 per UTC day, five-minute spacing; no new dependencies or permissions. Firestore emulator tooling requires an installed JDK 21+; app builds retain their configured JDK 17 toolchain.


Player fluid artwork uses platform AGSL RuntimeShader (API 33+) followed by RenderEffect Gaussian blur; API 26-32 uses the same moving-layer/twist/Gaussian pipeline on a small CPU buffer. Native APIs only, no new dependencies. Material roles use the existing album extraction and AndroidX ColorUtils.

Provider session recovery reuses the existing Android Keystore-backed SecureStore in its own lyrics namespace, off the UI thread. Tokens and server cooldowns persist privately across recreation; no new library, permission or cloud data. The local token reuse window is at most 24 hours and rejection triggers one bounded refresh.

On-device lyrics translation to Brazilian Portuguese uses ML Kit Translation (`com.google.mlkit:translate:17.0.3`) and Language Identification (`com.google.mlkit:language-id:17.0.6`), verified from Google Maven on 2026-12-06. Models download on demand on device; no new backend or permission.

Listening insights use native Android JobScheduler/JobService (existing SDK APIs), not a new library: a persisted six-hour periodic job and a coalesced one-off manual job, with network/battery constraints. Confirmed from Android JobInfo.Builder/JobService reference. Normal ACCESS_NETWORK_STATE and RECEIVE_BOOT_COMPLETED permissions support network scheduling and reboot persistence; BIND_JOB_SERVICE restricts the service to the system. Spotify statistics use one existing recently-played request (limit 50) per accepted refresh, with persisted six-hour automatic / 15-minute manual gates and Retry-After; no per-track metadata fan-out or liked-library sweep.

Continuous background SDK observation uses a private ListeningTrackingService with the existing specialUse foreground-service type/permissions, a persistent notification and Stop control. It shares SpotifyPlayer/store leases, refreshes SDK snapshots every ten seconds and reuses the existing bounded Google cloud sync at 30-second checks; no new Web polling or dependency. It starts from a visible Activity only after SDK playback is observed and notification permission is available. Stop persists an opt-out. [Android service type contract](https://developer.android.com/develop/background-work/services/fgs/service-types).

Missing album covers use MusicBrainz release-group search and Cover Art Archive front thumbnails (500px), through existing OkHttp/Gson/Coil. The app/version/contact User-Agent, one globally serialized metadata request per second, persistent album mapping/miss/server-cooldown cache and strict matching avoid extra Spotify artwork metadata calls. No new library or permission. Confirmed from [rate limits](https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting), [search](https://musicbrainz.org/doc/MusicBrainz_API/Search) and [CAA API](https://musicbrainz.org/doc/Cover_Art_Archive/API).

Expanded local music/artwork cache selects Room runtime/compiler 3.0.3 and KSP 2.3.15 (published POMs verified 2026-12-07). Room/SQLite indexes 1,000 public track metadata records and 1,000 compressed private cover files, bounded by 300 MiB. No audio, new permission or remote collection. Schema v1 is exported; listening history and provider cooldowns remain separate. Sources: https://developer.android.com/jetpack/androidx/releases/room3 and https://github.com/google/ksp/releases/tag/2.3.15.

Shared photo storage for Cartinhas, Cápsula de Som, Mapa das Nossas Músicas and Créditos Finais is confirmed to use Cloudflare R2 (selected 2026-12-12; integration/bucket client wiring pending implementation, reusing existing OkHttp where possible).
