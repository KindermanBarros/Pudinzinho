# TECH_STACK — Pudinzinho

Snapshot of the current working tree, including existing uncommitted changes.

| Item | Value | Source |
|---|---|---|
| Gradle | 9.6.0 | gradle/wrapper/gradle-wrapper.properties |
| AGP | 9.5.3 | gradle/libs.versions.toml |
| Kotlin JVM / Compose / serialization plugins | 2.2.21 | gradle/libs.versions.toml |
| Compose BOM | 2025.10.01 | gradle/libs.versions.toml |
| Navigation 3 | 1.0.0 | gradle/libs.versions.toml |
| Daemon JDK / core toolchain / app Java target | 17 | gradle/gradle-daemon-jvm.properties and module build files |
| App namespace / applicationId | com.kinderman.pudinzinho | app/build.gradle.kts |
| min / target / compile SDK | 26 / 37 / 37 | app/build.gradle.kts |
| versionCode / versionName | 6 / 0.1.5 | app/build.gradle.kts |
| Spotify App Remote | 0.8.0 local AAR | app/libs |
| EdgeTTS GGML/GGUF (`libedgetts.so`) | Minimal `romara-labs/CrispASR` fork (MIT), NDK `27.2.12479018`, CMake `3.22.1` (`arm64-v8a`, `x86_64`) | app/src/main/cpp/edgetts |
| Media3 ExoPlayer & Session | 1.11.1 | gradle/libs.versions.toml |

Dependencies and exact versions: [catalog](../gradle/libs.versions.toml). Scopes: [app build](../app/build.gradle.kts), [core build](../core/build.gradle.kts). Includes Material 3, Lifecycle, coroutines, serialization, OkHttp, Gson, Coil, Media3, JUnit and AndroidX test. Kokoro-82M (`Q8_0`/`F16`) and Orpheus-3B (`Q2_K`/`Q3_K_M`/`IQ4_XS` + `snac-24khz.gguf`) GGUF weights download on demand into `filesDir/tts/` with SHA-256 verification; weights are excluded from Git and APK.

Release enables minification and resource shrinking. No flavors are declared. Debug signing uses PUDINZINHO_DEBUG_KEYSTORE; PUDINZINHO_REQUIRE_FIXED_SIGNING enforces its presence. OAuth uses SPOTIFY_CLIENT_ID. Do not record credential or keystore values.

README mentions SDK 36; current build uses 37. This setup changes no build configuration.

Windows commands: `./gradlew.bat :app:assembleDebug`, `./gradlew.bat :app:assembleRelease`, `./gradlew.bat :app:installDebug`. Other systems use `./gradlew`. APK: `app/build/outputs/apk/debug/app-debug.apk`.

Checks: [VALIDATION](VALIDATION.md). Signing and setup details: [README](../README.md).

Optional Orpheus Q2_K: 1,437,127,200 model bytes + 26,323,456 SNAC bytes; pinned to [Unsloth revision](https://huggingface.co/unsloth/orpheus-3b-0.1-ft-GGUF/tree/e2b00302c46af8205f521f60016600aa25a068e6), with publisher SHA-256 in `TtsModelCatalog`. Existing GGML CPU backend supports Q2_K; no new library. Device speed and speech quality are unmeasured. AWQ/Safetensors weights cannot load through this GGUF runtime.
