# Firebase weekly recap sync

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md).

## Account mapping and auth

- `GoogleAccountPolicy` maps verified `google.com` emails: `kindbarros@gmail.com` -> `31owpvi6woahif2uq4jcpu6q2r5m` (Kinderman) and `lyndsaym49@gmail.com` -> `lyndsay000` (Lyndsay).
- `GoogleAuth` uses Credential Manager (`GetSignInWithGoogleOption`), exchanges the Google ID token via Firebase Auth REST (`accounts:signInWithIdp`), verifies identity via `accounts:lookup`, and stores the session in an isolated `SecureStore("firebase_session")` namespace.
- Token refresh checks `expectedUid` continuity and rejects unexpected account changes; `signOut()` increments a generation guard. Matching Google and Spotify partner identity is required before cloud writes.

## Firestore schema, rules and sync

- `recaps/{spotifyId}` stores server-stamped `updatedAt`. `recaps/{spotifyId}/plays/{sha256}` stores `trackUri`, `title`, `artistsJson`, `durationMs`, `playedAt`, and server-stamped `recordedAt`. No tokens, emails, or private profiles are stored in Firestore.
- `firestore.rules` allows both verified emails to read and restricts writes/deletes to the matching owner, enforcing field types, lengths, immutable `trackUri`/`playedAt`, and 7-day `playedAt` bounds.
- `RecapCloudStore` commits 200-observation batches, queries updates with `(recordedAt, __name__)` cursor pagination, defers advancing `cloud-cursor` when clock skew leaves `playedAt > nowMs`, and deletes observations older than 7 days.

## Configuration and validation

- Public OAuth/Firebase config lives in `app/src/main/res/values/firebase_config.xml` (project `pudinzinho`, `southamerica-east1`, billing disabled; Android OAuth client bound to debug SHA-1 `23:15:E6:17:B9:2A:4A:6B:7B:C3:C6:5F:F4:89:D6:3B:4D:90:BF01`).
- Six Firestore emulator tests pass; unauthenticated production reads return 403. Play Policy Insights report notes account/cloud-data erasure as a future Play-distribution item (not implemented in this private-app task). Live two-phone sync has not been exercised.
