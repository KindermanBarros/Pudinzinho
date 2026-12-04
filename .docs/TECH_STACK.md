# TECH_STACK — Pudinzinho

Snapshot of the current working tree, including existing uncommitted changes.

| Item | Value | Source |
|---|---|---|
| Gradle | 9.9.3 | gradle/wrapper/gradle-wrapper.properties |
| AGP | 9.5.3 | gradle/libs.versions.toml |
| Kotlin JVM / Compose / serialization plugins | 2.4.21 | gradle/libs.versions.toml |
| Compose BOM | 2026.06.00 | gradle/libs.versions.toml |
| Navigation 3 | 1.2.2 | gradle/libs.versions.toml |
| Daemon JDK / core toolchain / app Java target | 17 | gradle/gradle-daemon-jvm.properties and module build files |
| App namespace / applicationId | com.kinderman.pudinzinho | app/build.gradle.kts |
| min / target / compile SDK | 26 / 37 / 37 | app/build.gradle.kts |
| versionCode / versionName | 6 / 0.1.5 | app/build.gradle.kts |
| Spotify App Remote | 0.8.0 local AAR | app/libs |

Dependencies and exact versions: [catalog](../gradle/libs.versions.toml). Scopes: [app build](../app/build.gradle.kts), [core build](../core/build.gradle.kts). Includes Material 3, Lifecycle, coroutines, serialization, OkHttp, Gson, Coil, JUnit and AndroidX test. Record new dependency decisions here before implementation.

Release enables R8 optimization (`optimization { enable = true }`). No flavors are declared. Debug signing uses PUDINZINHO_DEBUG_KEYSTORE; PUDINZINHO_REQUIRE_FIXED_SIGNING enforces its presence. OAuth uses SPOTIFY_CLIENT_ID. Do not record credential or keystore values.

Current build and README target SDK 37.

Windows commands: `./gradlew.bat :app:assembleDebug`, `./gradlew.bat :app:assembleRelease`, `./gradlew.bat :app:installDebug`. Other systems use `./gradlew`. APK: `app/build/outputs/apk/debug/app-debug.apk`.

Checks: [VALIDATION](VALIDATION.md). Signing and setup details: [README](../README.md).

Music sharing uses Android Sharesheet/FileProvider and Canvas; floating lyrics use WindowManager TYPE_APPLICATION_OVERLAY and a special-use foreground service with notification controls. No new third-party dependencies.

Player fluid artwork uses platform AGSL RuntimeShader (API 33+) followed by RenderEffect Gaussian blur; API 26-32 uses the same moving-layer/twist/Gaussian pipeline on a small CPU buffer. Native APIs only, no new dependencies. Material roles use the existing album extraction and AndroidX ColorUtils.
