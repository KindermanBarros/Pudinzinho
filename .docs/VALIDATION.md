# VALIDATION — Pudinzinho

Run from the repository root. Use gradlew.bat on Windows and gradlew elsewhere.

- Unit: `./gradlew.bat :core:test :app:testDebugUnitTest`
- Lint: `./gradlew.bat :app:lintDebug`
- Build: `./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`
- Device tests: emulator only. Build the debug/test APKs, then use the three explicit emulator commands below. CI may use `:app:connectedDebugAndroidTest` on its isolated emulator.
- Firestore rules (emulator, never against `pudinzinho`): `firebase emulators:exec --only firestore --project demo-pudinzinho "npm --prefix firebase test"` (requires JDK 21+ with `JAVA_HOME/bin` on `PATH`)

Core tests cover lyrics, contribution validation, weekly recap, Google account policy, and playback refresh policy. App HttpTest covers HTTP behavior. Instrumented suites cover Spotify login, Google auth, account setup, recap cloud sync, listening history, callbacks, music API, callback launch, music catalog, navigation, lyrics translation swipe/seek, active-page four-line sharing and screenshots. Insights coverage includes bounded import/coalescing/cooldown, owner-change protection, shared observation leases, background notification Stop, and stable Recents through icon changes. Artwork tests cover provider headers, exact matching, one-second pacing, persistent positive/negative/server caches, shared album bitmaps and stale-cover removal on track changes. RoomMusicCacheTest uses real SQLite and private test files to verify 1,000-track/cover capacity, LRU/byte limits, recreation/offline reuse, downsampling, corrupt/missing/orphan recovery and unavailable-storage fallback. Sources are under core/src/test, app/src/test, app/src/androidTest and firebase/.

Use JUnit 4 and observable behavior; mirror production packages. MockWebServer and Compose test dependencies exist. Do not assume MockK or Turbine is installed. Runner: AndroidJUnitRunner.

Validate real Spotify authorization, playback and reconnection on device. UI tasks require Android CLI or adb screenshots. CI checks local screenshots through scripts/verify-screenshots.py.

Personal phone updates use `adb -s <phone-serial> install -r <apk>` only. Never uninstall the personal app or clear its data to install an update. Do not run Gradle connected-test tasks against the personal phone: their cleanup removes the target app. The user's instruction takes precedence over the generic device workflow.

For the existing emulator (confirm its serial with `adb devices`):

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -r com.kinderman.pudinzinho.test/androidx.test.runner.AndroidJUnitRunner
```

For documentation-only changes, check relative links, anchors, template placeholders and line limits. No build is required; documentation checks do not prove runtime stability. Report checks not run.

Dependencies: [TECH_STACK](TECH_STACK.md).

Release delivery: `./gradlew.bat :app:assembleRelease -PPUDINZINHO_REQUIRE_FIXED_SIGNING=true`; verify app/build/outputs/apk/release/app-release.apk against the pinned SHA-1. After build and UI validation, the release job builds and verifies the signed APK locally and attaches it with the R8 mapping only to a draft. The main-only release job restores private inputs after validation. Confirm that missing or invalid input stops the job, and that no public artifact transfer or publication occurs.

[Optimized normal release validation](Validation/optimized_release_validation.md).
