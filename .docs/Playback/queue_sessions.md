# Queue sessions

## Current implementation

One `AppUiState.queueSession` represents the queue throughout the app. Library Fila, player and mini-player open the same sheet through `openQueue`; they do not navigate to an independent Spotify queue list. Track menus expose Tocar agora, Tocar a seguir and Adicionar à fila. Both insertion actions enter the same session; the old QueueDraft state, panel, copy action and native-insertion ViewModel branch were removed.

`:core` PlaybackSession uses unique occurrence IDs, so repeated URIs can move/remove independently. Upcoming priority items precede regular context; current/history entries cannot be removed by an upcoming edit. The reducer supports reorder, multi-remove, clear, shuffle, one-step undo, original-order restoration, history/cursor, natural progression reconciliation (`advanceTo` / `reconcileObservedTrack`), source/context metadata and playback checkpoints. Original order does not resurrect removed entries. Jumping explicitly places preceding entries in history and marks pending sync.

Desired revision, applying revision and confirmed revision remain distinct. A late acknowledgment cannot confirm a newer local edit. Failure keeps the desired entries; an external conflict stops automatic application only when unsynced local edits would be lost, while unmodified sessions adopt external Spotify changes automatically.

`QueueSessionStore` persists versioned JSON in private `playback_sessions` SharedPreferences under `queue_<accountId>`, and persists the account-scoped managed playlist ID under `managed_playlist_<accountId>`. Reads validate account, payload size, occurrence IDs, ranges and metadata. Corrupt input is preserved and reported rather than replaced silently. Writes run off the main thread through the ViewModel's ordered channel. Reads deliberately clear remote confirmation/in-flight state: process restoration cannot prove current Spotify state. Undo, source/context references, current occurrence, position and pause state survive restoration.

Queue ownership follows the verified Spotify account, otherwise the paired Google identity, otherwise the local namespace. Account changes cancel queue work and load only that account's saved state. No tokens are written to session records.

On playback observation and in-app play actions (`playLibraryTrack`, `playPlaylistTrack`), the session is automatically hydrated. When Spotify is playing a playlist or album context without shuffle, `SpotifyRepository.contextTracks` materializes the full context (up to 500 tracks) while preserving priority queue items ahead of it. Native contexts that cannot be materialized are labeled as partially observed without blocking local edits.

Simple appends (`Adicionar à fila`) to an attached, unmodified session use `POST me/player/queue` directly without interrupting playback. Reorders, removals, priority insertions, jumps and multi-edit batches are coalesced for 700 ms and applied through `PlaybackCommandRouter.serialized`: sequences up to 100 tracks use one `PUT me/player/play` (`uris` + `position_ms`), and larger sequences (> 100 tracks) use the private account-scoped `"Pudinzinho — Fila"` managed playlist (`POST me/playlists`, 100-URI batches to `playlists/{id}/items`, `playContext` at offset 0 and `position_ms`), recreating the managed playlist once if deleted. Explicit playlist saving (`Salvar playlist`) creates a new private playlist on demand.

## Delivery status and remaining work

The complete Fila Inteligente feature remains InProgress in [its task](../OngoingTasks/fila_inteligente_task_state.md). Full real-device Spotify playback validation and the active-playlist mutation experiment remain before moving the feature to InDevReview/Done. Nossa Trilha 2.0 remains queued behind this feature; Nossas = intersection was confirmed by the user.

## Verification

PlaybackSessionTest covers occurrence identity, protected current/history, priority, ordering, undo, cursor, natural reconciliation, checkpoint validation, revisions and stale results. QueueSessionStoreTest covers process restoration, source/context, managed playlist IDs, account isolation and malformed payload preservation. QueuePlaybackApiTest uses an isolated SecureStore namespace and HTTP fixtures for timestamp/duplicate payloads, 100-URI managed playlist batching and album context materialization. QueueEditorTest and library tests cover accessible per-occurrence actions, source display, explicit playlist save, empty/error states, removal of split menus and opening the same editor without Web login.

See [VALIDATION](../VALIDATION.md). Personal-phone updates use adb install -r only; instrumented suites run on the emulator. Never uninstall or clear personal app data for installation or test cleanup.
