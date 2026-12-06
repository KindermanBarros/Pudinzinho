# Architecture decisions — Pudinzinho

Append-only record of changes to [`../ARCHITECTURE.md`](../ARCHITECTURE.md), oldest first. The entry format and the rules are in `ARCHITECTURE.md` § Decision record.

## Define initial architecture
**Date:** YYYY-MM-DD · **Time:** HH:MM · America/La_Paz

**Modification:** Established the documentation baseline for the existing <pattern>, the module and package boundaries, the lifecycle and resource ownership, and <the external contracts, if any>. Documented them in ARCHITECTURE.md. No application architecture was changed.

**Reason:** The architecture was documented from the code as it is, so future agents start from a verified baseline and not from assumptions. Templates and older guides were not treated as current.


## Record existing Pudinzinho architecture
**Date time:** 2026-11-29 20:43 America/La_Paz

**Modification:** Recorded app/core boundaries, Compose StateFlow and manual dependency container.

**Reason:** Establish the harness baseline without a migration.


## Reorganize :app into feature/domain subpackages
**Date:** 2026-12-03 · **Time:** 21:18 · America/La_Paz

**Modification:** Reorganized `:app` into cohesive subpackages under `data/` (`auth`, `network`, `preferences`, `spotify`, `lyrics`, `memories`) and `ui/` (`theme`, `components`, `navigation`, `state`, `home`, `memories`, `library`, `player`, `settings`, `share`, `floating`), moved `FloatingLyricsService`/`FloatingLyricsView` from `data/` to `ui/floating/`, extracted `PreferencesStore`, `MemoryCatalogRepository`, `AppUiState`, `QueueDraft`, and `SettingsScreen`, and mirrored all unit and instrumented test packages.

**Reason:** Improve maintainability, separate UI/service presentation from data repositories, and eliminate god-file coupling.