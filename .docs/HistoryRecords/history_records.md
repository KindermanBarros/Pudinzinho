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

## Separate app release from ebook development
**Date time:** 2026-12-03 12:07 America/La_Paz

Preserved the existing commits and separated the app/Spotify/memories release at the last pre-reader implementation checkpoint. Moved the active reader plan and task tracking to the dedicated draft PR. Historical entries remain append-only. CI and device validation of the separated branches are pending.

## Extend app-only music experience in PR #7
**Date time:** 2026-12-03 13:37 America/La_Paz

Added Spotify link and lyric-card image sharing, collapsed player entry, shared saved-track intersection with consented file transfer, native queue add/read and separately editable playback sequence, playlist restriction guidance, and floating lyrics with notification controls. Added API payload, pagination, snapshot and Compose interaction tests. No new dependencies, signing changes or reader files. CI Android pending; real-device Spotify, WhatsApp and overlay checks are not yet verified.

## Floating lyrics polish and Spotify playback consistency
**Date:** 2026-12-03 · **Time:** 16:23 · America/La_Paz

Polished the app overlay with the existing palette/Pixelify title font, larger lyrics, compact accessible controls, expansion, draggable pudding bubble, pinch/edge resizing and persistent bounded geometry. The service shares SpotifyPlayer state and retains an SDK lease outside the Activity; guarded API fallback, reconnection cooldown and seek revisions prevent stale playback responses. Added core geometry and instrumented gesture/playback regression tests, updated README/context/task records and screenshot verification. CI run 83 on dd20347 passed unit tests, lint, debug/release builds, fixed-signature verification and all 42 Android 15 instrumented tests; seven screenshots exported, with four overlay states visually inspected. All 16 core tests also passed locally in an isolated JVM harness. Local Android CLI/device bootstrap was unavailable; real Spotify authorization/playback/reconnection and overlays over other apps still need physical-device review. PR #7 only; no ebook implementation, merge or release.

## Artwork, unified sharing, compact controls and floating lyrics follow
**Date:** 2026-12-03 · **Time:** 17:38 · America/La_Paz

Fixed album covers using SDK retry/cache, downloadable image URIs, safe Web metadata enrichment and export-time resolution via Coil/track metadata. Reset bitmap opacity during card export. Unified PNG/song-link sharing behind an unlabeled icon; navigation uses icon descriptions, and collapsed player headers keep previous/play-pause/next. Full-popup timed lyrics highlight/follow the active verse with stable ranges, shared clock/offset and resize/seek support. X detaches the window without disabling the service; notification content/Show restores it, while Stop/settings deactivate it. Updated README, context, task records and screenshot verification. CI run 95 on be62490 passed unit tests, lint, debug/release builds, signature checks and 54 instrumented Android 15 tests; ten captures exported, with navigation, compact controls and full-popup follow visually inspected. Real Spotify and notification-to-overlay restoration on physical devices remain developer checks. Local Gradle bootstrap was unavailable; no ebook changes, merge or release.

## SDK device recovery, album glass player and next karaoke task
**Date:** 2026-12-03 · **Time:** 18:58 · America/La_Paz

Added shared SDK/Web command routing: existing SDK readiness wins over a missing API device, silent bounded recovery handles device-404 races, explicit pause intent survives reconnection, and matching stale warnings clear on SDK readiness. Cancelled recovery follows session/lifecycle teardown. Added contrast-constrained album palettes sampled off the UI thread, ambient color transitions, visible album artwork, glass mini-player, compact 56dp transparent navigation and transparent system navigation. Player sharing/settings now live inside the collapsible card without a separate top bar. CI run 115 on d501b2a passed unit tests (including eight routing and four palette cases), lint, debug/release builds, signature checks and 55 instrumented Android 15 tests; thirteen screenshots exported and relevant warm/cool/card/navigation/mini-player captures inspected. Real Spotify and physical overlay restoration remain developer checks. After this code was pushed, recorded the user's Apple Music video as a separate ToDo task for progressive word/phrase lyrics, smooth following and interval dots in both renderers; verified word-timing availability is a pending dependency, and karaoke code is not implemented in this change. Updated task states/index, README/context and this append-only log. No ebook changes, merge or release.


## Architecture reorganization, dependency upgrades, and code quality pass
**Date:** 2026-12-03 · **Time:** 21:18 · America/La_Paz

Reorganized `:app` into cohesive domain/feature subpackages under `data/` (`auth`, `network`, `preferences`, `spotify`, `lyrics`, `memories`) and `ui/` (`theme`, `components`, `navigation`, `state`, `home`, `memories`, `library`, `player`, `settings`, `share`, `floating`) with mirrored `src/test` and `src/androidTest` packages; moved `FloatingLyricsService`/`FloatingLyricsView` from `data/` to `ui/floating/`; extracted `PreferencesStore`, `MemoryCatalogRepository` (using `kotlinx.serialization`), `AppUiState`, `QueueDraft`, and `SettingsScreen`; modernized `app/build.gradle.kts` to AGP 9 DSL (`android {}`, `optimization { enable = true }`) and upgraded Kotlin (`2.4.21`), Compose BOM (`2026.06.00`), Navigation 3 (`1.2.2`), Lifecycle (`2.11.1`), Activity Compose (`1.13.0`), Serialization (`1.13.0`), Coroutines (`1.11.0`), and Gson (`2.15.0`); fixed Compose performance, KTX, manifest, and drawable lint issues; and updated `ARCHITECTURE.md`, `architecture_decisions.md`, `CODE_STANDARDS.md`, `PROJECT_CONTEXT.md`, `TECH_STACK.md`, and `README.md`. Local `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and `:app:assembleRelease` passed; `:app:connectedDebugAndroidTest` and physical Spotify device checks were not run locally.


## CI Node 24 action upgrade and cache refresh
**Date:** 2026-12-03 · **Time:** 21:35 · America/La_Paz

Upgraded `.github/workflows/android.yml` actions (`setup-android@v4`, `setup-gradle@v6`, `upload-artifact@v7`, `download-artifact@v8`) to native Node 24 versions, set `if-no-files-found: ignore` on `Upload reports`, and cleared stale Gradle cache on `fix/app-spotify-0.1.5` so Kotlin `2.4.21` plugin resolution succeeds in CI.
## Preserve callback launch intent and update Gradle
**Date:** 2026-12-03 · **Time:** 22:22 · America/La_Paz

Reviewed the existing removal of setIntent from MainActivity.onNewIntent and restored scoped ActivityScenario cleanup in CallbackLaunchTest. Included the existing Gradle 9.9.3 wrapper update and TECH_STACK entry. Marked the architecture task InDevReview with CI validation pending at the developer's request. git diff --check passed; the targeted instrumented test could not start because the sandbox blocked the Gradle cache lock. Unit tests, lint, builds, device tests, screenshots and real Spotify checks were not run for this revision.

## Player behavior, reviewed LRCLIB contributions and local weekly recap
**Date:** 2026-12-04 · **Time:** 06:48 · America/La_Paz

Replaced the collapsing player card with a fixed Pixelify header and bottom lyrics-overlay controls that hide after five idle seconds/downward scrolling and return on upward scrolling; wired right/left mini-player gestures to next/previous. Added timestamp-based glyph fill and shine with blank-gap placeholders, static shared-shader PNG export and bundled fonts. Added validated plain/optional-LRC drafts with add/review/explicit LRCLIB publishing, cancellation-safe proof-of-work, retries and refresh. Added account-scoped rolling listening history and side-by-side local weekly home stats with partial-history/estimated-minutes disclosure. Firebase CLI found project pudinzinho, enabled Firestore/Identity Toolkit APIs and registered the Android app; billing stays disabled, and no database/sync client was created because authentication/pairing is awaiting the user's decision. Updated README, PROJECT_CONTEXT, TECH_STACK, SKILLS and the ongoing task. Applied android-cli, testing-setup and play-policy-insights; read firestore-rules-creation guidance for the pending database work. Final checks passed: 34 core and 18 app unit tests, lintDebug, assembleDebug, assembleDebugAndroidTest, assembleRelease and 71 connected emulator tests. Captured and inspected Android CLI player and recap fixture screenshots under .local/player-update-review. Live Spotify authorization/playback, real public LRCLIB publication and two-phone Firebase sync were not exercised. Implemented player/contribution sub-tasks are InDevReview; overall task remains InProgress for database sync.

## Google setup, Firestore weekly recap sync and final validation
**Date:** 2026-12-04 · **Time:** 08:06 · America/La_Paz

Added Google account setup (`AccountSetupCard`, `GoogleAuth`, `GoogleAccountPolicy`), Firestore weekly recap sync (`RecapCloudStore` with clock-skew checkpoint deferral), `firestore.rules`, emulator tests, and updated `README.md`, `.docs/PROJECT_CONTEXT.md`, `.docs/WeeklyRecap/firebase_sync.md`, `.docs/VALIDATION.md`, and `.docs/OngoingTasks/player_and_weekly_recap_task_state.md`. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, `RecapCloudStoreTest` (including clock-skew regression), and `:app:connectedDebugAndroidTest` (14 verified PNGs) before the final `AccountSetupUiTest` error-state test addition; pushed to `fix/app-spotify-0.1.5` for full CI verification. Live Google sign-in, Spotify authorization/playback, and two-phone production sync could not be exercised in this environment.

## UI polish, per-card artwork lighting and design guide
**Date:** 2026-12-04 · **Time:** 09:20 · America/La_Paz

Refined `PlayerScreen` (two-row fixed header with dedicated song title, artist, album, no lyrics source label, floating follow pill, and frosted glass bottom controls), reversed `MiniPlayer` swipe directions in `CommonComponents.kt` (left=next, right=previous), added per-card `ArtworkAccent` lighting in `LibraryScreens.kt` and `MemoryFrost.kt`, made `SearchScreen` header compact and scroll-hiding, redesigned `WeeklyRecapPanel.kt`, fixed `NavigationSmokeTest` scroll guard, created `.docs/DesignSystem/design_guide.md`, and updated `README.md` and `.docs/PROJECT_CONTEXT.md`. Passed `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, and `MusicCatalogUiTest` (including `library-per-card-colors.png`); pushed to `fix/app-spotify-0.1.5` for full CI verification.

## Complete lyric glow and recover cross-phone Firebase sync
**Date:** 2026-12-04 · **Time:** 11:48 · America/La_Paz

Resumed the last agy task and preserved its uncommitted work. Completed :app frame-driven lyric glow, character/accent fill, 100 ms offsets and opaque controls using the existing :core Enhanced LRC/latency work; verified speed/RTT behavior with deterministic API tests. Recap refresh now attempts cached Firebase sync despite Spotify failures and isolates peer download errors. Added authenticated, atomic URI-only shared-like snapshots with unchanged-content checks, obsolete-part deletion, cache-safe downloads and automatic Home/library refresh. Split Home sync, coverage and each partner recap into separate cards; updated disclosures/settings, README, PROJECT_CONTEXT, TECH_STACK, design guide, Firebase sync notes and task state. All required unit/lint/debug/test/release checks pass; 93/93 device tests, 8 Firestore emulator tests, 15 exported PNGs, adb player/Home screenshot inspection, permanent APK signing, doc links/line limits and whitespace checks pass. Production Firestore rules compiled in dry run and deployed to pudinzinho. Play policy audit remains advisory with existing broad-distribution erasure/declaration follow-ups. Not exercised: live Spotify/Google auth, real two-phone sync, real audio routes or public LRCLIB publishing. Skills: antigravity-cli, android-cli, testing-setup, firestore-rules-creation, play-policy-insights. Task handed over as InDevReview; no git mutations.

## Prepare validated player and Firebase work for PR 7
**Date:** 2026-12-04 · **Time:** 12:10 · America/La_Paz

At the user's request to upload the changes to the existing PR, checked GIT_STANDARDS, the configured Git identity, ignored paths and PR 7's open head/base. Prepared a signed-off implementation commit and a separate documentation/evidence commit; copied the three already-inspected adb captures into .docs/DesignSystem/Screenshots and linked them from the design guide. origin/main is fully contained by the current branch; the required rebase/push and PR metadata refresh follow the documentation commit. Prior validation remains applicable: no production code changed during this publication step; 93 device tests, 8 Firestore emulator tests, unit/lint/builds and 15 exported PNG checks passed. Task stays InDevReview pending developer approval; live two-phone and playback limitations remain documented.

## Respect instrumental breaks and vocal endings in lyric fill
**Date:** 2026-12-04 · **Time:** 12:29 · America/La_Paz

In response to review feedback about instrumental outros, updated :core LrcParser to retain empty Enhanced LRC word markers as explicit rests/endings, preserve text before a suffix-only timestamp and emit a blank timed row after an explicit terminal marker. LyricsTimeline now estimates unmarked line duration from nearby weighted verse cadence, excluding blank rows and long gaps, instead of using a universal singing rate. Added five core regressions plus a player UI regression for the outro interval and seek target; included an inspected adb screenshot and updated README, PROJECT_CONTEXT, design guide and task state. Validation passed: 44 core and 18 app unit tests, lint, debug/test/release builds, 94 instrumented tests and all 15 exported screenshot checks. Firestore files are unchanged and were not retested for this lyric-only correction. Exact timing for lyrics without vocal-end metadata and live Spotify/audio-route behavior remain unverified; no audio voice detection was added. Skills: android-cli and testing-setup. Task returned to InDevReview; review fix prepared for existing PR 7 under the prior upload instruction.

## Prefer source word timings from Unison and LRCLIB Lyricsfile
**Date:** 2026-12-04 · **Time:** 13:14 · America/La_Paz

Added a public Spotify-track-ID Unison provider before LRCLIB, bounded payload/time/retry handling, secure TTML parsing and linked provider/curator credits in player, floating view and shared images/captions. Added safe Lyricsfile 1.0 YAML parsing with SnakeYAML 2.7 after verifying LRCLIB hasWordSync/lyricsfile in live responses; preserved explicit word/line ends and whitespace, with legacy LRC/plain fallbacks. Removed the earlier fixed/learned vocal-cadence estimates: word animation now uses source timing and line-only lyrics highlight whole verses with an explicit mode label. Updated Settings disclosure, README, PROJECT_CONTEXT, TECH_STACK, design guide, source-contract subdoc and task states; included two inspected adb captures. Validation passed: 52 core tests, 19 app unit tests, lint, debug/test/release builds including R8, 104 instrumented tests and 15 expected exported PNGs. Live payload probes parsed 102 Unison and 210 LRCLIB spans; one sampled Spotify lookup returned 404, so coverage is incomplete. Syncedlyrics was inspected for provider orchestration; no Python runtime/source was copied. No Firestore changes/tests rerun. Play policy audit completed with existing broad-distribution follow-ups; real Spotify playback, physical-phone latency and broad recording coverage remain unverified. Skills: android-cli, testing-setup, play-policy-insights. Task is InDevReview and prepared for the existing PR under prior upload authorization.

## Require M-Provider word sync
**Date:** 2026-12-05 · **Time:** 00:11 · America/La_Paz

Removed line-synced subtitle acceptance from :app MProvider so missing or malformed richsync falls through to NetEase. Added two intercepted provider/repository regressions and updated README, lyrics source contract, task index and task state. Regression reproduced before fix; both targeted emulator tests, core/app unit tests, lintDebug, debug/test/release builds and documentation link/line-limit checks passed. Full device suite, Firestore tests and live provider/Spotify checks were not rerun; no UI changes. Skills applied: android-cli and testing-setup. InDevReview.


## Probe M-Provider mobile response compatibility
**Date:** 2026-12-05 · **Time:** 00:17 · America/La_Paz

Created ignored .scratch/M-Provider_probe.py and tracked the diagnostic task. Compared the app desktop flow with Myzel394/navidrome-M-Provider-plugin commit 65686da366cbaefe92fa797574888132cf704732; current source contains no HMAC signing. Mobile HTTP-origin requests redirected to HTTPS: one successful Sweater Weather query returned 50 richsync lines and 645 segments with parser-compatible field types; subsequent token calls returned API 401. Desktop HTTP/HTTPS calls had returned unusable all-zero tokens. Python compilation passed; no production changes or Gradle/device checks. Exact matched recording, full timing bounds and audio alignment remain unverified. InDevReview.


## Update lyrics provider flow and configuration
**Date:** 2026-12-05 · **Time:** 00:22 · America/La_Paz

Updated provider requests, local/Actions configuration and repository secrets through gh CLI; retained word-sync-only fallback. Request regression failed before the fix; both targeted emulator tests, core/app unit tests, lint and debug/test/release builds passed. Removed explanatory copy at user request, retaining provider flow. Documentation links/line limits passed; full device suite, Firestore and live playback were not rerun. Skills: android-cli, testing-setup. InDevReview.

## Separate SDK playback from Web session and clean routing tests
**Date:** 2026-12-05 · **Time:** 00:38 · America/La_Paz

Enabled SDK reconnect, controls, queue insertion and floating lyrics before Web login; preserve player state on Web token loss while clearing personal UI data. Added SDK track IDs to the provider flow. Removed unused router device parameter and one redundant test that never exercised its named HTTP failure; no mutation artifacts or runner found in source. Added session/reconnect/query regressions, updated README, PROJECT_CONTEXT, design guide and task state, and inspected an adb screenshot. Final unit tests, lint, debug/test/release builds, 10 targeted emulator tests and documentation/whitespace checks passed. Live ID query resolved the correct recording with word timing. Full device suite, Firestore, real SDK consent and physical-phone expiry were not exercised. Skills: android-cli, testing-setup. InDevReview.

## Prefer real word timing across lyric sources
**Date:** 2026-12-05 · **Time:** 01:10 · America/La_Paz

Changed LyricsRepository to prefer word timing while retaining the first line/plain fallback, preserving cache/refresh/cancellation and earlier lyrics against later instrumental claims. Fixed LyricsfileParser boolean resolution so unquoted no/off remain lyric text. Replayed eight live recordings through production providers/timeline: six select word sync, Lithium and Falsa Valsa retain line sync. Added focused regressions, corrected retry and optional-dialog screenshot fixtures, updated source/README/context/audit/design/task docs, and inspected an adb player capture. Final 55 core and 23 app unit tests, lint, debug/test/release builds and all 116 emulator tests passed; doc links/line limits and whitespace checks passed. Captured payloads and temporary harness remain ignored and absent from normal APKs. Installed corrected debug APK on the phone preserving data. Firestore (unchanged), actual audio alignment and live Spotify playback were not exercised. Skills: android-cli, testing-setup. InDevReview.

## Enforce word, line and plain lyrics priority
**Date:** 2026-12-05 · **Time:** 01:13 · America/La_Paz

Refined LyricsRepository fallback ranking so later line sync replaces earlier plain text while word sync remains highest priority and provider order breaks ties. Added an ordering regression, reproduced failure before the fix, updated README/context/source/audit/task docs and reinstalled the debug APK on the phone preserving data. Five repository emulator tests, core/app unit tests, lint and debug/test/release builds passed; documentation and whitespace checks passed. Prior full 116-test suite was not rerun for this focused refinement; no rendering changes. Skills: android-cli, testing-setup. InDevReview.

## Bound lyrics latency and prevent duplicate background contributions
**Date:** 2026-12-05 · **Time:** 02:08 · America/La_Paz

Added concurrent six-second provider budgets, persistent private word cache, lossless Lyricsfile background publishing with fresh LRCLIB challenge/proof, and Firebase atomic recording reservations/server timestamps enforcing ten attempts per UTC day and five-minute spacing. Failed/uncertain reservations cannot be reused; unavailable Google/Firebase skips upload. Deployed tested rules to pudinzinho. Too Sad received one HTTP 201; public readback remained old, so no duplicate upload was made. Physical phone loaded 391 verified cached segments in 88 ms; no Google session existed to register that prior upload in Firebase, so its success was marked locally. Live token requests still timeout/return API 401. Unit tests, debug lint, debug/test/release builds, 127 emulator tests and 13 Firestore tests passed. Settings adb capture inspected; diagnostic classes/assets excluded from normal APK. README, module/stack/source/publication docs and task updated. Applied android-cli, testing-setup, firestore-rules-creation and play-policy-insights; policy report needs Play Console review, with no critical code finding. Authenticated production quota transaction was not run without Google login. Task handed off InDevReview.

## Improve provider session reliability
**Date:** 2026-12-05 · **Time:** 02:34 · America/La_Paz

Changed MProvider and AppContainer to reuse an Android Keystore-encrypted token/cooldown across recreation, share acquisition through a mutex, refresh rejected sessions once (HTTP and nested API 401), retry transport/HTTP 5xx failures once per request, and persist numeric/date Retry-After cooldowns. Six-second budgets, word-only output and structured cancellation remain. Song HTTP 404 skips global cooldown. Added seven focused provider/session tests, updated module/stack/task docs and corrected the module doc's text encoding. Full emulator suite: 131 passed before the final 404 refinement; final focused suite: seven passed. Unit tests, lint, debug/test/release builds passed; diagnostics/fixtures excluded from normal test APK. Live physical phone fetched Too Sad (391 word spans, 5023 ms) and My Immortal (464, 1277 ms) with one token across provider recreation, without publishing. Main change installed; wireless phone disconnected before final 404 refinement install and diagnostic APK cleanup. Applied android-cli and testing-setup; no new permissions, dependencies, UI or cloud data. Task InDevReview; service-side rejection remains possible.

## Resume Spotify profile verification after HTTP 429
**Date:** 2026-12-05 · **Time:** 11:06 · America/La_Paz

SpotifyRepository now preserves profile HttpFailure 429, including quota reason/Retry-After, instead of wrapping it in a reconnect message. PudinzinhoViewModel retries identification using the saved token for unverified or rate-limited known sessions, retaining normal PKCE authorization when scopes are missing and existing SDK independence. AppContainer HTTP/client-ID dependencies are optionally injected for deterministic integration tests. Added repository/login and ViewModel regressions; updated README, module docs, design component capture and task state. Full emulator suite passed 135 tests before the final profile-scope guard; final focused suite passed eleven tests. Unit tests, debug lint and debug/test/release builds passed after the guard. A component screenshot was captured via adb and inspected; temporary harness removed and normal APK verified. Applied android-cli and testing-setup. Physical phone disconnected from adb/mdns before installation; real-account login was not exercised against an already limited service. Spotify's server-side rate limit cannot be removed by this change. InDevReview.

## Approve ongoing work and prepare the Spotify pull request
**Date:** 2026-12-05 ? **Time:** 13:18 ? America/La_Paz

The developer explicitly approved all 13 ongoing tasks: Lyrics latency and Too Sad reliability; Word-sync provider selection and eight-track audit; M-Provider HTTP probe; M-Provider mobile API; Provider access reliability; M-Provider word sync only; Player behavior, lyrics contributions and weekly recap; SDK default playback routing; SDK playback and lyrics; SDK statistics, browsing and bounded requests; Resume Spotify profile verification after rate limiting; Spotify quota messages; Unison and LRCLIB word timing with honest line fallback. Removed their completed task-state files and cleared the ongoing index. Consolidated SDK-only playback/statistics and Google sharing, request budgets/cache, unified Nossa Trilha, artwork transitions, liked-track queueing, profile-rate-limit recovery, lyric selection/credit filtering and coordinated LRCLIB contributions. Updated feature/design documentation. Earlier validation passed core/app unit tests, lint, debug/test/release builds, 143 instrumented tests and 16 Firestore emulator tests before the final library/cache/credit refinements; final refinements were not retested, compiled or captured at the developer?s explicit request. Organized signed-off commits and prepared the existing PR for review without merging or publishing a release.

## Use the M-Provider display alias
**Date:** 2026-12-05 ? **Time:** 13:23 ? America/La_Paz

Use M-Provider in newly fetched and legacy cached lyric source labels and current feature documentation. Update the existing source assertion without running tests or builds, as requested. Fold these edits into the existing lyric/documentation commits and update the PR. Technical service endpoints/configuration and append-only historical records remain intact; rewriting a branch does not erase remote object retention.

## Apply the M-Provider alias throughout versioned files
**Date:** 2026-12-05 ? **Time:** 13:32 ? America/La_Paz

At the developer?s explicit request, replace the previous service name in code identifiers, filenames, configuration keys, current documentation and historical records, overriding the usual append-only record rule for this naming cleanup. Preserve protocol compatibility using escaped service strings, migrate local/CI configuration names, rewrite branch-only commit contents/messages and force-update the PR branch. No tests or builds were run. Shared base history and GitHub-retained objects are outside a PR-branch rewrite.

## Preserve shared Firebase policy for Pudinzinho Lite
**Date:** 2026-12-05 · **Time:** 21:12 · America/La_Paz

Preserved original access rules and added UID-private Lite observation collections plus isolated lyric quota/publications for verified Google elbarros2012@gmail.com. Synchronized firestore.rules and firebase/firestore.test.js with the sibling Lite clone to preserve both policies on future deployments. All 20 emulator tests passed in Lite, including original access regressions and blocked cross-app/other-UID access; Firebase server compilation, deployment and remote-source equality passed. Registered Lite Android/OAuth signature and corrected the brother Authentication entry; original accounts retained. Android base source unchanged, so its Android checks were not rerun. README/task docs updated; InDevReview.

Recorded the developer confirmation to continue with 0.1.5, preserving the existing v0.1.0 release. PR 7 CI run 47607630712 passed all four signing tests, builds/JVM tests/lint, 145 API 35 Android tests and 15 PNG exports. Updated the task-state release decision and CI evidence before the authorized squash integration. No application or build configuration changes.

## Rebase ML Kit lyrics translation and prepare review
**Date:** 2026-12-06 · **Time:** 09:52 · America/La_Paz

Isolated the other agent's :app ML Kit translation, tests and dependency setup, then rebased only that feature onto main bc3e21d after the 0.1.5 squash. Preserved original checkout/Firebase changes and inherited the merged UI fixes. Adjusted timing-label assertions for the Original prefix, added translated-page swipe/seek screenshot coverage and removed duplicate cancellation. Updated README, PROJECT_CONTEXT, TECH_STACK, VALIDATION and task planning. Passed 94 JVM tests, 146 Android tests, lint, debug/test/release builds and 16 PNG export checks; adb screenshot visually inspected. Real ML Kit model download/translation quality and real Spotify accounts were not exercised; unchanged Firestore rules checks were not repeated. Skills: android-cli, testing-setup. Task enters InDevReview for a new PR, without merging or publishing another release.

## Publish rebased translation PR
**Date:** 2026-12-06 · **Time:** 09:53 · America/La_Paz

Opened PR #8 against main from lab/ml-kit-lyrics-translation-pr after successful local validation (94 JVM tests, 146 Android tests, lint, debug/test/release builds and 16 PNG exports). Recorded the PR URL in the InDevReview task. Original checkout and unrelated Firebase changes remain preserved; no merge or release performed. CI runs automatically for the PR.

## Share active lyrics page and four verses
**Date:** 2026-12-06 · **Time:** 10:18 · America/La_Paz

PlayerScreen now passes translated lyrics to the existing share action when its translation page is active; original-page exports retain the original text. PlayerShareActions exports up to four verses instead of three, preserving track checks, blank-line boundaries, the 500-character cap, artwork and credits. Added two chooser-intercepting UI regressions that failed before the change and compare the actual PNG with four-line original/translated cards. Updated README, PROJECT_CONTEXT, VALIDATION and task planning. Passed 94 JVM tests, 148 Android tests, lint, debug/test/release builds and 18 PNG checks; card images and adb screenshot visually inspected. External-app delivery, real ML Kit model quality and real Spotify accounts were not exercised; unchanged Firestore checks were not repeated. Skills: android-cli, testing-setup. Handed off as InDevReview in PR #8.

## Frosted listening insights, background observation and stable Recents
**Date:** 2026-12-06 · **Time:** 15:11 · America/La_Paz

Added owner-scoped local/Spotify insights and paired comparisons in :core/:app, preserving frosted Home/library styling with richer cached metadata and readable compact/large-text layouts. Native jobs import one bounded recent-history batch per eligible six-hour/manual cycle with persisted gates/Retry-After; healthy SDK sessions skip Web playback polling. A private foreground service and shared observation leases keep SDK statistics updating in background with notification/Stop and Settings control. Launcher aliases now hand identity to MainActivity so changing icons preserves Recents. New authorization and suspended-fetch checks protect account ownership. README/context/stack/validation/design/listening docs and task plan updated. All 104 JVM and 164 Android tests, lint, debug/test/release builds, 24-PNG verification, doc/diff checks and component review passed; advisory Play audit completed. Real Spotify/physical background longevity, Doze/reboot, model quality/download and external sharing were not exercised; unchanged Firestore rules tests were not repeated. Task enters InDevReview for PR #8.

## Restore top paired playback and remove requested frosted wrappers
**Date:** 2026-12-06 · **Time:** 15:48 · America/La_Paz

Moved the existing paired now-playing block above Home insights, preserving event-driven/background data and avoiding new network requests. Fixed the local peer live-status timer so the existing 90-second window expires without another response. Removed only the background-statistics setting and Nossa Trilha header frosted wrappers, retaining controls/counts/metadata and other card improvements. Added regressions for initial ordering, track replacements, timed expiry and a new SDK track after the Activity lease leaves. Updated README/design/listening docs and the task plan. All 104 JVM and 167 Android tests, lint, debug/test/release builds, 25-PNG verification and document/diff checks passed; native adb and plain-surface captures were inspected. No real Spotify/physical-device background longevity or unchanged Firestore rules tests were run. Applied android-cli/testing-setup; task returns to InDevReview for PR #8.

## Shared cached album covers with paced MusicBrainz fallback
**Date:** 2026-12-06 · **Time:** 22:53 · America/La_Paz

Added MusicBrainz/Cover Art Archive album lookup with app/version/contact User-Agent, global cancellable one-second metadata spacing, exact unambiguous matching, approved HTTPS thumbnails and bounded persistent positive/negative/server-cooldown caches. Central artwork resolution reuses album bitmaps and SDK/known sources without Spotify track-metadata requests. Visible library/Home song covers share a lifecycle-owned component; stale images clear on track change while the ambient palette remains. Added Settings source disclosure/links and updated README/context/stack/listening/design/validation docs and task state. All 104 JVM and 177 Android tests, lint, debug/test/release builds, 26-PNG verification and doc/diff checks passed; native cover capture inspected and advisory Play audit completed. Public MusicBrainz smoke returned503; a documented CAA thumbnail returned a valid HTTPS redirect. Real Spotify/physical-device/offline-cache longevity and unchanged Firestore rules tests were not run. Task enters InDevReview for PR #8.

## Complete cached covers in song and album ranking rows
**Date:** 2026-12-06 · **Time:** 23:15 · America/La_Paz

Extended the shared cover renderer to Home song/album rankings, reusing album caches and primary-artist metadata; ambiguous aggregate labels keep placeholders instead of guessing covers. Added ranking cache-reuse and ambiguous-title regressions plus a ranking capture, retaining plain settings/header styling and all previous artwork changes. Updated task/design documentation. All 104 JVM and 179 Android tests, lint, debug/test/release builds and 27-PNG verification passed. Existing native cover captures and the new ranking capture were inspected; earlier advisory data audit remains applicable. Real MusicBrainz lookup remained unverified after HTTP503, and real Spotify/physical background longevity and unchanged Firestore rules tests were not run. Task remains InDevReview for PR #8.

## Persist expanded music and album artwork cache with Room
**Date:** 2026-12-07 · **Time:** 02:33 · America/La_Paz

Added Room 3.0.3/KSP 2.3.15 and exported schema v1 in :app for 1,000 public song metadata records and an index of 1,000 private compressed 512px album covers, bounded by 300 MiB with LRU eviction, atomic files and orphan/corruption recovery. AlbumArtworkRepository reads disk before SDK/network, persists successful artwork off-main, retains complete metadata for partial observations and keeps the shared bitmap LRU at 8 MiB. Provider mappings expand to 1,000 without eager requests or rate-limit changes; listening history and account storage remain independent. Updated README, context, stack, validation, listening docs and task plans. All 104 JVM/188 Android tests, 22 focused cache/artwork tests, lint, debug/androidTest/release builds, 27-PNG verification and doc/diff checks passed. Advisory Play audit completed without blocking findings. Physical low-storage/process-death longevity, live provider availability and unchanged Firestore rules tests were not run. Applied android-cli/testing-setup/play-policy-insights; task handed off InDevReview on PR #8, with no release-version change.

## Add on-device ML Kit lyrics translation to Brazilian Portuguese
**Date:** 2026-12-06 · **Time:** 00:18 · America/La_Paz

Created branch `lab/ml-kit-lyrics-translation` from PR 7 (`fix/app-spotify-0.1.5`). Added ML Kit Translation (`17.0.3`) and Language Identification (`17.0.6`) to `:app` and Google Maven filters in `settings.gradle.kts`. Implemented `LyricsTranslator` with unit tests (`LyricsTranslatorTest`) preserving `startMs`/`endMs` line timings, clearing word spans, preserving blank lines, skipping already-Portuguese lyrics, and caching per track. Wired translation state in `AppUiState`, `AppContainer`, and `PudinzinhoViewModel`, and added a two-page `HorizontalPager` in `PlayerScreen` so swiping left reveals the Brazilian Portuguese translation with the same design and timings. Validation passed: `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`. Not run: connected device tests, emulator screenshots, and Firestore emulator tests (no device attached; Firestore unchanged). Updated `TECH_STACK.md`, `PROJECT_CONTEXT.md`, and task state; moved to `InDevReview`.

## Use optimized signed APK for normal GitHub releases
**Date:** 2026-12-07 · **Time:** 13:41 · America/La_Paz

Release already enabled R8/resource shrinking. Wired release to the existing permanent signing identity and changed the workflow to verify/upload a separate optimized release artifact, retain R8 mappings and publish app-release.apk instead of app-debug.apk. Preserved universal native ABI compatibility, version, Firebase/accounts and preexisting translation/UI-test work. Core/app JVM tests, lintRelease and signed release assembly passed; pinned SHA-1, non-debuggable manifest and R8 compiler mapping verified. Workflow artifact-routing and diff whitespace checks passed. Updated README/stack/validation/task docs; moved the existing shared Firebase note into its linked backend doc to keep README within the project line limit. No commit/push/remote CI/publication or full device suite was performed. InDevReview.

## Plan incremental feature delivery
**Date:** 2026-12-12 · **Time:** 01:06 · America/La_Paz

Added the ten-feature specification backlog and separate ToDo plans for Dois Lados da Mesma Música and Cartinhas com Trilha under .docs/OngoingTasks; registered them in TASK_PLANNING. Audited existing core/app, GoogleAuth/Firestore REST, playback anchors/router and floating service. Omitted Spotify policy gates/checks at the user's explicit request. Execution order (numbered features versus roadmap phases) remains pending, alongside documented feature-specific product decisions; no feature code, dependencies, permissions or backend deployment changed. Applied android-cli and testing-setup skills while preserving existing architecture/test dependencies. Documentation relative links and line limits passed; planning is InDevReview, implementation remains ToDo. Builds, unit/lint/emulator/device checks and screenshots were not run for this documentation-only change; adb reported no connected device.


## Fix Fila Inteligente queue synchronization, automatic context fetching and managed playlist transport
**Date:** 2026-12-12 · **Time:** 02:20 · America/La_Paz

Audited and repaired the in-progress Fila Inteligente implementation across `:core` (`PlaybackSession`, `PlaybackSessionTest`) and `:app` (`QueueSessionStore`, `SpotifyAuth`, `SpotifyRepository`, `PudinzinhoViewModel`, `QueueEditor`, `PudinzinhoApp`, `strings.xml`, `QueueSessionStoreTest`, `QueuePlaybackApiTest`, `QueueEditorTest`, `.docs/Playback/queue_sessions.md`). Fixed the broken `queuePartiallyObserved` guard that blocked edits for almost all real Spotify playback, added automatic queue hydration and playlist/album context materialization (`contextTracks`), wired in-app playback (`playLibraryTrack`, `playPlaylistTrack`, `play`, `playFromPosition`) into the single queue, added natural cursor reconciliation (`advanceTo`/`reconcileObservedTrack`) to prevent false conflicts on next/previous/skips, added a fast non-interrupting append path (`POST me/player/queue`), implemented account-scoped managed playlist transport (`"Pudinzinho — Fila"`, 100-URI batches, recreation on deletion) for queues over 100 tracks plus explicit playlist saving (`Salvar playlist`), and improved `QueueEditor` source/current-track display and sheet height. Verified `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and 27/27 emulator instrumented tests on `emulator-5554` (`QueueSessionStoreTest`, `QueuePlaybackApiTest`, `QueueEditorTest`, `SpotifyMusicApiTest`). Not run: full real-device Spotify playback validation and screenshots.


## Implement Nossa Trilha 2.0 integrated with Fila Inteligente
**Date:** 2026-12-12 · **Time:** 10:08 · America/La_Paz

Delivered Group 1 (Nossa Trilha 2.0 integrated with Fila Inteligente) across `:core` (`LibraryFilter`, `LibrarySort`, `LibraryFilterTest`) and `:app` (`SpotifyModels`, `SpotifyAuth`, `SpotifyRepository`, `AppUiState`, `PudinzinhoViewModel`, `LibraryScreens`, `PudinzinhoApp`, `strings.xml`, `QueuePlaybackApiTest`, `MusicCatalogUiTest`). Added source-preserving local filtering and sorting (Original/Title/Artist/Duration), debounced multi-category search (tracks, albums, artists) with stale-request cancellation, album and artist detail screens (`CollectionDetailScreen` on `Screen.Album`/`Screen.Artist`), enhanced playlist detail header with Play/Shuffle/Add-to-queue actions routed through `Fila Inteligente`, and independent memory-based discovery ("De volta à nossa história"). Preserved existing 4 primary tabs and existing test contracts. Updated `PROJECT_CONTEXT.md`, `TASK_PLANNING.md`, and `nossa_trilha_task_state.md` (`InDevReview`). Verified `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, and `:app:assembleRelease` (R8 + `lintVitalRelease`). Not run: emulator instrumented tests for the new Nossa Trilha tests (emulator offline; personal phone untouched per `VALIDATION.md`), live Spotify playback check, and screenshots.


## Implement Group 2 (Nossos Jogos) and 4-tab icon-only navigation
**Date:** 2026-12-12 · **Time:** 10:40 · America/La_Paz

Delivered Group 2 (Dois Lados da Mesma Música, Cápsula de Som, Adivinha Quem Deu Play, Me Mostra Uma) with zero in-game Spotify playback per Spotify TOS, and updated primary navigation to four icon-only tabs (Início, Nossa Trilha, Nossos Jogos, Lembranças) with no visible bottom-bar text. Added `SharedGames.kt` and `SharedGamesTest.kt` in `:core`, `GamesStore.kt`, `GamesScreen.kt`, `GamesScreenTest.kt`, and ViewModel/AppContainer/PudinzinhoApp wiring in `:app`, plus private-reveal and server-time Firestore security rules in `firestore.rules` and emulator tests in `firebase/firestore.test.js`. Applied `firestore-rules-creation` skill. Updated `PROJECT_CONTEXT.md`, `TASK_PLANNING.md`, `dois_lados_task_state.md`, and `NavigationSmokeTest.kt`. Verified `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:assembleRelease`, and 22/22 Firestore emulator tests. Not run: Android emulator UI tests (`emulator-5554` offline; personal phone untouched per `VALIDATION.md`), live device checks, and screenshots.


## Redesign Nossos Jogos with song picker and album art; fix automatic queue refresh on playlist playback
**Date:** 2026-12-12 · **Time:** 10:57 · America/La_Paz

Redesigned `GamesScreen.kt` with a visual 4-game hub (live status badges and artwork thumbnails), `TrackPickerSheet` (live metadata-only Spotify search + Tocando agora + local suggestions with album covers, zero in-game playback), `rememberArtworkAccent` frosted glass cards, `RangeSlider` + visual overlap timeline bar for Dois Lados, sealed/open capsule cards with covers, cover-art quiz option cards, and categorized prompt deck cards. Added `imageUrl`/`durationMs` to `SharedGames.kt` and `GamesStore.kt`, and `searchGamePicker()` to `PudinzinhoViewModel.kt`. Fixed automatic queue refresh in `PudinzinhoViewModel.kt` so `playSdkContent()`, `play()`, `playFromPosition()`, and `observeQueuePlayback()` always re-hydrate the queue after Spotify switches playlist/track when there are no unsynced local edits. Verified `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, and `:app:assembleDebugAndroidTest`, and installed `app-debug.apk` on the connected phone via `adb install -r`.

## Reconcile ongoing task plans and tech stack with UX specification audit
**Date:** 2026-12-12 · **Time:** 13:55 · America/La_Paz

Reconciled `.docs/OngoingTasks/` (`feature_delivery_task_state.md`, `fila_inteligente_task_state.md`, `nossa_trilha_task_state.md`, `dois_lados_task_state.md`, `cartinhas_task_state.md`), `.docs/TASK_PLANNING.md` (§ Ongoing tasks), and `.docs/TECH_STACK.md` against the 18-section UX specification audit and confirmed user decisions: kept 700 ms debounced auto-apply for Fila Inteligente, kept inline Unison/curator lyrics attribution, confirmed Cloudflare R2 for shared photo storage, and recorded practical Firestore sync/rules scope for games. Verified line limits (<= 120 lines) and relative links across all seven modified docs; Gradle builds, unit/lint/instrumented tests, and Firestore emulator checks were not run (documentation-only change).

## Implement Nossa Trilha 2.0 and Firebase-driven Games (Dois Lados, Quem Deu Play, Cápsula de Som)
**Date:** 2026-12-12 · **Time:** 23:16 · America/La_Paz

Completed Nossa Trilha 2.0 subtabs (`Curtidas` default when authorized, `Playlists` with grid/list + pinning + technical playlist separation, `Álbuns`, `Artistas`, `Descobrir` with feedback, `Histórico`, `Estatísticas`), recent searches, local playlist search matches, expanded `TrackCard` menu actions, and cache-preserving refreshes across `:core` (`LibraryFilter`), `:app` (`PreferencesStore`, `SpotifyModels`, `SpotifyRepository`, `PudinzinhoViewModel`, `LibraryScreens`, `SdkLibraryScreen`, `PudinzinhoApp`), and `strings.xml`. Added `GamesCloudStore` Firestore REST sync, patched `firestore.rules` status/seal bypasses, fixed `TwoSidesRound` revealed-mutation guard, added `TwoSidesEngine.pickWeeklyTrack` (common weekly Firebase track with single-partner fallback), wired automatic Firebase-generated weekly challenges for Quem Deu Play (`GuessPlayEngine`), and updated Cápsula de Som to 1-month monthly unlock feeding a 1-year 24-song internal playable playlist (`AnnualCapsulePlaylist`), plus `BackHandler` in `GamesScreen`. Verified with `:core:test`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:lintDebug`, and installed on the connected phone via `adb install -r`; emulator instrumented tests and Firestore emulator rule tests were not run.

## Remodel Home screen, remove top-bar queue icon, add Quem Deu Play leaderboard and Dois Lados mini lyrics picker
**Date:** 2026-12-12 · **Time:** 23:25 · America/La_Paz

Added `TwoSidesEngine.toggleContiguousVerse` and `GuessPlayEngine.leaderboard` with unit tests in `:core` (`SharedGames.kt`, `SharedGamesTest.kt`). Wired `LyricsRepository` fetch (`loadTwoSidesLyrics`) into `PudinzinhoViewModel` and built a clickable mini lyrics preview in `GamesScreen.kt` (`TwoSidesView`) that enforces contiguous verse selection with inline error feedback. Remodeled `HomeScreen.kt` to show only the compact greeting with the `amorzinho` cat illustration, `SdkNowPlaying`, the `Quem Deu Play` leaderboard (`GuessLeaderboardCard`), and `SdkListeningPanel` statistics—removing redundant navigation shortcuts, filler copy, and settings/account controls. Removed the duplicate queue icon from the top app bar in `PudinzinhoApp.kt`. Verified with `:core:test`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:lintDebug`, and `adb install -r` on the connected phone; emulator instrumented tests and Firestore emulator tests were not run.

## Consolidate the Home redesign and monthly listening trends
**Date:** 2026-12-13 · **Time:** 00:10 · America/La_Paz

Restored wide color bars with a single full-size Pixelify figure, added separate monthly observed-listening trends for Kinderman and Marina, moved the Quem Deu Play scoreboard below Now Playing, and kept Ver músicas and Atualizar legible at 300 dp. Private SDK daily totals survive seven-day pruning, and the current month compares equal day counts. The partner trend uses observations received by the existing recap sync. Debug, test and signed release builds, lint, 135 unit tests and 18 targeted emulator cases passed. Design captures use fixture data. Updated the Galaxy S24 Ultra in place with the fixed-signing debug APK. The full instrumentation suite, live Spotify authorization and playback, and Firestore rules tests were outside this verification.

## Restore the weekly listening comparison above the monthly chart
**Date:** 2026-12-13 · **Time:** 00:36 · America/La_Paz

Added the four weekly Pixelify bars for plays and distinct tracks, artists and albums above both personal monthly charts. The core calculation compares matched parts of consecutive weeks in America/La_Paz. The SDK keeps up to 14 days of local observations for the chart and uses the existing seven-day cloud window. Build, lint, signature verification, 138 unit tests and 18 targeted emulator tests passed. Reviewed the weekly screenshot and updated the Galaxy in place. The full device suite, live Spotify authorization and playback, and Firestore rules tests were outside this round.

## Preserve album colors on resume and load covers in Nossos Jogos
**Date:** 2026-12-13 · **Time:** 11:39 · America/La_Paz

Kept the last resolved album palette through temporary playback gaps and saved-state restoration. Animated the ambient and accent colors on a track change and matched the mini-player cover to its track. Nossos Jogos now loads real artwork for visible tracks through the existing caches and Spotify oEmbed fallback. Debug, test and signed release builds, lint, 138 unit tests and eight targeted emulator cases passed. Captured the restored palette and game covers and updated the Galaxy in place. Full instrumentation, live Spotify authorization and playback, and Firestore rules tests were outside this run.

## Keep the playing track when returning to the app
**Date:** 2026-12-13 · **Time:** 11:49 · America/La_Paz

Protected the current Spotify track and position against empty Web responses while App Remote reconnects after an Activity foreground transition. Verified that a confirmed track replaces it immediately and that idle playback still clears after the grace period. Builds, lint, 138 unit tests and nine targeted emulator cases passed. Captured the retained mini-player after a real Activity stop and resume and installed the verified debug APK on the Galaxy. The full instrumentation suite, live Spotify playback and Firestore rules were outside this verification.

## Prompt for Spotify notification access
**Date:** 2026-12-13 · **Time:** 12:06 · America/La_Paz

Updated the first-open disclosure, Android settings link, and permission status in the app Settings screen. The existing listener checks access with NotificationManager on supported Android versions and only selects Spotify's media session. Added a Compose regression test and updated the README, project context, task state and design guide with an emulator capture. Debug, test and signed release builds, JVM tests, lint, release certificate verification, three targeted emulator tests and the Android Settings round trip passed. The signed debug update installed in place on the Galaxy. The screenshot inventory check reported missing baseline exports unrelated to this capture. The full instrumentation suite, live Spotify playback with the new grant and Firestore rules were not rerun.

## Align the Dois Lados pickers with the lyrics screen
**Date:** 2026-12-13 · **Time:** 12:33 · America/La_Paz

Styled the shared Games track picker and Dois Lados verse selector using the app's frosted surfaces, artwork, Pixelify and lyric accent. Added an emulator regression for dismissing the sheet, searching, loading the chosen track and marking a verse. Updated the README, design guide and task state, with two emulator captures. Debug, test and signed release builds, JVM tests, lint, release signature verification and three targeted emulator tests passed. The signed debug update installed in place on the Galaxy. Both player timing-label checks reproduced with the original player styling. The screenshot inventory reported missing baseline exports. Full instrumentation, live Spotify and Firestore rules were not rerun.

## Cache Quem Deu Play covers on disk
**Date:** 2026-12-13 · **Time:** 12:56 · America/La_Paz

Game thumbnails now route through AlbumArtworkRepository, which stores successful resolutions from the SDK, known URLs and Spotify oEmbed by track URI in the existing Coil disk cache. Added regression cases for offline restoration in a fresh repository and for all three visible question options. Updated project context, technology notes, README, validated task state and design guide with an emulator capture. Debug, test and signed release builds, JVM tests, lint, certificate verification and six targeted emulator tests passed. The signed APK installed in place on the Galaxy. The screenshot inventory reported missing baseline exports outside this change. Full instrumentation, live Spotify and Firestore rules were not rerun.


## Registrar a refatoração arquitetural no backlog
**Date:** 2026-12-14 · **Time:** 11:06 · America/La_Paz

Criado o plano em .docs/OngoingTasks/architecture_refactor_task_state.md e incluído no índice de .docs/TASK_PLANNING.md como ToDo. A validação documental conferiu links relativos, template, estado e limites de linhas. Testes, lint, builds e checks em dispositivo ficaram para a implementação.



## Priorizar reprodução nativa na Fila Inteligente
**Date:** 2026-12-14 · **Time:** 11:11 · America/La_Paz

Registrado nos planos da Fila Inteligente e da refatoração arquitetural que o comportamento nativo do Spotify tem prioridade e que a playlist privada da conta será usada como último recurso. Os critérios da fila agora incluem a comparação em aparelho real, a preservação do contexto e a recuperação quando a Web API estiver indisponível. Links relativos, estados, conteúdo e limites dos planos foram conferidos. Testes, builds e checks em dispositivo ficaram para a implementação.



## Corrigir o fluxo normal da Fila Inteligente
**Date:** 2026-12-14 · **Time:** 11:26 · America/La_Paz

O app voltou a abrir a fila por Nossa Trilha sem login Web, passou a conferir a ordem remota sem aceitar apenas um prefixo e mantém as edições locais pendentes quando a sequência direta excede o limite. A sincronização deixou de criar playlists automaticamente. A futura abordagem Fila - Pudinzinho ficou registrada como decisão separada. Passaram 140 testes unitários, lint debug, builds debug, instrumentado e release, e 16 testes de fila e biblioteca no emulador. O editor foi capturado a partir de Nossa Trilha. A reprodução real segue pendente porque apenas o emulador sem Spotify estava conectado.


## Fix SnakeYAML R8 crash, Spotify locator constructor stripping, and media listener access
**Date:** 2026-12-19 · **Time:** 00:00 · America/La_Paz

Added minimal R8 keep rules in `app/proguard-rules.pro` for `org.yaml.snakeyaml.TypeDescription` and `org.yaml.snakeyaml.introspector.PropertySubstitute` (preventing the release-only `NullPointerException` on `Package.getName()` in `TypeDescription.<clinit>`) and for `com.spotify.android.appremote.internal.ReleaseSpotifyLocator` / `DebugSpotifyLocator` `{ public <init>(); }` (preventing R8 from stripping the no-arg constructor and causing `SpotifyAppRemote.isSpotifyInstalled()` to always return `false` in release builds). Updated `app/src/main/java/com/kinderman/pudinzinho/data/spotify/SpotifyPlayer.kt` to log non-secret connection/subscription diagnostics and bypass backoff on `force = true` (`ensureConnected` / `refresh(force = true)`). Updated `app/src/main/java/com/kinderman/pudinzinho/data/spotify/SpotifyNotificationListenerService.kt` to fall back to `Settings.Secure`, log `SecurityException`, and call `requestRebind` on disconnect or access denial. Verified `:core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, and `:app:assembleRelease -PPUDINZINHO_REQUIRE_FIXED_SIGNING=true` passed; updated `app/build/outputs/apk/release/app-release.apk` on the connected S24 Ultra via `adb install -r` (no uninstall or data clear), confirmed zero crashes and `App Remote connected.` in logcat, followed by a `AuthenticationFailedException` (`mi`) on a subsequent silent connect. Emulator instrumented tests and a clean Pudinzinho UI screenshot were not captured (the user was actively using another app on the phone, so the accidental screenshot was deleted). Task is `InDevReview`.

## Planejar a fila nativa do Spotify
**Date:** 2026-12-23 · **Time:** 11:51 · America/La_Paz

Plano em InDevReview. Atualizados fila_inteligente_task_state.md e feature_delivery_task_state.md em .docs/OngoingTasks para priorizar a ordem observada no Spotify, separar comandos de consultas e prever validação em aparelho. Implementação permanece em andamento. Links relativos, limites de linhas e campos do modelo conferidos, sem âncoras locais nos dois arquivos. Sem execução de Gradle, testes, capturas ou Spotify real por se tratar de planejamento.

## Planejar edição por playlist privada
**Date:** 2026-12-23 · **Time:** 12:25 · America/La_Paz

Revisão do plano em InDevReview. Atualizados fila_inteligente_task_state.md e feature_delivery_task_state.md para incluir edição por playlist exclusiva, proteção da origem e verificação independente da fila real. Links relativos, campos e limites conferidos, sem âncoras locais. Sem build, testes, capturas ou alteração no Spotify nesta revisão documental.

## Sincronizar a fila do Spotify e editar por playlist privada
**Date:** 2026-12-23 · **Time:** 13:07 · America/La_Paz

Fila Inteligente em InDevReview. Em :app, ManagedQueue, SpotifyRepository e PudinzinhoViewModel separam a ordem observada das edições da playlist privada por conta. QueueEditor exibe a prévia e confirma ativação e limpeza. Atualizados testes, README, contratos de reprodução, contexto, tecnologias e planejamento. Passaram 158 testes unitários, lint debug (0 erros, 102 avisos, 3 sugestões), builds debug, AndroidTest e release, verificação do único certificado fixado via apksigner.bat, links e limites. Passaram 218 testes no emulador antes dos ajustes finais e 15 específicos na versão final, com captura via adb. Sem Spotify no emulador ou aparelho físico conectado para validar reprodução real. Nenhuma alteração no Firebase.
