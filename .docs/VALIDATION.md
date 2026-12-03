# VALIDATION — Pudinzinho

Run from the repository root. Use gradlew.bat on Windows and gradlew elsewhere.

- Unit: `./gradlew.bat :core:test :app:testDebugUnitTest`
- Lint: `./gradlew.bat :app:lintDebug`
- Build: `./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease`
- Device: `./gradlew.bat :app:connectedDebugAndroidTest`
- In PowerShell, set `$env:ANDROID_SERIAL = "emulator-5554"` before device tests; existing authentication fixtures clear app state. Verify `adb devices` and boot completion first.
- Native Orpheus sampler (Windows NDK, x86_64 emulator): `python scripts/test_orpheus_sampler.py --ndk <Android-SDK>/ndk/27.2.12479018 --serial emulator-5554`. Compiles the production sampler and tests token boundaries, text masking, sliced logits and stop tokens.

Core tests cover lyrics and playback refresh policy. App HttpTest covers HTTP behavior. Instrumented suites cover Spotify login, callbacks, music API, callback launch, music catalog, navigation and screenshots. Sources are under core/src/test, app/src/test and app/src/androidTest.

Use JUnit 4 and observable behavior; mirror production packages. MockWebServer and Compose test dependencies exist. Do not assume MockK or Turbine is installed. Runner: AndroidJUnitRunner.

Validate real Spotify authorization, playback and reconnection on device. UI tasks require Android CLI or adb screenshots. CI checks screenshot artifacts through scripts/verify-screenshots.py.

For documentation-only changes, check relative links, anchors, template placeholders and line limits. No build is required; documentation checks do not prove runtime stability. Report checks not run.

Dependencies: [TECH_STACK](TECH_STACK.md).
