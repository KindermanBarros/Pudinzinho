# Floating lyrics and Spotify consistency - InAgentValidation

- Date time: 2026-12-03 16:05 America/La_Paz
- Task objective: Polish the floating lyrics window and Spotify state in PR #7, without ebook changes.
- Open questions: None; user confirmed PR #7.
- Shared dependencies and references: D1. Existing Android Views, WindowManager, App Remote, Web API, fonts and preferences; no new dependency. Sources: FloatingLyricsService, SpotifyPlayer, Theme.
- Sub-tasks:
    - 1 Window geometry and gestures - InAgentValidation
        - Test screen bounds, pinch scaling and edge resizing; implement draggable pudding bubble and restore geometry.
        - Dependencies: See D1.
        - Technology and module changes: app overlay UI; core geometry.
        - Definition of done:
            - [ ] Geometry tests and device gesture tests pass.
    - 2 Lyrics presentation - InAgentValidation
        - Use app palette and title font, compact accessible controls, larger default lyrics and explicit expansion.
        - Dependencies: See D1.
        - Technology and module changes: app overlay UI and strings.
        - Definition of done:
            - [ ] Instrumented screenshots and expand/minimize checks pass.
    - 3 Playback consistency - InAgentValidation
        - Keep SDK alive while overlay owns it, consume SDK events and use guarded API fallback with retry backoff.
        - Dependencies: See D1.
        - Technology and module changes: app player, service and ViewModel.
        - Definition of done:
            - [ ] Build, tests and lint pass; document physical Spotify checks still required.

- Local validation: Gradle wrapper blocked by network access; Android CLI bootstrap failed with connection refused; no local SDK/device. CI instrumented tests export default, expanded, bubble and light-theme captures. Physical Spotify authorization/playback/reconnection remains a developer check.
