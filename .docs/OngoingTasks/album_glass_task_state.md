# Album-driven glass player - InProgress - 4

- Date time: 2026-12-03 18:26 America/La_Paz
- Task objective: Album-derived ambient background, persistent album thumbnail in lyrics, refined translucent mini-player/bars, compact navigation, and sharing/settings inside the collapsible player card without a separate player top bar.
- Open questions: None; preserve existing theme identity, media controls, lyrics following and SDK fallback.
- Shared dependencies and references: D1. Existing Bitmap/Canvas, Compose animation, Coil artwork resolver and Material components; no new dependencies. Reference: user-provided Apple Music screenshot; existing PlayerScreen, PudinzinhoApp, MiniPlayer, Theme and AlbumArtworkRepository.
- Sub-tasks:
    - 1 Ambient palette - InDevReview
        - Test color extraction and readable dark/light tones; extract off the UI thread and animate only on artwork changes.
        - Dependencies: See D1.
        - Technology and module changes: core palette math; app artwork/background composables.
        - Definition of done:
            - [x] Palette tests and warm/cool artwork screenshots pass.
    - 2 Player card and glass chrome - InDevReview
        - Keep cover/title/media controls visible, embed sharing/settings in the collapsible card, remove player top bar, reduce bottom navigation height and use translucent album-tinted mini-player/bars.
        - Dependencies: See D1.
        - Technology and module changes: app player, navigation and mini-player UI.
        - Definition of done:
            - [x] Controls/accessibility preserved; screenshots show background continuity and compact navigation.
    - 3 Validation and handoff - InDevReview
        - Run CI with SDK fallback changes, inspect screenshots and update README/context/history.
        - Dependencies: See D1.
        - Technology and module changes: tests and documentation.
        - Definition of done:
            - [x] Build, tests and lint pass; physical Spotify follow-up recorded.

- Validation: CI run 115 on d501b2a passed unit tests, lint, debug/release builds, signature checks and all 55 Android 15 instrumented tests. Thirteen PNG captures exported. SDK routing includes eight unit regression cases; album palette includes four core cases. Warm/cool backgrounds, embedded player actions, 56dp transparent navigation, system-bar continuity and mini-player glass captures inspected visually.
- Developer follow-up: real Spotify device availability/reconnection and physical-device overlay/notification interactions still need review. Local Android bootstrap remained unavailable; CI supplied the Android checks. No ebook changes, merge or release.
- Evidence: https://github.com/KindermanBarros/Pudinzinho/actions/runs/47221031546 ; screenshots artifact 15782241922.

- 4 Review refinement - InProgress: add accessible seeking to collapsed card; share glass timeline with expanded controls; aggregate chromatic hue families instead of isolated RGB buckets, validate mixed dark artwork against supplied RAWFEAR reference. No new dependencies.
