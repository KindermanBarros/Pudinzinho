# Player behavior, lyrics contributions and weekly recap - InDevReview

- Date time: 2026-12-04 12:28 America/La_Paz
- Task objective: Complete the player/lyrics/recap work, including audio-synced accent fill, more opaque controls, recovered Firebase recap sync, automatic cross-phone shared likes and separate Home cards.
- Open questions: None. User selected Google login during setup, restricted to verified member-b@example.invalid and member-a@example.invalid; database only, no backend or Blaze activation. User approved the glow-sync proposal (VSync clock, speed/RTT fixes, audio route latency, Enhanced LRC and vocal cadence, 100 ms offset steps) and the vivid accent fill.
- Shared dependencies and references: D1. Existing Compose, coroutines, JUnit4 and AndroidX instrumented tests: UI and validation; confirmed in TECH_STACK and VALIDATION. D2. Existing LyricsTimeline, artworkFrostTexture and SpotifyRepository: reuse timing, frost and Spotify integration. D3. LRCLIB publishing contract: confirmed https://lrclib.net/docs.md; SHA-256 proof of work and single-use publishing token. D4. Firebase project pudinzinho (841040865805): Google provider, Android app, Firestore in southamerica-east1; rules deployed, unauthenticated reads 403; billing disabled, no backend. D5. Credential Manager 1.6.0, googleid 1.2.1: Google account chooser. D6. @firebase/rules-unit-testing 6.0.0 and firebase 13.4.0: development-only emulator tests. D7. Android AudioManager, AudioDeviceInfo and AudioPlaybackCallback platform APIs: route/format/stream state for latency; existing platform, no dependency.
- Sub-tasks:
    - 10 Preserve instrumental boundaries in lyric timing - InDevReview
        - Reproduce lost Enhanced LRC empty/end markers and late final-line fill. Preserve explicit vocal ends/rests, derive unmarked final-line cadence from nearby timestamped verses instead of track duration or a universal rate, and add core/player regression coverage. Verify required checks and adb capture, document estimated endings, append history and publish the review fix to the existing PR under the user's preceding upload instruction.
        - Dependencies: Existing LrcParser, LyricsTimeline, PlayerScreen, JUnit4 and Compose tests; confirmed by source inspection. No new dependency.
        - Technology and module changes: Changed :core lyric parsing/timeline and :app regression fixtures; existing stack only. README/design guide document end markers and local cadence estimates.
        - Definition of done:
            - [x] Explicit rests/end markers stop vocal fill and survive parsing; seeks/offsets retain correct progress.
            - [x] Unmarked final-line fallback uses nearby cadence without stretching across the whole outro; word spans retain explicit timing.
            - [x] Checks, screenshot and docs/history recorded; task returned to InDevReview.
    - 9 Publish validated implementation to PR 7 - InDevReview
        - User requested upload to the existing PR. Check ignored/sensitive paths, preserve configured Git identity, include reviewed UI evidence, commit code and docs with sign-off, rebase on latest origin/main, push the existing branch and update the PR description using GIT_STANDARDS. Verify remote head and CI start.
        - Dependencies: Existing Git/GitHub CLI authentication, PR 7 and completed sub-tasks 7/8; confirmed by git/gh inspection. No new dependency.
        - Technology and module changes: None; add existing adb captures under the design-guide screenshots folder for remote review.
        - Definition of done:
            - [x] Signed-off implementation/docs prepared for PR 7; latest main is already contained, UI evidence versioned and final PR description prepared. Push and remote verification follow this documentation commit.
    - 8 Cross-phone sync recovery and separate Home cards - InDevReview
        - Trace Google/Spotify refresh and Firestore transfer; add regression coverage for independent failures, preserve cached data, and render each partner recap in a separate full-width Home card. User confirmed both weekly recap and shared likes must sync through Firebase. Add bounded, atomic URI-only shared-like snapshots and owner-validated rules. Validate device behavior and screenshots; update README, PROJECT_CONTEXT and Firebase sync documentation.
        - Dependencies: See D1, D2 and D4; existing GoogleAuth, RecapCloudStore and ListeningHistoryStore. No new dependencies.
        - Technology and module changes: Added :app SharedLikesCloudStore using existing Firebase REST/OkHttp, SharedLikesStore and GoogleAuth; changed recap orchestration, Home cards and firestore.rules. Schema: sharedLikes/{spotifyId}/parts/{manifest|000..099}, atomic versioned snapshots of at most 50,000 URIs split into 500-track parts; new data scope confirmed by user request. No new technology or billing.
        - Definition of done:
            - [x] A failed Spotify refresh or peer download does not prevent own cached observations uploading.
            - [x] Home presents separate recap cards and recoverable sync status.
            - [x] Regression checks, screenshots, docs and history recorded; live two-phone limits stated.
    - 1 Player layout and mini-player gestures - InDevReview
        - Fixed header, bottom overlay controls (5 s idle or downward scroll hide, upward reveal), directional mini-player skips.
        - Dependencies: See D1 and D2.
        - Technology and module changes: Changed :app player/components/navigation UI; no new technology.
        - Definition of done:
            - [x] Header stays fixed; controls obey timeout and scroll directions; swipes invoke correct callbacks.
    - 2 Lyrics fill and share frost - InDevReview
        - Timestamp progress with blank gaps, progressive fill and shine in bundled typography, static frost for exported cards.
        - Dependencies: See D1 and D2.
        - Technology and module changes: Changed :core timing and :app player/share rendering; native APIs only.
        - Definition of done:
            - [x] Lines and blank placeholders fill between timestamps; exported images use artwork frost.
    - 3 Lyrics contribution - InDevReview
        - LRCLIB add/review/submit with validation, retained drafts and explicit result states.
        - Dependencies: See D1 and D3.
        - Technology and module changes: Changed :app lyrics repository/state/player; no new dependency.
        - Definition of done:
            - [x] Reviewed lyrics publish through the tested LRCLIB contract; real public submission not exercised.
    - 4 Weekly recap and Google sync - InDevReview
        - Google setup via Credential Manager, Firebase Auth REST session in isolated SecureStore, Firestore rules and incremental sync; clock-skew checkpoint deferral added test-first.
        - Dependencies: See D1, D2, D4, D5 and D6.
        - Technology and module changes: Changed :core account policy and :app auth/Spotify/home/settings/state; Firestore rules/config; no server or billing.
        - Definition of done:
            - [x] Home shows weekly tracks/artists for both accounts with coverage information; six emulator rule tests pass.
    - 5 Validation and developer handoff - InDevReview
        - VALIDATION checks, screenshots, README/PROJECT_CONTEXT, firebase_sync subdoc, policy report and history.
        - Dependencies: Sub-tasks 1–4.
        - Technology and module changes: None.
        - Definition of done:
            - [x] Checks and screenshots recorded, docs current; PR #7 CI run 47342600379 fully green.
    - 6 UI polish from review - InDevReview
        - Two-row player header (dedicated title, artist, album, no lyrics source), follow pill moved out of the header, frosted controls, swipe left = next and right = previous, compact scroll-hiding library header, per-card ArtworkAccent lighting, redesigned WeeklyRecapPanel, NavigationSmokeTest scroll guard, design guide.
        - Dependencies: See D1 and D2.
        - Technology and module changes: Added ArtworkAccent.kt and .docs/DesignSystem/design_guide.md; changed :app UI; no new dependency.
        - Definition of done:
            - [x] Lint, builds and targeted UI tests pass; `library-per-card-colors.png` inspected; pushed in b993aec.
    - 7 Audio-synced lyric glow, opaque controls and accent fill - InDevReview
        - Make the media control card more opaque; drive the shine from a per-frame clock using real playback, speed and audio output latency; color passed letters in a vivid accent distinct from unfilled text.
        - Dependencies: See D1, D2 and D7.
        - Technology and module changes: Added :core AudioOutputLatency (route/encoding/buffer latency model), Enhanced LRC word spans, LyricsTimeline.charProgress and PlaybackAnchor.audiblePositionAt; added :app AudioOutputMonitor; speed preserved across seeks and Web API RTT compensation; seekbar ticker 250 ms. No new dependency.
        - Definition of done:
            - [x] :core tests for latency, word spans, vocal cadence and audible position pass (:core:test).
            - [x] AudioOutputMonitor, container/ViewModel wiring, speed preservation and deterministic RTT compensation tests compiled.
            - [x] rememberLyricAccent, FillingLyricText charProgress/accent/isPastLine, PlayerScreen frame clock, audio profile wiring, 100 ms offset steps and opaque controls (78% dark, 84% light).
            - [x] Accent-fill UI test, :app unit/lint/builds, full emulator run and screenshots inspected.
            - [x] Docs and history updated; developer handoff. No git action requested in the resumed session.

## Validation progress

- Sub-task 10: user reported instrumental outros across most tracks. Five core regressions reproduced lost end/rest markers and fixed-rate outro drift; 44 core tests and 18 app unit tests pass. Lint, debug/test/release builds and all 94 instrumented tests pass on API 37; 15 PNG exports verified. [adb outro capture](../DesignSystem/Screenshots/player_instrumental_outro.png) inspected. Exact live-song/audio-route validation remains unavailable; line-only endings remain estimates. Skills: android-cli and testing-setup. README, PROJECT_CONTEXT and design guide updated.

- Earlier checks passed 2026-12-04 (policy audit `.scratch/play_policy_insights_00ce4fd8-657e-4f12-9379-e8bb8680f254/compliance_report.md`, no published Play listing available): :core:test, :app:testDebugUnitTest, :app:lintDebug, debug/test/release builds, full connected suite.
- Review fixes: CI failures were NavigationSmokeTest (scroll) and PlayerBehaviorTest (header height); both fixed. PR #7 run 47342600379 passed signing-checks, build and ui.
- Setup screenshots `google-setup-initial.png` inspected; connected and error captures showed the launcher (not the card), so those states are covered by AccountSetupUiTest only.
- Sub-tasks 7/8 final checks passed: :core:test, :app:testDebugUnitTest, :app:lintDebug, assembleDebug/assembleDebugAndroidTest/assembleRelease; full device suite 93/93 on API 37; 15 exported PNGs verified. RTT tests use an injected monotonic clock and cover playing/paused/capped/clamped behavior. Eight Firestore emulator tests pass, including two simulated phone identities and shared-like removals. Production rules dry-run and deployment passed 2026-12-04; permanent APK signing SHA-1 verified.
- adb captures inspected: [Player accent and controls](../../.local/player-sync-review/player-accent-controls.png), [Home sync status](../../.local/player-sync-review/home-partner-cards.png), [Separate partner cards](../../.local/player-sync-review/home-recap-partners.png). Screenshot fixture reruns passed.
- Docs: README, PROJECT_CONTEXT, TECH_STACK, design guide and Firebase sync subdoc updated; relative links, 120-line limits and diff whitespace checked. [Play policy report](../../.scratch/play_policy_insights_bd9877b3-f92a-43c0-b9a7-f16718d2d9d6/compliance_report.md): current app audited; broad-distribution account erasure/foreground-service declaration follow-ups remain. Skills: antigravity-cli, android-cli, testing-setup, firestore-rules-creation and play-policy-insights.
- Not exercised: live Spotify authorization/playback, real Google sign-in, real public LRCLIB publication, two-phone Firebase sync, and Bluetooth or other real audio routes for the latency model.

## Next steps

- Subsequent source upgrade: [Unison and LRCLIB word timing](unison_word_timing_task_state.md) replaces the earlier estimated-vocal-cadence display with source word timing and honest line fallback; this record retains the prior review/check history.

- Codex resumed 2026-12-04: complete sub-task 7 using the existing dependencies, add accent/offset UI regression coverage, inspect audio monitoring assumptions, run VALIDATION and capture adb screenshots. Preserve unrelated work; no git mutations requested in this session.

- Developer review: install the signed debug APK on both phones, verify Google/Spotify account mapping, tap “Sincronizar agora”, check both weekly recaps and the “Nossas” intersection, and evaluate lyric timing on actual audio routes. Only developer approval moves this task to Done. User subsequently requested publishing the changes to [PR 7](https://github.com/KindermanBarros/Pudinzinho/pull/7); signed-off code/docs and versioned screenshots are included in this handoff.
- Windows tools: JAVA_HOME C:/Program Files/Android/Android Studio/jbr; Firebase emulator also needs JAVA_HOME/bin on PATH. Rules test: firebase emulators:exec --only firestore --project demo-pudinzinho "npm --prefix firebase test". Production project is pudinzinho.
- Account/cloud-data erasure is a future Play-distribution review item. Never mark Done without developer approval.
