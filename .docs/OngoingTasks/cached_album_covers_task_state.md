# Cached album covers - InDevReview - 4

- Date time: 2026-12-06 17:52 America/La_Paz
- Task objective: Display album covers consistently for songs on Home/library/player/export, preserving the app design. Reuse SDK/known URLs first; resolve missing album covers through MusicBrainz/Cover Art Archive with one metadata request per second globally, persistent album-level cache and no extra Spotify metadata reads for covers.
- Open questions: None. Missing or ambiguous album matches retain the existing fallback; no invented cover or bulk library sweep.
- Shared dependencies and references:
    - D1. MusicBrainz release-group search and Cover Art Archive JSON front thumbnails: new external services, confirmed from musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting, /Search and /Cover_Art_Archive/API. Existing identify() supplies app/version/project contact URL. Transmit album/primary artist only, never OAuth headers or account/history IDs.
    - D2. Existing OkHttp/Gson/coroutines/SharedPreferences/Coil and AlbumArtworkRepository. No new library or permission. Shared metadata gate serializes MusicBrainz and CAA JSON requests at least 1000 ms apart, persists attempt/server cooldown, and disables implicit redirects/retries for these calls.
    - D3. Existing Compose/Coil artwork and palette callbacks. UI uses a provided shared repository for visible song covers; direct screen tests can inject a fake without live network. Existing artwork/placeholder layouts and plain settings/library headers remain.
- Sub-tasks:
    - 1 Add bounded provider lookup and cache tests - InDevReview
        - Test UA/query escaping, exact unambiguous album/artist match, validated front thumbnail URLs, shared one-second spacing, same-album/recreation/missing caches, Retry-After and cancellation. Implement a bounded provider with at most one search and one CAA JSON read per uncached album, no pagination or edition fan-out. Positive mappings expire after 30 days, misses after 24 hours; transient errors back off separately. Cache at most 256 album records.
        - Dependencies: D1-D2
        - Technology and module changes: New :app artwork integration reuses existing libraries; record provider selection in TECH_STACK before implementation.
        - Definition of done:
            - [x] Deterministic HTTP/clock tests demonstrate bounded requests, cache reuse and safe matching.
    - 2 Integrate shared artwork resolution - InDevReview
        - Keep cached bitmap/SDK/known URL priority. Add album fallback and album-level bitmap reuse; production artwork no longer calls Spotify track metadata. Reuse Coil image/disk cache, preserve cancellation and image failure cooldowns.
        - Dependencies: D1-D2; sub-task 1
        - Technology and module changes: AlbumArtworkRepository and AppContainer construction only; update context/listening docs.
        - Definition of done:
            - [x] Existing covers require no provider lookup; tracks on one album reuse resolution.
    - 3 Show covers consistently in visible song components - InDevReview
        - Reuse a shared cover component in track cards, own/partner now-playing and shared/top-song highlights and song/album ranking rows; player/mini-player/export already receive the central artwork. Load only composed/visible songs, cancel obsolete loads and preserve placeholders when missing. Preserve palette callbacks, frosted song cards and the requested plain settings/header. Add source/disclosure text in Settings.
        - Dependencies: D2-D3; sub-task 2
        - Technology and module changes: Native Compose components only; update design guide/README and capture screenshots.
        - Definition of done:
            - [x] Injected missing-cover tests show resolved covers and reuse them across tracks without live HTTP.
    - 4 Validate, audit and hand off - InDevReview
        - Run required JVM/lint/build/device checks, screenshot verification, provider tests, data-safety audit and doc checks. Capture through Android/adb, inspect covers and retain explicit matching/provider-availability limitations. Append history and hand off in InDevReview; update existing PR after rebasing main.
        - Dependencies: D1-D3; sub-tasks 1-3
        - Technology and module changes: No backend schema or permissions change.
        - Definition of done:
            - [x] Required checks, captures, policy review and documentation/history complete.

- Validation: 104 JVM and 179 Android tests passed; lint and debug/androidTest/release builds passed. Screenshot verifier accepted 27 PNGs; resolved-cover native adb capture inspected. Provider/bitmap tests passed, including spacing, cache recreation/misses/cooldown/cancellation, album reuse and clearing stale artwork while preserving palette. Advisory Play audit completed with no blocking findings.
- Limitations: public MusicBrainz smoke returned HTTP 503, so an end-to-end live MusicBrainz search could not be confirmed; the documented CAA thumbnail returned a valid HTTPS archive redirect. Tests use injected responses/bitmaps. Missing/ambiguous albums retain placeholders; no guarantee all albums have covers. Real Spotify/physical-device/offline-cache longevity and unchanged Firestore rules tests were not run.
- Review: existing PR #8; no version/release change. Applied android-cli/testing-setup/play-policy-insights skills. Developer approval is required for Done.

- Completion review: song and album ranking rows now use the same cached cover component; aggregate labels without unique identity retain placeholders. Both ranking reuse and ambiguous-title regression tests passed. Final full validation: 104 JVM/179 Android, lint/builds and 27 PNGs passed.

- Follow-up: [Room music cache](room_music_cache_task_state.md) expands local song/cover storage to 1,000 entries with bounded private files and raises the provider mapping capacity to 1,000; the original 256-entry implementation above describes the initial delivery.
