# UI test repair and release - InDevReview

- Date time: 2026-12-06 00:19 America/La_Paz
- Task objective: Repair all PR #7 instrumented failures, validate every CI check, then squash into main and publish the requested release.
- Open questions: Resolved — developer confirmed release 0.1.5 on 2026-12-06 00:34 America/La_Paz. Existing v0.1.0 remains unchanged.
- Shared dependencies and references: D1. Existing JUnit4/Compose/AndroidJUnitRunner, adb emulator, GitHub Actions and PR #7; confirmed from VALIDATION, app/build.gradle.kts and workflow. No new dependencies planned. Existing manual constructor injection, fake providers/MockWebServer and Compose instrumented tests cover the failures; preserve the current stack.
- Sub-tasks:
    - 1 Diagnose and repair failing tests - InDevReview
        - Inspect the 11 CI failures, reproduce on the emulator and fix behavior or stale assertions with focused regression checks. Preserve unrelated Firebase changes.
        - Dependencies: See D1
        - Technology and module changes: Changed existing :app test or implementation code only as failures require.
        - Definition of done:
            - [x] All failed cases pass with observable behavior assertions.
    - 2 Validate and document - InDevReview
        - Run required unit, lint, build, device and rules checks; export and inspect screenshots; update relevant docs and append history when ready for review.
        - Dependencies: See D1
        - Technology and module changes: None
        - Definition of done:
            - [x] Required checks pass and task enters InDevReview.
    - 3 Integrate and release - InDevReview
        - Resolve version clarification, rebase before push, wait for green PR CI, squash merge and verify main release workflow and assets.
        - Dependencies: See D1
        - Technology and module changes: None; retain the existing confirmed 0.1.5 app/workflow configuration.
        - Definition of done:
            - [ ] Green PR squashed and requested release published.


- Validation: 145 Android tests passed (API 37 emulator), core/app JVM tests, lint, debug/test/release builds and 15 exported PNG checks passed. Firestore: 20 tests passed in the original checkout with existing unrelated rules changes. Fixed-signing Python tests: 3 passed, POSIX mode assertion unsupported on Windows; All four subsequently passed in Linux CI run 47607630712. Real Spotify account authorization/playback not exercised.
- Coordination: Isolated checkout under .scratch/ui-release-worktree; parallel ML Kit changes and existing Firebase changes excluded.
- Skills applied: android-cli, testing-setup, play-policy-insights (automated report completed; no blocking code findings).


- CI evidence: Run 47607630712 passed signing, build, all 145 API 35 Android tests and 15 PNG exports at commit 99da1ee. Squash and automatic main release are authorized; publication verification follows integration.
