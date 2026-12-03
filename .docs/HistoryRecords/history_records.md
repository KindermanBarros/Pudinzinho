# History records — Pudinzinho

Append-only audit log of agent modifications, oldest first. Rules: [`../HISTORY.md`](../HISTORY.md).

## Set up agent documentation
**Date:** YYYY-MM-DD · **Time:** HH:MM · America/La_Paz

Created AGENTS.md, CLAUDE.md and the .docs architecture, code and git standards, project context, tech stack, validation, skills, persona, task planning and history documents from the project's sources. Recorded the modules, toolchain, checks and open questions that the project did not answer. No application code, build file or manifest was changed. Documentation checks cover unresolved placeholders, relative links and anchors, and line limits. No build or device test was run for this documentation-only change. No branch, commit or PR was created.


## Configure Pudinzinho harness
**Date time:** 2026-11-29 20:43 America/La_Paz

Added AGENTS.md, CLAUDE.md, GEMINI.md and adapted .docs from the local harness. Preserved existing application, build and documentation changes. Documented current Gradle versions and architecture. Placeholder scan, relative-file links, line limits and git diff --check passed. Existing local anchors in TASK_PLANNING were checked against its headings. Build and runtime tests were not run because this change is documentation-only. Task is InDevReview. Jira prefix: None; physical-device matrix: Pending.

## Record user-defined Git conventions
**Date time:** 2026-11-29 21:08 America/La_Paz

Updated GIT_STANDARDS.md with Feature, Bug, Docs and Infra categories, no Jira requirement for commits, and the configured global identity. Added task tracking. Diff whitespace and line-limit checks passed. Runtime tests are not required for this documentation change. InDevReview.

## Remove personal identity from harness rules
**Date time:** 2026-11-29 21:09 America/La_Paz

Removed the personal Git identity from GIT_STANDARDS.md at the user's request and corrected the task scope. Global Git configuration remains unchanged. Documentation whitespace check passed; no runtime tests needed. InDevReview.

## Reader parsing foundation (implementation checkpoint)
**Date:** 2026-11-29 · **Time:** 21:47 · America/La_Paz

Added BookSegmenter and EpubParser in :core, six JVM tests for segmentation, spine order and invalid archives, and the ongoing memories/audiobook implementation plan. Updated PROJECT_CONTEXT and recorded installed Android skills in SKILLS. Unit tests, lintDebug, assembleDebug, assembleDebugAndroidTest and assembleRelease passed. Full feature remains InProgress: catalog, positioned playback, native cards, SAF, reader UI, Kokoro and background audio are pending. Instrumented validation is running separately; no feature screenshots or real Spotify playback validation performed.

`nInstrumented validation completed successfully: :app:connectedDebugAndroidTest on Galaxy_S24_Ultra_API_37. This validates existing app flows; new reader and memory feature integration remains pending.

## Correct memory timing and retain the memory screen
**Date:** 2026-11-29 · **Time:** 22:51 · America/La_Paz

Reviewed all 60 memory timestamps against synchronized LRCLIB source lines, full excerpt continuation and recording duration using three lightweight agents. Corrected 18 starts in catalog.json, including Passenger from 131420 to 152890 ms; added regression tests and .docs/Memories/timing_audit.md. Memory taps now invoke positioned playback without navigating to Player. Core/app unit tests, lintDebug and debug/test/release builds passed. Data timing correction is InDevReview; live playback of every song is not verified. Physical device was locked during screenshot capture, so app visual verification remains pending. Did not rerun connected fixtures that clear the phone's active authorization. Skills applied: android-cli, testing-setup, spotify-api, adaptive and navigation-3. Full reader implementation remains InProgress.


## Accept and commit memories feature
**Date:** 2026-11-29 · **Time:** 23:02 · America/La_Paz

Developer tested memories successfully and approved completion. Marked catalog/cards/playback sub-tasks Done, removed generated transcription/enrichment/audit scratch JSON and unusable lock-screen capture, and prepared the memories-only signed-off commit. Preserved original card images, offline album art, signing files and unfinished reader sources. Previous unit, lint and debug/test/release build checks passed; no production code changed during cleanup. Reader remains InProgress.

Closeout validation: memory-only staging excludes BookSegmenter/EpubParser source and tests; signing material remains ignored.

## Shared GGML/GGUF EdgeTTS Infrastructure (Kokoro-82M + Orpheus-3B)
**Date:** 2026-11-30 · **Time:** 02:10 · America/La_Paz

Implemented unified native C++ GGML/GGUF runtime `libedgetts.so` (`app/src/main/cpp/edgetts/`) supporting Kokoro-82M (with pure-C++ PT-BR G2P) and Orpheus-3B (dual `talker.*` and `llama.*` GGUF layouts + SNAC 24 kHz + baked-in zero-shot voice cloning), alongside `EdgeTtsBridge`, `TtsModelManager` (R2 primary + Hugging Face SHA-256 fallback), `ThermalScheduler`, `OpusAudioCache`, `TtsPlaybackController`, `AudiobookMediaService`, `TtsBenchmarkRunner`, and `TtsBenchmarkScreen`. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and `:app:assembleRelease`; `connectedDebugAndroidTest` and emulator screenshots could not run because `emulator-5554` did not register on `adb`.

## Leituras Ebook/Audiobook Reader & Zero-Gap EdgeTTS Pipeline
**Date:** 2026-11-30 · **Time:** 05:30 · America/La_Paz

Completed the **Leituras** ebook & audiobook reader (`LibraryBooksScreen`, Kindle-inspired `ReaderScreen`, `PudinzinhoViewModel`, `PudinzinhoApp`) and connected it to `TtsPlaybackController`'s thermal-aware zero-gap sentence lookahead queue (`AudiobookSentencePlanner`, `PcmAudioEncoder.appendSilence`) and `AudiobookMediaService` (`MediaSessionService`). Added `BooksReaderUiTest` and dynamic GGML backend reporting in `edgetts_jni.cpp`. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, `:app:connectedDebugAndroidTest` on `Galaxy_S24_Ultra_API_37`, and `scripts/verify-screenshots.py` (7 PNGs).

## Icon-Only Bottom Bar, Resumable Orpheus/Kokoro Downloads & Android Book Import Fixes
**Date:** 2026-11-30 · **Time:** 08:38 · America/La_Paz

Removed text labels from `NavigationBar` in `PudinzinhoApp.kt` (keeping `contentDescription` for accessibility). Added a dedicated no-call-timeout `downloadHttp` client in `PudinzinhoApplication.kt`, `.part` staging with HTTP `Range` (`206`) resume, exact Hugging Face byte sizes, disk-space checks, throttled MB/percentage progress, and cancellation in `TtsModelManager.kt`, `PudinzinhoViewModel.kt`, and `TtsBenchmarkScreen.kt`. Fixed Android `ExpatDocumentBuilderFactory` `DOCTYPE` crashes, HTML entities, percent-encoded hrefs, and `<div>` paragraphs in `EpubParser.kt`, plus SAF query guards, PDF rejection, `windows-1252` fallback, and auto-open on import in `BookRepository.kt` and `PudinzinhoViewModel.kt`. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, `:app:connectedDebugAndroidTest` on `Galaxy_S24_Ultra_API_37`, `scripts/verify-screenshots.py`, and live emulator screenshot inspection.

## Clause-Level Speech Chunking, Strict Lookahead & Orpheus FT/Token Cap
**Date:** 2026-11-30 · **Time:** 08:55 · America/La_Paz

Added breath-clause chunking (`<= 180` chars) and strict on-demand lookahead (`1` clause for Orpheus, `1–2` for Kokoro, pausing background synthesis when paused) in `TtsPlaybackController.kt`, plus automatic EN/PT voice selection in `PudinzinhoViewModel.kt`. Added proportional `max_audio_tokens` + 8-super-frame repetition guard in `orpheus.cpp`, switched `orpheus-q3_k_m` to `unsloth/orpheus-3b-0.1-ft-Q3_K_M.gguf` with exact byte-size validation in `TtsModelManager.kt`, and replaced indeterminate `LinearProgressIndicator`s in `BooksScreens.kt` and `TtsBenchmarkScreen.kt` to eliminate `setRequestedFrameRate(NaN)` spam. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, `:app:connectedDebugAndroidTest` on `Galaxy_S24_Ultra_API_37`, and `scripts/verify-screenshots.py`.

## 2-Phrase Sliding Lookahead & GGML `-O3` + `dotprod+fp16` Startup Latency Fix
**Date:** 2026-11-30 · **Time:** 09:22 · America/La_Paz

Forced `-O3 -DNDEBUG` and `armv8.2-a+dotprod+fp16` on all GGML targets in `app/src/main/cpp/edgetts/CMakeLists.txt` (fixing `-O0` Debug kernel builds). Added `preferFastWav` fast-start `.wav` and non-blocking `encodeOggOpus` in `OpusAudioCache.kt`, `80`-char first-clause splitting, 2-phrase sliding lookahead (`maxAhead = 2`), `engineMutex` + `warmUp` pre-loading in `TtsPlaybackController.kt`, and chapter-aware bookmark sync in `PudinzinhoViewModel.kt` / `PudinzinhoApp.kt`. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, `:app:connectedDebugAndroidTest` on `Galaxy_S24_Ultra_API_37`, and `scripts/verify-screenshots.py`.

## Organize commits and prepare 0.1.5 release on PR #6
**Date:** 2026-11-30 · **Time:** 09:41 · America/La_Paz

Trimmed unused non-Android GGML backend directories from pp/src/main/cpp/edgetts/ggml/, added ndroid-actions/setup-android@v3 (NDK 27.2.12479018 and CMake 3.22.1) to the ui job in .github/workflows/android.yml, updated docs/releases/0.1.5.md and .docs/OngoingTasks/memories_reader_task_state.md, and organized the Leituras reader, shared GGML/GGUF EdgeTTS engine, and icon-only navigation bar into atomic signed-off commits for PR #6.

## Continuous paragraph-aligned audiobook narration and reader highlight
**Date:** 2026-11-30 · **Time:** 11:01 · America/La_Paz

Refactored AudiobookSentencePlanner and TtsPlaybackController so paragraphs are the smallest reader/playback unit without comma splits, added PcmAudioEncoder.trimEdges and sample-accurate 24 kHz WAV transitions for continuous audio, and updated ReaderParagraphText in BooksScreens.kt to highlight and tap-select entire paragraphs.

## Fix player stops at period splits in large paragraphs
**Date:** 2026-11-30 · **Time:** 11:53 · America/La_Paz

Raised GGML graph node capacity to 131072 in kokoro.cpp, added PcmAudioEncoder.applyMicroFade and stitchSegments in OpusAudioCache.kt, and refactored TtsPlaybackController.kt to synthesize safe <=200-char sentence units with bisect fallback, stitch each paragraph into one single WAV MediaItem, auto-resume ExoPlayer from STATE_ENDED/STATE_IDLE, and buffer 25s of audio ahead.

## Add whole-book pre-render mode, progress/ETA notifications, and back-to-back streaming generation
**Date:** 2026-11-30 · **Time:** 13:29 · America/La_Paz

Added EtaTracker in :core, ProgressNotificationHelper and TtsBackgroundTaskService (dataSync, ndroid:exported="false", POST_NOTIFICATIONS on API 33+), persistent ilesDir/books/<bookId>/audio/ storage in OpusAudioCache, preRenderBook/cancelPreRender and back-to-back paragraph generation in TtsPlaybackController, and progress + ETA UI in TtsBenchmarkScreen, LibraryBooksScreen, and ReaderScreen.

## Speed up Orpheus inference, track granular TTS progress, and lock UI during generation
**Date:** 2026-11-30 · **Time:** 15:09 · America/La_Paz

Optimized Orpheus-3B native inference in `app/src/main/cpp/edgetts/` (`gguf_loader.cpp` read-only `mmap` avoiding zram thrashing, `orpheus.cpp` persistent `ggml_threadpool_t`, 5.4x `vocab_slice_start` `output_w` slice, stack top-K sampler, `-pt` speaker fix, `progress_permille` + `abort_requested`, and 4-core big-core cap in `ThermalScheduler.kt`), added granular intra-paragraph/chapter/download percentage tracking and fixed the `TtsBackgroundTaskService` `0%` notification overwrite race, updated the pre-generate button to `"Save\nOffline"` with clean spacing in `BooksScreens.kt`, and locked paragraph creation and model/voice/speed/GPU parameters while generating across `BooksScreens.kt`, `TtsBenchmarkScreen.kt`, and `PudinzinhoViewModel.kt`. `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, `:app:connectedDebugAndroidTest` on `Galaxy_S24_Ultra_API_37`, and `scripts/verify-screenshots.py` all passed.

## Restore paragraph notifications and add compact Orpheus Q2_K
**Date:** 2026-11-30 ? **Time:** 16:14 ? America/La_Paz

Recovered agy?s interrupted task. Fixed private Media3 service discovery, retained/released the reader controller binding, surfaced connection errors, added cancellable generation progress and reader notification permission entry points, and cleared generation state on stop. Added optional pinned Orpheus-3B Q2_K + SNAC (1,463,450,656 bytes) with verified publisher SHA-256 and catalog regression. Updated README/TECH_STACK and reader state; created a ToDo task for 1B conversion, device quality/performance checks and Cloudflare distribution at the user?s request. Service regression failed before and passed after the manifest fix. Core/app unit tests, lintDebug, debug/test/release builds, all 36 connected emulator tests and screenshot verification (7 exports) pass; adb notification screenshots visually inspected. Physical-device Q2_K speed/quality and real Spotify flows were not retested; no 1B artifact converted or hosted. Current work InDevReview. Skills applied: antigravity-cli, android-cli, testing-setup, android-intent-security, huggingface-best and gguf-quantization.

## Review and complete pending Orpheus streaming fixes
**Date:** 2026-12-01 ? **Time:** 10:11 ? America/La_Paz

Reviewed remaining native sampler, longer token cap, repetition-tail/PCM fade and per-unit Orpheus playback changes at the user?s request. Fixed an excluded ten-token SNAC boundary with a failing-then-passing native NDK/emulator regression; corrected streaming paragraph totals, completion and offline-cache grouping with a failing-then-passing JVM regression. Lookahead remains bounded by distinct paragraphs and highlighting stays paragraph-based. Updated README, task state and VALIDATION, including explicit emulator selection: an earlier run selected the attached Samsung after the emulator disconnected and was stopped; authentication fixtures may have cleared its app auth state. Final core/app unit tests (18 TTS pipeline tests), lintDebug, debug/test/release builds, 36 emulator tests, native sampler tests and screenshot verification (7 exports) pass; adb notification screenshots visually inspected. Real-model speech quality, target-phone speed/thermal behavior and live Spotify flows were not validated. InDevReview. Skills applied: android-cli and testing-setup; prior model/hosting work remains tracked separately.

## Separate app release from ebook development
**Date time:** 2026-12-03 12:07 America/La_Paz

Preserved the existing commits and separated the app/Spotify/memories release at the last pre-reader implementation checkpoint. Moved the active reader plan and task tracking to the dedicated draft PR. Historical entries remain append-only. CI and device validation of the separated branches are pending.
