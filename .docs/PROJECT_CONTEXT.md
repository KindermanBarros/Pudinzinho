# PROJECT_CONTEXT — Pudinzinho

| Module | Runtime | Responsibility | Depends on |
|---|---|---|---|
| :app | Android API 26+ | Compose UI, auth, playback, lyrics, preferences, EdgeTTS (`data/tts` + `cpp/edgetts`) | :core |
| :core | Kotlin/JVM | Account models, PKCE, lyrics timeline, playback policy, book/Orpheus codecs | No project module |

AppContainer supplies repositories, `BookRepository`, `TtsModelManager`, `TtsPlaybackController`, and `TtsBenchmarkRunner` to `PudinzinhoViewModel`; StateFlow supplies UI state. `EdgeTtsBridge` wraps `libedgetts.so` (shared GGML/GGUF runtime for Kokoro-82M & Orpheus-3B + SNAC 24 kHz) with `ThermalScheduler`, `OpusAudioCache`, zero-gap sentence lookahead, and `AudiobookMediaService` (`MediaSessionService`). `BooksScreens` (`LibraryBooksScreen`, `ReaderScreen`) and `TtsBenchmarkScreen` expose the Leituras reader and hardware benchmark lab.

Reader foundation in :core: `BookSegmenter`, `EpubParser`, and `OrpheusCodec`. See [the active task](OngoingTasks/memories_reader_task_state.md).

MemoryCardEntry in :core validates the 60 bundled entries; app MemoryCatalog parses assets/memories/catalog.json. MemoriesScreen renders native glass cards and local album artwork. SpotifyRepository sends positioned play in one Web API request; SpotifyPlayer waits for App Remote track confirmation before seeking. [Catalog provenance](Memories/memory_catalog.md).

Place screens and state in app's ui package, integrations in data, and platform-independent logic in core. Mirror production packages in src/test or src/androidTest.

Spotify requires configured Client ID and authorization; offline memories remain available without it. Confirmed physical-device matrix: Pending. Minimum SDK is not proof of device compatibility.

Existing plans: [docs/plan.md](../docs/plan.md) and [PLAN.md](../PLAN.md). Preserve ongoing changes. Product: [README](../README.md). Rules: [ARCHITECTURE](ARCHITECTURE.md).
