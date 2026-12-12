# Optimized normal release delivery

Parent: [VALIDATION](../VALIDATION.md). 2026-12-07 America/La_Paz.

- Existing optimization.enable=true on AGP 9.5.3 already enables R8 and resource shrinking. No ProGuard rule or optimization flag was loosened.
- Release now uses the existing permanent signing configuration. Builds requesting PUDINZINHO_REQUIRE_FIXED_SIGNING still require the configured key. Local output app-release.apk passed apksigner against the pinned SHA-1.
- CI separately verifies/uploads debug and release. The publication job downloads pudinzinho-release and copies app-release.apk, replacing its previous selection of the debug APK. R8 mapping files are retained with validation reports.
- Core/app JVM tests, lintRelease and assembleRelease passed with permanent signing required. The release manifest is not debuggable, its mapping identifies the R8 compiler, and its APK retains all four existing native ABIs.
- Static workflow checks verified that the release publication job contains no debug APK reference and that release signature verification precedes upload. git diff --check passed for the touched configuration/docs.
- Existing version, accounts, Firebase and pending feature/UI-repair changes were preserved. The normal app remains universal; the Lite's ARM64 default is device-specific and was not imposed on this app.
- No commit, push, remote Actions execution or new GitHub release was performed. Full instrumentation and live provider account authorization were not repeated for this build/signing/artifact-selection-only change.
