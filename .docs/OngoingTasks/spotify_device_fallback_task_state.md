# Spotify device fallback - InDevReview

- Date time: 2026-12-03 18:00 America/La_Paz
- Task objective: Use an existing/recoverable SDK connection when the API has no device; avoid false device warnings and automatic authorization popups.
- Open questions: None.
- Shared dependencies and references: D1. Existing App Remote, Web API, Flow and lifecycle coroutines; no new dependencies. Sources: SpotifyPlayer, SpotifyRepository, PudinzinhoViewModel.
- Sub-tasks:
    - 1 Command routing - InDevReview
        - Test SDK-first/no-device/racing connection behavior, cancellation and real failure propagation. Add a silent bounded connection wait.
        - Dependencies: See D1.
        - Technology and module changes: app playback routing and player connection checks.
        - Definition of done:
            - [x] Routing regression tests pass.
    - 2 Integrate supported controls - InDevReview
        - Route play, positioned memory playback, pause/resume, skip, seek and queue insertion through the shared recovery path. Keep explicit user reconnection separate from automatic recovery.
        - Dependencies: See D1.
        - Technology and module changes: app ViewModel.
        - Definition of done:
            - [x] API errors appear only after available SDK fallback fails; no duplicate command execution.
    - 3 Validation and handoff - InDevReview
        - Run CI, update context/README and append history; document real Spotify device checks.
        - Dependencies: See D1.
        - Technology and module changes: documentation and existing CI checks.
        - Definition of done:
            - [x] Build, tests and lint pass; task enters developer review.

- Validation: CI run 115 on d501b2a passed unit tests, lint, debug/release builds, signature checks and all 55 Android 15 instrumented tests. Thirteen PNG captures exported. SDK routing includes eight unit regression cases; album palette includes four core cases. Warm/cool backgrounds, embedded player actions, 56dp transparent navigation, system-bar continuity and mini-player glass captures inspected visually.
- Developer follow-up: real Spotify device availability/reconnection and physical-device overlay/notification interactions still need review. Local Android bootstrap remained unavailable; CI supplied the Android checks. No ebook changes, merge or release.
- Evidence: https://github.com/KindermanBarros/Pudinzinho/actions/runs/47221031546 ; screenshots artifact 15782241922.
