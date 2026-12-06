# Background lyrics contributions

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md). [Selection flow](lyrics_sources.md).

The user affirmed redistribution rights and authorized background publication. Only validated synchronized documents from external providers are eligible. Existing equal/better LRCLIB timing is retained. No Spotify credentials or user identity are sent to LRCLIB.

`LyricsPublisher` requests `POST /api/request-challenge`, solves SHA-256 proof-of-work off the UI thread, and sends `POST /api/publish` with a fresh single-use `X-Publish-Token`. The `lyricsfile` field preserves supplied line/word times and available source credits; absent end times are not invented. JSON-form YAML scalars are quoted and slash escapes normalized for safe parsing. [API contract](https://lrclib.net/docs.md).

`LyricsPublicationStore` uses existing GoogleAuth/Firestore REST. `lyricsPublicationQuota/global` holds UTC day, count, last reservation timestamp/key and server backoff. `lyricsPublications/{recordingHash}` holds public track metadata, fingerprint, reserved/submitted/failed state and server timestamps; no lyric body or account identifier is stored there. Only the two verified Google accounts may access this operational state.

Before any automatic upload, an atomic commit claims a previously unseen recording and increments the shared counter, using create/update-time preconditions. Rules enforce **10 reservations per UTC day**, at least **five minutes apart**, and server-timestamp integrity. Completion changes only state and completion time. Reservations cannot be deleted/reused, including after uncertain or failed uploads. This conservatively counts failures toward the cap and avoids ambiguous retries. A server `Retry-After` can extend the shared cooldown. Missing authentication/network/permission or conflicting writes skip publication.

The local contribution ledger suppresses redundant checks, but Firebase remains authoritative across phones/restarts. Background work belongs to the existing ViewModel/service lifecycle and does not delay display. Cancellation can leave a reserved entry; it is not automatically retried. Manual reviewed contributions remain a separate explicit workflow.

`LyricsCache` stores only verified word timing, bounded to 32 entries/seven days and excluded from backups. It preserves source credits; failed refreshes retain known timing. Payloads are local only and are never stored in the Firebase publication ledger.

2026-12-05: Too Sad's verified original recording received LRCLIB HTTP 201 after a fresh challenge. Immediate readback still served its older plain-text revision; no resubmission was made. The verified word document is retained privately while public visibility is checked.

Phone verification: Too Sad loaded 391 cached word segments in 88 ms. The phone had no Google session, so cloud registration and automatic publication were correctly disabled; its prior successful upload was marked locally without republishing. Live M-Provider token requests still returned API 401. Rules were deployed after 13 emulator checks passed.
