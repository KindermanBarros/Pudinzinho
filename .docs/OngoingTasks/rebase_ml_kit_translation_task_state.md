# Rebase ML Kit translation and open PR - InDevReview

- Date time: 2026-12-06 09:37 America/La_Paz
- Task objective: Capture the other agent's ML Kit lyrics translation, rebase only its new changes onto origin/main and open a new reviewable PR.
- Open questions: None; preserve the existing translation behavior and app version 0.1.5.
- Shared dependencies and references: D1. ML Kit Translation 17.0.3 and Language Identification 17.0.6; confirmed existing agent selections in TECH_STACK and Google Maven references. D2. Existing Compose/JUnit4/AndroidJUnitRunner and manual constructor injection; validation commands in VALIDATION. No additional dependencies planned.
- Sub-tasks:
    - 1 Isolate and rebase translation - InDevReview
        - Snapshot only translation production/test/dependency/docs files, commit on the prior PR head, then rebase that new commit onto the squash in origin/main. Preserve Firebase and already-merged UI test edits in the original checkout.
        - Dependencies: See D1, D2
        - Technology and module changes: Added ML Kit dependencies to :app as selected by the other agent; no new decisions.
        - Definition of done:
            - [x] PR diff contains only translation and its documentation on current main.
    - 2 Validate rebased work - InDevReview
        - Run JVM tests, lint, debug/test/release builds and instrumented tests; capture and inspect emulator screenshots. Correct only integration failures needed to make the rebased feature reviewable.
        - Dependencies: See D1, D2
        - Technology and module changes: None
        - Definition of done:
            - [x] Required checks pass; document any unavailable real-model/account validation.
    - 3 Document and publish PR - InDevReview
        - Update relevant docs, append history and hand off as InDevReview; fetch/rebase before pushing the lab branch and open a PR against main using the project template.
        - Dependencies: See D1, D2
        - Technology and module changes: None
        - Definition of done:
            - [x] New PR URL available with validation evidence and limitations.

- Validation evidence: 94 JVM tests and 146 Android tests passed; lint, debug/test/release builds passed; 16 PNG exports verified. The translated player was captured through adb and visually inspected. Unit/UI translation tests use injected output; first model download and real translation quality were not exercised. Firestore unchanged, so rules tests were not repeated.
- Rebase: only the translation snapshot was rebased from 0298ab1 onto main bc3e21d. Corrected two timing-label assertions, added swipe/seek screenshot coverage and removed a duplicate cancellation call. Original checkout and Firebase work preserved.
- Skills applied: android-cli and testing-setup.

- Pull request: https://github.com/KindermanBarros/Pudinzinho/pull/8 — base main, branch lab/ml-kit-lyrics-translation-pr; open for developer review.
