# Firebase weekly recap sync

Parent: [PROJECT_CONTEXT](../PROJECT_CONTEXT.md).

## Account mapping and auth

- `GoogleAccountPolicy` maps verified `google.com` emails: `kindbarros@gmail.com` -> `31owpvi6woahif2uq4jcpu6q2r5m` (Kinderman) and `lyndsaym49@gmail.com` -> `lyndsay000` (Lyndsay).
- `GoogleAuth` uses Credential Manager (`GetSignInWithGoogleOption`), exchanges the Google ID token via Firebase Auth REST (`accounts:signInWithIdp`), verifies identity via `accounts:lookup`, and stores the session in an isolated `SecureStore("firebase_session")` namespace.
- Token refresh checks `expectedUid` continuity and rejects unexpected account changes; `signOut()` increments a generation guard. Matching Google/Spotify identity still guards imported Web history and shared likes. New [SDK observations](../Listening/sdk_statistics.md) are separate and use Google identity alone, as explicitly authorized.

## Firestore schema, rules and sync

- `recaps/{spotifyId}` stores server-stamped `updatedAt`. `recaps/{spotifyId}/plays/{sha256}` stores `trackUri`, `title`, `artistsJson`, `durationMs`, `playedAt`, and server-stamped `recordedAt`. No tokens, emails, or private profiles are stored in Firestore.
- `firestore.rules` allows both verified emails to read and restricts writes/deletes to the matching owner, enforcing field types, lengths, immutable `trackUri`/`playedAt`, and 7-day `playedAt` bounds.
- `RecapCloudStore` commits 200-observation batches, queries updates with `(recordedAt, __name__)` cursor pagination, defers advancing `cloud-cursor` when clock skew leaves `playedAt > nowMs`, and deletes observations older than 7 days.
- A Spotify history failure preserves cached observations and still attempts Firebase. Each member download is isolated so a peer error cannot prevent own uploads; partial successful downloads remain visible even if another request fails. Google sign-in waits for canceled recap work before starting a replacement refresh.

## Shared likes

- `SharedLikesCloudStore` reuses GoogleAuth/OkHttp. `sharedLikes/{spotifyId}/parts/manifest` contains a SHA-256 revision, part count and server `updatedAt`; `000` through `099` contain the same revision and newline-separated Spotify track URIs (500 per part, 50,000 total). No track titles, emails or tokens are stored in these snapshots.
- Snapshot updates and obsolete-part deletion commit atomically. Readers fetch the manifest, skip unchanged cached content, and query at most 101 documents in one consistent snapshot. Incomplete/mismatched parts never overwrite SharedLikesStore. Empty snapshots propagate unlikes; missing snapshots retain the cache and show pending status.
- Explicit Web-history refresh can fetch saved tracks and transfer cached URI snapshots. Home no longer schedules five-minute Web-history/shared-likes polling. Spotify failure still permits cached Firebase transfer. “Nossas” reads the URI intersection; export/import remains optional. Google sign-out stops new sync jobs.
- Rules allow reads only to the two verified Google accounts and writes/deletes only to the owner derived from email/path. Both create/update validate exact fields, part IDs, URI format/size, count, revision bounds and manifest timestamp. Public queries, outsider/unverified/password accounts, cross-owner writes/deletes, schema pollution, invalid types, oversized fields and bad IDs are denied in emulator tests; ownership is in the path and cannot be reassigned by fields. No counters, arbitrary resource paths or privilege fields exist.

## Configuration and validation

- Public OAuth/Firebase config lives in `app/src/main/res/values/firebase_config.xml` (project `pudinzinho`, `southamerica-east1`, billing disabled; Android OAuth client bound to debug SHA-1 `23:15:E6:17:B9:2A:4A:6B:7B:C3:C6:5F:F4:89:D6:3B:4D:90:BF01`).
- Eight Firestore emulator tests pass, including the Android REST recap contract and two simulated phone identities exchanging shared likes/removals. Production rules passed a dry run and were deployed on 2026-12-04. The rules remain a prototype for developer review before broad distribution; account/cloud-data erasure is a future Play-distribution item. Real Google sign-in and live two-phone sync have not been exercised by the agent.

## Firebase compartilhado com Pudinzinho Lite

O clone `../Pudinzinho Lite` usa o mesmo Firebase em coleções `liteObservedRecaps/{firebaseUid}` e `liteObservedNowPlaying/{firebaseUid}`, restritas a Google verificado `elbarros2012@gmail.com` e ao próprio UID. Contribuições de letras usam quota/publicações Lite separadas. O irmão não tem leitura/gravação nas coleções originais. `firestore.rules` e os testes incluem as duas políticas para preservar o Lite nos próximos deploys do projeto base. As permissões das coleções originais permanecem preservadas.
