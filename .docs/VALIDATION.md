# VALIDATION — Pudinzinho

Run from the repository root. Use gradlew.bat on Windows and gradlew elsewhere.

- Unit: `./gradlew.bat :core:test :app:testDebugUnitTest`
- Lint: `./gradlew.bat :app:lintDebug`
- Build: `./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`
- Device: `./gradlew.bat :app:connectedDebugAndroidTest`
- Firestore rules (emulator, never against `pudinzinho`): `firebase emulators:exec --only firestore --project demo-pudinzinho "npm --prefix firebase test"` (requires JDK 21+ with `JAVA_HOME/bin` on `PATH`)

Core tests cover lyrics, contribution validation, weekly recap, Google account policy, and playback refresh policy. App HttpTest covers HTTP behavior. Instrumented suites cover Spotify login, Google auth, account setup, recap cloud sync, listening history, callbacks, music API, callback launch, music catalog, navigation, lyrics translation swipe/seek, active-page four-line sharing and screenshots. Insights coverage includes bounded import/coalescing/cooldown, owner-change protection, shared observation leases, background notification Stop, and stable Recents through icon changes. Artwork tests cover provider headers, exact matching, one-second pacing, persistent positive/negative/server caches, shared album bitmaps and stale-cover removal on track changes. RoomMusicCacheTest uses real SQLite and private test files to verify 1,000-track/cover capacity, LRU/byte limits, recreation/offline reuse, downsampling, corrupt/missing/orphan recovery and unavailable-storage fallback. Sources are under core/src/test, app/src/test, app/src/androidTest and firebase/.

Assert document content after lyric cleanup, cached artwork reuse, and visible SDK card actions. Scroll off-screen elements into view before assertions; select the local-history tab before filtering it.

Use JUnit 4 and observable behavior; mirror production packages. MockWebServer and Compose test dependencies exist. Do not assume MockK or Turbine is installed. Runner: AndroidJUnitRunner.

Validate real Spotify authorization, playback and reconnection on device. UI tasks require Android CLI or adb screenshots. CI checks screenshot artifacts through scripts/verify-screenshots.py.

For documentation-only changes, check relative links, anchors, template placeholders and line limits. No build is required; documentation checks do not prove runtime stability. Report checks not run.

Dependencies: [TECH_STACK](TECH_STACK.md).
