# Share active lyrics tab and four lines - InDevReview

- Date time: 2026-12-06 10:08 America/La_Paz
- Task objective: Share translated lyrics when the translated player page is active, and increase exported excerpts from three to four lines. Update the existing translation PR for review.
- Open questions: None.
- Shared dependencies and references: D1. Existing PlayerScreen pager, PlayerShareActions and LyricCardSharing Canvas/FileProvider exporter; confirmed in :app sources. D2. Existing Compose/JUnit4 instrumented tests, bitmap assertions and AndroidJUnitRunner; no new dependencies.
- Sub-tasks:
    - 1 Reproduce sharing requirements - InDevReview
        - Add instrumented tests that intercept the real share chooser and compare exported PNGs against four-line original/translated cards from the active page. Run against current behavior and confirm failures.
        - Dependencies: See D1, D2
        - Technology and module changes: Changed :app UI tests only; no dependency changes.
        - Definition of done:
            - [x] Both requested behaviors have failing regression coverage.
    - 2 Implement selected-page sharing and extra line - InDevReview
        - Pass the active page's lyrics to the existing share action and extend its excerpt limit to four, preserving track matching, blank-line boundaries, character cap, artwork and credits.
        - Dependencies: See D1, D2; sub-task 1
        - Technology and module changes: Changed existing :app player/share UI only.
        - Definition of done:
            - [x] Original and translated PNG export tests pass with four lines.
    - 3 Validate, document and update PR - InDevReview
        - Run required JVM, lint, build and device checks; inspect exported card and adb screenshot. Update README/context, append history and hand off as InDevReview in PR #8.
        - Dependencies: See D1, D2; sub-task 2
        - Technology and module changes: None
        - Definition of done:
            - [x] Checks pass, screenshots inspected and PR updated with review evidence.


- Validation: Both new PNG tests failed on the previous behavior and passed after the two production changes. Full checks passed: 94 JVM tests, 148 Android tests, lint, debug/test/release builds and 18 PNG exports. Original/translated four-line cards and a fresh adb screenshot were visually inspected. Tests intercept the chooser; delivery in external apps, real ML Kit model quality and real Spotify accounts were not exercised. Unchanged Firestore checks were not repeated.
- Review: https://github.com/KindermanBarros/Pudinzinho/pull/8. Skills applied: android-cli, testing-setup.
