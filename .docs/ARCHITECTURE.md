# ARCHITECTURE — Pudinzinho

> **Sealed.** Edit only when the user explicitly asks.

Compose renders `AppUiState` exposed as `StateFlow` by `PudinzinhoViewModel`. The ViewModel owns asynchronous work through `viewModelScope`. `MainActivity` hosts the UI; navigation uses Navigation 3, and lifecycle observation uses `LifecycleStartEffect` / `LifecycleResumeEffect`.

`:app` depends on `:core`, a Kotlin/JVM module independent of Android. `AppContainer` in `PudinzinhoApplication` manually constructs repositories, `PreferencesStore`, `MemoryCatalogRepository`, `SharedLikesStore`, and `SpotifyPlayer`.

- `app/src/main/java/com/kinderman/pudinzinho/ui/`:
  - `theme/`, `components/`, `navigation/`, `state/` (`AppUiState`, `QueueDraft`, `PudinzinhoViewModel`)
  - `home/`, `memories/`, `library/`, `player/`, `settings/`, `share/`, `floating/` (`FloatingLyricsService`, `FloatingLyricsView`, `FloatingLyricsSettings`)
- `app/src/main/java/com/kinderman/pudinzinho/data/`:
  - `auth/` (`SecureStore`, `SpotifyAuth`, `SpotifyCallback`), `network/` (`Http`), `preferences/` (`PreferencesStore`)
  - `spotify/` (`SpotifyModels`, `SpotifyRepository`, `SpotifyPlayer`, `PlaybackCommandRouter`, `AlbumArtworkRepository`, `SharedLikesStore`)
  - `lyrics/` (`LyricsRepository`), `memories/` (`MemoryCatalog`, `MemoryCatalogRepository`)
- `core/src/main/kotlin/com/kinderman/pudinzinho/core/`: accounts, PKCE, lyrics, palette, overlay geometry, and playback refresh policy.

Preferences use `PreferencesStore` (`SharedPreferences` via KTX); session protection uses `SecureStore` and Android Keystore. Preserve cancellation and OAuth state validation. Spotify integration uses PKCE, Web API and App Remote; redirect URI is `pudinzinho://callback`. Lyrics come from LRCLIB and lyrics.ovh.

Module context: [PROJECT_CONTEXT](PROJECT_CONTEXT.md). [Architecture decisions](ArchitectureDecisions/architecture_decisions.md).
