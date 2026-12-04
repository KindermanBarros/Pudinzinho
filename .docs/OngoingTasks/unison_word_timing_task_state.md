# Unison and LRCLIB word timing with honest line fallback - InDevReview

- Date time: 2026-12-04 13:13 America/La_Paz
- Task objective: Query Unison using the Spotify track ID before LRCLIB; preserve TTML and LRCLIB Lyricsfile word timings/available ends and instrumental gaps, use line highlighting only when real word timing is absent, and provide required linked Unison/submitter credits.
- Open questions: None. User requested this provider order; unsupported or unavailable rich timing falls back to the existing providers.
- Shared dependencies and references: D1. Existing OkHttp, coroutines, JUnit4 and Compose tests (TECH_STACK/VALIDATION). D2. Confirmed public Unison GET https://unison.betterlyrics.org/lyrics?spotify=ID, success/data envelope, format/syncType, 404/503/429 and attribution: https://docs.betterlyrics.org/unison. D3. TTML contract: https://docs.betterlyrics.org/docs/response-format. D4. Existing core timing/provider/player/floating/share contracts. D5. Existing Java/Android XML DOM APIs: bounded parsing, rejected DTD/entities, off main thread; no dependency. D6. New SnakeYAML 2.7 (latest/release verified from Maven Central metadata): safe YAML loading, alias/depth/codepoint/duplicate-key bounds; :core runtime dependency for Lyricsfile. Draft schema https://github.com/tranxuanthang/lyricsfile/blob/main/SPECIFICATION.md and live LRCLIB record 16232 confirmed hasWordSync/lyricsfile. Inspected syncedlyrics; no Python runtime/source introduced.
- Sub-tasks:
    - 1 Source timing model and TTML/Lyricsfile parsing - InDevReview
        - Add optional explicit span end times and credit metadata. Parse documented TTML clock/offset times, nested syllable spans and meaningful whitespace; validate bounds, reject unsafe/unsupported XML and expose explicit line gaps. Add regressions before implementation; no inferred word ends for TTML.
        - Dependencies: See D1, D3, D4 and D5.
        - Technology and module changes: Changed :core timing model/timeline; added TtmlParser and LyricsfileParser; see D5/D6. Add safe YAML library through version catalog, update TECH_STACK/PROJECT_CONTEXT/README and test malformed/missing YAML fallback to legacy LRC.
        - Definition of done:
            - [x] Parser and timeline tests prove explicit syllable ends, holds during pauses, spacing, outro, invalid/unsafe input and source timing semantics.
    - 2 Unison-first lookup and rendering - InDevReview
        - Add bounded-time, read-only Spotify-ID provider using the existing repository cache, bounded payload reads and safe attribution URLs. Honor a short Retry-After on one temporary-lookup retry within an overall time budget; fall back promptly otherwise. Keep cancellation intact. Render source word timing only and line-highlight fallback, with linked credits wherever Unison lyrics are shown/shared. Test selection, failures, cache/cancellation and credit UI. Existing cache is sufficient initially; conditional ETag refresh is deferred without a second cache abstraction.
        - Dependencies: Sub-task 1; see D1, D2 and D4.
        - Technology and module changes: Added :app UnisonProvider; changed container and player/floating/share integration; no new permission or library. Update disclosure/docs for track-ID lookup to Unison.
        - Definition of done:
            - [x] Spotify ID lookup succeeds for a matching TTML fixture; 404/temporary failures/invalid TTML select LRCLIB and never send Spotify credentials.
            - [x] Real span start/end controls fill; line-only fallback uses whole-line highlighting and provider/curator credits are visible and linked.
    - 3 Validation, evidence and handoff - InDevReview
        - Run applicable VALIDATION checks, inspect adb captures for rich timing/line fallback/credit states, audit changed data flow, document syncedlyrics findings and live API coverage, append history and return to InDevReview. Publish to the existing PR under the preceding upload authorization after verification.
        - Dependencies: Sub-tasks 1/2 and existing Git/PR 7 context.
        - Technology and module changes: Documentation/evidence only; no Firebase change.
        - Definition of done:
            - [x] Required checks pass; docs/history/evidence prepared for PR 7. Real playback checks are named below; publish and remote-head verification follow the documentation commit.

## Validation progress

- 52 core and 19 app unit tests passed; lint and debug/test/release builds passed, including R8 with SnakeYAML 2.7. All 104 connected tests passed on API 37, including source selection, YAML fallback, native/Compose credits and PNG/caption attribution. All 15 expected PNG exports verified. First-run Windows file-lock and UI auto-scroll click issues were resolved by sequential builds and waiting for the fixture animation; final checks passed.
- Public live payload probes parsed 102 TTML spans and 210 Lyricsfile spans without printing/committing lyric bodies. One Spotify-ID probe returned 404, so live coverage is not guaranteed. Real Spotify playback/phone audio latency remains unverified.
- [Source contracts and implementation](../Lyrics/lyrics_sources.md); [Play policy audit](../../.scratch/play_policy_insights_98caf790-e2ba-4315-8707-9b137198ea52/compliance_report.md). Skills: android-cli, testing-setup and play-policy-insights.
- adb captures inspected: [word timing/credits](../DesignSystem/Screenshots/unison_word_timing.png) and [line fallback](../DesignSystem/Screenshots/lrclib_line_fallback.png); screenshot fixture reruns passed. No Firestore changes, so its unchanged tests were not rerun. Live Spotify authorization/audio latency and broad real-song coverage remain developer checks.
