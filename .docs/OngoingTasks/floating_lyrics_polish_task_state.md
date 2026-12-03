# Floating lyrics and Spotify consistency - InDevReview

- Date time: 2026-12-03 16:23 America/La_Paz
- Task objective: Polish the floating lyrics window and Spotify state in PR #7, without ebook changes.
- Open questions: None; user confirmed PR #7.
- Shared dependencies and references: D1. Existing Android Views, WindowManager, App Remote, Web API, fonts and preferences; no new dependency. Sources: FloatingLyricsService, SpotifyPlayer, Theme.
- Sub-tasks:
    - 1 Window geometry and gestures - InDevReview
        - Test screen bounds, pinch scaling and edge resizing; implement draggable pudding bubble and restore geometry.
        - Dependencies: See D1.
        - Technology and module changes: app overlay UI; core geometry.
        - Definition of done:
            - [x] Geometry tests and device gesture tests pass.
    - 2 Lyrics presentation - InDevReview
        - Use app palette and title font, compact accessible controls, larger default lyrics and explicit expansion.
        - Dependencies: See D1.
        - Technology and module changes: app overlay UI and strings.
        - Definition of done:
            - [x] Instrumented screenshots and expand/minimize checks pass.
    - 3 Playback consistency - InDevReview
        - Keep SDK alive while overlay owns it, consume SDK events and use guarded API fallback with retry backoff.
        - Dependencies: See D1.
        - Technology and module changes: app player, service and ViewModel.
        - Definition of done:
            - [x] Build, tests and lint pass; document physical Spotify checks still required.

- Validation: CI run 83 (dd20347) passed core/app unit tests, lint, debug/release APK builds, Android-test compilation and fixed-signature verification. All 42 instrumented tests passed on Android 15; seven PNG exports passed verification. Visually inspected default, expanded, bubble and light-theme captures. Standalone local core validation also passed all 16 tests; local Android CLI/device setup remained unavailable.
- Developer follow-up: validate real Spotify authorization, pause/seek/track changes, reconnection and overlay interactions over other apps on physical devices. No ebook files or dependencies changed. No merge or release.
- Evidence: https://github.com/KindermanBarros/Pudinzinho/actions/runs/47193589192 ; screenshots artifact 15770221054.
