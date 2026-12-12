# Feature delivery planning - InDevReview

- Date time: 2026-12-12 01:06 America/La_Paz
- Task objective: Record the ten-feature backlog, audit reusable integration points and prepare executable plans for numbered features 01/02, with unresolved decisions explicit before implementation.
- Open questions: Q1. Delivery order → user selected roadmap order: Fila Inteligente, then Nossa Trilha 2.0. Q2. Feature-specific product decisions remain in the linked plans.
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

Numbers identify specification sections. Delivery order is roadmap order: [Fila Inteligente](fila_inteligente_task_state.md) is InProgress, followed by [Nossa Trilha 2.0](nossa_trilha_task_state.md) (ToDo). Remaining features are queued for later.

| Feature | Task / acceptance focus | Dependencies to resolve |
|---|---|---|
| 01 — Dois Lados da Mesma Música | [Detailed task](dois_lados_task_state.md); independent submissions, private reveal, overlap, withdrawal, archive | Protected shared storage; canonical/version identity; playback coordinator |
| 02 — Cartinhas com Trilha | [Detailed task](cartinhas_task_state.md); authoring, delivery, discovery, revisit, overlay fallback | Recipient privacy; photos; shared observer; seek/replay decisions |
| 03 — Cápsula de Som | Private monthly contributions, agreed server-time opening, archive | Reveal foundation; shared opening agreement; incomplete capsule decision |
| 04 — Adivinha Quem Deu Play | Frozen weekly questions, independent answers, idempotent scoring | Eligible inputs; shared timezone; protected answers |
| 05 — Me Mostra Uma | Versioned 200-prompt bank, five diverse prompts, independent reveal | Prompt content; shared sessions; recent-prompt tracking |
| 06 — Quase Juntas | Deduplicated coincidences, explicit coverage and interval semantics | Shared observations; qualification threshold; timezone |
| 07 — Mapa das Nossas Músicas | Four layers, places, photos, chronological memories, offline list | Renderer/tile/geocoding selection; private photo storage; device measurements |
| 08 — Créditos Finais | Diary, immutable weekly chapters, soundtrack and archive | Diary/photos; weekly cutoff/timezone; ranking and regeneration decisions |
| 09 — Nossa Trilha 2.0 | Curtidas default, Minhas/Nossas, details, search, menus and discovery | Collection semantics; actual endpoint access; queue/session integration |
| 10 — Fila Inteligente | Occurrence-based queue, persistence, serialized coordination and reconciliation | Active-context experiment; queue commit UX; managed playlist consent |

## Audit findings

- :app already depends on platform-independent :core; manual AppContainer injection is established. Reuse it.
- GoogleAuth verifies the paired Google identities. Root firestore.rules derives ownership from verified identity and denies unknown collections. New private/shared documents require explicit rules and emulator tests.
- Firestore currently uses REST over OkHttp; no Firebase Android SDK, offline Firestore SDK or photo object storage is configured by the inspected stack. Persistent drafts/retries must be implemented explicitly.
- SpotifyPlayer already supplies monotonic playback anchors and SDK events; PlaybackCommandRouter centralizes existing controls. New experiences must consume these, with no new polling loop.
- FloatingLyricsService already owns overlay lifecycle and permission-dependent behavior. Preserve its close/disable semantics when adding letters.
- Existing tests use JUnit 4, MockWebServer, Compose instrumentation and Firebase emulator tests. Applied skills: android-cli and testing-setup. Preserve the existing architecture and test dependencies.
- No device was listed by adb devices. Runtime, screenshots and two-device background playback remain unverified.

## Handoff

Planning handoff preserved. User subsequently selected roadmap order; implementation now proceeds in the Fila Inteligente task, followed by Nossa Trilha 2.0. Numbered features 01/02 remain deferred.
