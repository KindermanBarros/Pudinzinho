# ARCHITECTURE — Pudinzinho

> **Sealed.** Edit only when the user explicitly asks.

Compose renders AppUiState exposed as StateFlow by PudinzinhoViewModel. The ViewModel owns asynchronous work through viewModelScope. MainActivity hosts the UI; navigation uses Navigation 3.

`:app` depends on `:core`, a Kotlin/JVM module independent of Android. AppContainer in PudinzinhoApplication manually constructs repositories and player dependencies. Do not introduce an architectural migration during unrelated work.

- `app/src/main/java/com/kinderman/pudinzinho/ui/`: screens, theme, ViewModel.
- `app/src/main/java/com/kinderman/pudinzinho/data/`: authentication, HTTP, playback, session and lyrics providers.
- `core/src/main/kotlin/com/kinderman/pudinzinho/core/`: accounts, PKCE, lyrics and playback refresh policy.

Preferences use SharedPreferences; session protection uses SecureStore and Android Keystore. Preserve cancellation and OAuth state validation. Spotify integration uses PKCE, Web API and App Remote; redirect URI is `pudinzinho://callback`. Lyrics come from LRCLIB and lyrics.ovh. Request definitions remain in the data package.

Module context: [PROJECT_CONTEXT](PROJECT_CONTEXT.md). [Architecture decisions](ArchitectureDecisions/architecture_decisions.md).
