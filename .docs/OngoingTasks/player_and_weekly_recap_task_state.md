# Player behavior, lyrics contributions and weekly recap - InDevReview

- Date time: 2026-12-04 08:06 America/La_Paz
- Task objective: Fixed player header, bottom auto-hiding controls, timed lyric fill, frosted sharing, mini-player gestures, reviewed LRCLIB contributions and a weekly couple recap.
- Open questions: None. User selected Google login during setup, restricted to verified member-b@example.invalid and member-a@example.invalid; database only, no backend or Blaze activation.
- Shared dependencies and references: D1. Existing Compose, coroutines, JUnit4 and AndroidX instrumented tests: UI and validation; confirmed in TECH_STACK and VALIDATION. D2. Existing LyricsTimeline, artworkFrostTexture and SpotifyRepository: reuse timing, frost and Spotify integration. D3. LRCLIB publishing contract: confirmed https://lrclib.net/docs.md and linked LRCGET challenge solver; SHA-256 proof of work and single-use publishing token. D4. Firebase project pudinzinho (841040865805): Google provider enabled, Android app registered (1:841040865805:android:2eb6f33ab8609a32ad4344), default Firestore database created in southamerica-east1 with deletion protection. Rules deployed and unauthenticated production reads verified 403. Billing disabled; no backend or Functions.
- Sub-tasks:
    - 1 Player layout and mini-player gestures - InDevReview
        - Add behavior tests, replace collapsing card with fixed metadata header and bottom overlay, hide after inactivity/downward scrolling and reveal on upward scrolling; wire directional mini-player skips.
        - Dependencies: See D1 and D2.
        - Technology and module changes: Changed :app player/components/navigation UI; no new technology.
        - Definition of done:
            - [x] Header stays fixed; controls obey timeout and scroll directions; swipes invoke correct callbacks.
    - 2 Lyrics fill and share frost - InDevReview
        - Test timestamp progress boundaries and blank gaps; draw progressive text fill and shine using bundled typography; reuse static frost rendering for exported cards.
        - Dependencies: See D1 and D2.
        - Technology and module changes: Changed :core timing and :app player/share rendering; native APIs only.
        - Definition of done:
            - [x] Lines and blank placeholders fill between timestamps; exported images use artwork frost.
    - 3 Lyrics contribution - InDevReview
        - Verify LRCLIB publishing, then implement add/review/submit with validation, cancellation-safe networking, retained drafts and explicit result states; test failures and successful publishing.
        - Dependencies: See D1 and D3; user confirmed plain lyrics and optional LRC timestamps.
        - Technology and module changes: Changed :app lyrics repository/state/player; uses existing HTTP and SHA-256 APIs, no new dependency.
        - Definition of done:
            - [x] Reviewed lyrics publish through the tested LRCLIB contract and refresh without losing drafts on failure; real public submission not exercised.
    - 4 Weekly recap - InDevReview
        - Add a Google setup step and settings account controls through Credential Manager; exchange the Google ID token with Firebase Auth REST and retain the session in an isolated SecureStore. Map each verified email to its existing Spotify account. Create and deploy Firestore rules allowing both emails to read recap observations and only the matching owner to write/delete. Sync deduplicated seven-day observations from each signed-in phone, display both accounts, and test rejected identities, failed refreshes, schema limits and ownership.
        - Dependencies: See D1, D2 and D4. D5. Credential Manager 1.6.0 (credentials and credentials-play-services-auth), googleid 1.2.1: Google account chooser; new, confirmed from Google's Maven metadata. Firebase Auth/Firestore REST use existing OkHttp; public OAuth configuration from Firebase CLI. D6. @firebase/rules-unit-testing 6.0.0 and firebase 13.4.0: development-only emulator tests, versions confirmed from npm; no production server.
        - Technology and module changes: Changed :core account policy and :app auth/Spotify/home/settings/state. Added three catalog dependencies from D5, isolated encrypted Firebase session, Firestore rules/config and database-only sync. No Cloud Functions, server or billing activation. Use a regional Firestore database in southamerica-east1 for the app's South American context.
        - Definition of done:
            - [x] Home shows actual weekly tracks/artists and both accounts with coverage information; clock-skew checkpoint deferral tested and fixed.
    - 5 Validation and developer handoff - InDevReview
        - Run VALIDATION checks, capture and inspect adb/Android CLI screenshots, update README/PROJECT_CONTEXT and append history before developer review.
        - Dependencies: Sub-tasks 1–4.
        - Technology and module changes: None.
        - Definition of done:
            - [x] Checks and screenshots recorded, docs current, task InDevReview.

## Validation progress

- Core timing/contribution/recap tests and focused emulator player/publisher/export tests passed.
- Android CLI screenshots captured and visually inspected: `.local/player-update-review/player-fill-controls.png` and `weekly-recap-fixture.png` (fixture data).
- Final checks passed 2026-12-04 06:48 America/La_Paz: :core:test (34), :app:testDebugUnitTest (18), :app:lintDebug, :app:assembleDebug, :app:assembleDebugAndroidTest, :app:assembleRelease and :app:connectedDebugAndroidTest (71 tests, zero failures).
- Updated the obsolete collapsing-header test and adjusted an existing artwork hue check to match current low-saturation Material surfaces.
- Play policy audit: `.scratch/play_policy_insights_f4a907d1-d21c-49b3-bb99-2ac2a32d634e/compliance_report.md`; no published Play listing available for comparison.
- Skills applied: android-cli, testing-setup, play-policy-insights; firestore-rules-creation guidance read for pending database integration.
- Live Spotify authorization/playback, real public LRCLIB publication and two-phone Firebase sync have not been exercised.
- Implemented sub-tasks 1–3 are InDevReview. Google setup and database sync are now implemented; final device regression, screenshots and documentation remain. Overall task stays InProgress.

## Handoff — 2026-12-04 07:41 America/La_Paz

- User requested handoff to another AI. No command sessions remain running. Do not redo the earlier player/lyrics implementation or recreate Firebase resources.
- Google setup: AccountSetupCard in Home/Settings; GoogleAuth uses Credential Manager plus Firebase REST, an isolated SecureStore namespace, verified-email policy and logout generation guard. GoogleAccountPolicy maps member-a@example.invalid to Pessoa A and member-b@example.invalid to Pessoa B. Matching Google/Spotify ownership is required before cloud writes.
- RecapCloudStore implements incremental recordedAt cursors, timestamp/document-name pagination, idempotent event hashes, 200-observation write batches, partner reads and old-observation cleanup. Tokens/emails/private profiles are not stored in Firestore.
- Latest build PASSED after the refresh-identity guard fix: :core:test, :app:testDebugUnitTest, :app:lintDebug, :app:assembleDebug, :app:assembleDebugAndroidTest and :app:assembleRelease (session 75471 collected).
- Focused tests previously PASSED: GoogleAuth initial exchange/rejection (2), AccountSetupUiTest (2), RecapCloudStoreTest (4). A newly added refresh-account-change test deliberately FAILED before the fix; its fix now compiles but that test has NOT been rerun. Full connected suite after Google integration has NOT been run.
- Six Firebase emulator tests PASSED, covering allowlist, ownership, schema/size/type constraints, timestamps, orphaned records, 200-write batches and actual REST commit/query payloads. Rules dry-run and production deployment passed. npm audit reports zero vulnerabilities after the development-only grpc-js override.
- Remaining 1: Add a regression test for potential clock skew: fetchUpdates advances a cursor even when ListeningHistoryStore discards future-dated plays. Preserve/retry those observations (e.g. defer checkpoint advancement) rather than silently losing them. This is identified by inspection, not yet reproduced or changed.
- Remaining 2: Run full connectedDebugAndroidTest, including the fixed Google refresh test. New setup content may require existing scroll tests to scroll before accessing controls; verify rather than weakening assertions. Keep device runs sequential.
- Remaining 3: Capture and inspect Android CLI/adb screenshots of the new Google setup and connected/error states. Existing .local/player-update-review screenshots predate Google setup. Real Google sign-in and two-phone production sharing have not been exercised; do not claim they passed.
- Remaining 4: Generate the updated Play policy report from .scratch/play_policy_insights_00ce4fd8-657e-4f12-9379-e8bb8680f254 (workers, aggregation and both critic JSONs complete). Account/cloud-data erasure is a future Play-distribution review item, not implemented in this private-app task.
- Remaining 5: Update README, PROJECT_CONTEXT and a linked Firebase setup subdoc; remove stale authentication-pending statements, document account mapping/schema/retention/OAuth config and final validation. Update VALIDATION with Firebase emulator commands. TECH_STACK already records the new dependencies and grpc override. Keep doc limits and sealed rules.
- Remaining 6: Append a new history entry for Google/Firebase changes (do not read/edit history records), update final task status to InDevReview only when required checks/docs are complete, and hand to developer. Do not mark Done without developer approval. No git commit/branch/push requested.
- Windows tools: set JAVA_HOME to C:/Program Files/Android/Android Studio/jbr; Firebase emulator additionally needs JAVA_HOME/bin on PATH. Rules test command: firebase emulators:exec --only firestore --project demo-pudinzinho "npm --prefix firebase test". Production project is pudinzinho, never demo-pudinzinho.
