# Feature delivery planning - InDevReview

- Date time: 2026-12-12 13:54 America/La_Paz
- Task objective: Record the ten-feature backlog, audit reusable integration points and keep task plans aligned with the UX specification and confirmed product decisions.
- Open questions: Q1. Delivery order → roadmap order: Fila Inteligente, then Nossa Trilha 2.0, then Games cloud sync & Group 3 features. Q2. UX spec decisions confirmed (2026-12-12): 700 ms queue auto-apply superseded for the live queue on 2026-12-23; keep inline Unison/curator lyrics attribution; use Cloudflare R2 for shared photos; keep game Firestore sync/rules practical.
- Shared dependencies and references: D1. [User specification](../../.codex-attachments/556511c9-0561-41da-81a5-27249dfe189c/019c05ee-edba-4668-b81e-a5d1cc7bdc43/Pudinzinho-Feature-Specification.md): requested scope; existing attachment; confirmed source. D2. Existing :core/:app, GoogleAuth, Firestore REST/rules, SpotifyPlayer, PlaybackCommandRouter, PlaybackAnchor and floating service: reuse existing integration; no new dependency selected; source files inspected. D3. [Validation](../VALIDATION.md): existing required commands and device screenshots; no connected device at audit.
- Sub-tasks:
    - 1 Audit and record the delivery backlog - InDevReview
        - Inspect modules, shared identity, timing, playback and test infrastructure; record all ten features and first-pair plans. Confirm execution order before changing feature code.
        - Dependencies: See D1, D2, D3
        - Technology and module changes: None; planning documents only.
        - Definition of done:
            - [x] Existing integration points and validation commands inspected.
            - [x] Ten-feature backlog and detailed plans for numbered features 01/02 recorded.
            - [x] Documentation links, template headings and line limits checked.
    - 2 Prepare the first-pair task plans - InDevReview
        - Record separate plans for numbered features 01/02 with dependencies, product questions, storage/privacy work, UI integration, acceptance tests and documentation responsibilities. Keep implementation sequential: first feature through developer handoff, then second. Q1 remains required before selecting execution order.
        - Dependencies: See D1, D2, D3.
        - Technology and module changes: None; potential implementation changes are recorded in their responsible feature plans.
        - Definition of done:
            - [x] First and second numbered feature plans registered in TASK_PLANNING.
            - [x] Open decisions block dependent implementation rather than becoming assumed defaults.
    - 3 Validate planning documents and hand off - InDevReview
        - Check relative links, template headings and line limits; preserve unrelated ongoing work; append the documentation history record. Do not mark feature implementation complete.
        - Dependencies: Sub-tasks 1/2; See D3.
        - Technology and module changes: None.
        - Definition of done:
            - [x] Relative links resolve and each modified planning document is within 120 lines.
            - [x] Planning handed off; feature tasks remain ToDo and runtime checks remain unrun.

## Feature backlog

Numbers identify specification sections. Delivery order is roadmap order: [Fila Inteligente](fila_inteligente_task_state.md) (`InDevReview`), [Nossa Trilha 2.0](nossa_trilha_task_state.md) (`InProgress - 2`), [Dois Lados](dois_lados_task_state.md) (`InProgress - 2`) and remaining games/Group 3 features.

| Feature | Current state & focus | Dependencies / gaps to resolve |
|---|---|---|
| 01 — Dois Lados da Mesma Música | [InProgress](dois_lados_task_state.md); local prototype merged | Wire Firestore sync + practical rules fix; player/lyric entry; lyric range & reveal cards |
| 02 — Cartinhas com Trilha | [ToDo](cartinhas_task_state.md); `:core` engine only | Wire `:app` UI, overlay bubble trigger, Firestore rules & Cloudflare R2 photos |
| 03 — Cápsula de Som | Local prototype in `GamesScreen` | Wire Firestore sync, `agreeSoundCapsuleDate`, preset date alignment, R2 photos, countdown & annual archive |
| 04 — Adivinha Quem Deu Play | Minimal manual prototype in `GamesScreen` | Freeze 5-question weekly flow, confirm/explanation, partner waiting/scoreboard & Firestore sync |
| 05 — Me Mostra Uma | Local prototype in `GamesScreen` (26 prompts) | Expand to 200-prompt bank, session collection/export UI & Firestore sync |
| 06 — Quase Juntas | `:core` `CoincidenceAnalyzer` only (0% UI) | Extend Firestore play retention beyond 7 days, couple timezone, Sintonia UI & `Nossa Trilha do Mês` |
| 07 — Mapa das Nossas Músicas | `:core` models only (0% UI) | MapLibre/OSM selection, 4 layers, location sheet, R2 photos, filters & offline list fallback |
| 08 — Créditos Finais | `:core` `WeeklyCreditsBuilder` only (0% UI) | Daily diary/R2 photos, chapter editor, snapshots, reusable playlist & standalone presentation UX |
| 09 — Nossa Trilha 2.0 | [InProgress](nossa_trilha_task_state.md); partial UI | Fix `Curtidas` default, restore Playlists, add remaining subtabs/search/shelves & 7 track menu actions |
| 10 — Fila Inteligente | [InDevReview](fila_inteligente_task_state.md); private playlist editor | Spotify owns live order. Edit via a dedicated private playlist. Emulator checks passed. Verify live order and playback continuity on device |

## Audit findings

- :app already depends on platform-independent :core; manual AppContainer injection is established. Reuse it.
- GoogleAuth verifies paired Google identities; root `firestore.rules` owns collection access. Game sync is still local-only (`GamesStore`) and needs practical Firestore sync + rule fixes.
- Shared photos (Features 02, 03, 07, 08) will use **Cloudflare R2** (confirmed 2026-12-12, recorded in `TECH_STACK.md`).
- SpotifyPlayer supplies monotonic anchors and PlaybackCommandRouter serializes controls; FloatingLyricsService owns overlay lifecycle. Inline Unison/curator lyrics attribution stays enabled per `TECH_STACK.md`.
- Cross-cutting UX gaps identified in the 2026-12-12 audit: independent tab back stacks, `GamesScreen` `BackHandler`, 48 dp touch targets in Player/Overlay, reduced-motion support, skeleton loaders, cache-preserving refresh, and guided onboarding.
- Existing tests use JUnit 4, MockWebServer, Compose instrumentation and Firebase emulator tests. No device was listed by `adb devices` at audit time.

## Handoff

Backlog and task states reconciled against the 2026-12-12 UX specification audit. Ready to proceed with the next prioritized task.
