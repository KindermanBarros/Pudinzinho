# TASK_PLANNING

Plan every task that modifies files before you edit anything. Questions and read-only analysis need no plan.

- Create `OngoingTasks/<task_name>_task_state.md`, with the task name in `snake_case`, and add it to [§ Ongoing tasks](#ongoing-tasks). Create the folder if it doesn't exist.
- If a task-state file for the same task already exists, resume from it instead of creating a new one.
- Keep the states current while you work, so an interrupted task can resume from the file.
- Edit only § Ongoing tasks in this file. Everything else changes only when the user explicitly asks.

## Decomposition

1. **Goal:** state it explicitly and concretely. A vague goal ("improve the product") decomposes poorly. If it's vague, sharpen it by asking; don't guess.
2. **Top-level sub-tasks:** identify the 3–7 major pieces of work.
3. **Granularity:** for each sub-task, ask: "Could I execute this directly, or does it still hide several steps?" Recurse until every leaf can be executed directly.
4. **Dependencies:** identify which sub-tasks must finish before others can start.
5. **Order:** order the sub-tasks, or mark them as parallelizable. This is the plan.
6. **Assign:** assign every leaf task to a sub-task. Each sub-task is one execution step.

## Planning standards

- Verify that files, contracts, modules and checks exist before you name them. Don't create structure only to complete a plan.
- **Dependencies:** verify the task's dependencies before you plan the implementation. Record existing and new dependencies in the sub-task's `Dependencies`, with their purpose, impact, decision status and source. Record a dependency that spans several sub-tasks once, in `Shared dependencies and references`, and link it from each affected sub-task. Write `None` when no dependency applies.
- **Technology and module changes:** list the technologies and modules that are added, changed or removed, with their purpose, impact and decision status. Record each change in its responsible sub-task, and link it from the other affected sub-tasks. If the change is also a dependency, reference its dependency entry instead of repeating the details.
- The responsible sub-task also covers the documentation updates (confirmed technology selections go into [TECH_STACK](TECH_STACK.md)) and the verification.
- Pending decisions go into `Open questions`, and they block every sub-task that depends on them.
- If you discover a new dependency, technology change or module change during implementation, update the plan before you introduce it.
- Use the template headings and terminology unchanged. Preserve unrelated work.

## States

| State | Meaning |
|---|---|
| `ToDo` | Planned, not started |
| `InProgress` | Being implemented. On the task, write `InProgress - <Nº>` with the number of the sub-task in progress |
| `InAgentValidation` | You are running the checks in [VALIDATION](VALIDATION.md) |
| `InDevReview` | Handed to the developer for review. Append the history record ([HISTORY](HISTORY.md)) when entering this state |
| `Done` | Validated and approved by the developer |

- Only the developer's approval moves a task or sub-task to `Done`. If the review asks for changes, move the affected sub-tasks back to `InProgress`.
- When the **task** is `Done`, delete its task-state file and remove its row from § Ongoing tasks.

## Template

```markdown
# <Task title> - <State>

- Date time: YYYY-MM-DD HH:MM America/La_Paz
- Task objective: <What done looks like, concretely.>
- Open questions: None | <1. Question → answer, once given>
- Shared dependencies and references: None | <D1. Name: purpose; impact; status (existing/new, confirmed/pending); source>
- Sub-tasks:
    - 1 <Sub-task title> - <State>
        - <One paragraph describing the steps to complete the sub-task.>
        - Dependencies: None | <Name: purpose; impact; status; source> | See D1
        - Technology and module changes: None | <Added/Changed/Removed name: purpose; impact; status>
        - Definition of done:
            - [ ] <Verifiable condition>
```

## Ongoing tasks

- [Draft releases](OngoingTasks/draft_releases_task_state.md) — InDevReview
- [UI test repair and release](OngoingTasks/ui_test_release_task_state.md) — InDevReview
- [Rebase ML Kit translation](OngoingTasks/rebase_ml_kit_translation_task_state.md) — InDevReview
- [Share translated lyrics](OngoingTasks/share_translated_lyrics_task_state.md) — InDevReview
- [Frosted listening insights](OngoingTasks/frosted_listening_insights_task_state.md) — InDevReview
- [Cached album covers](OngoingTasks/cached_album_covers_task_state.md) — InDevReview
- [Room music cache](OngoingTasks/room_music_cache_task_state.md) — InDevReview
- [Fila Inteligente](OngoingTasks/fila_inteligente_task_state.md) — InProgress
- [Nossa Trilha 2.0](OngoingTasks/nossa_trilha_task_state.md) — InProgress
- [Feature delivery planning](OngoingTasks/feature_delivery_task_state.md) — InDevReview
- [Dois Lados da Mesma Música](OngoingTasks/dois_lados_task_state.md) — InDevReview
- [Cartinhas com Trilha](OngoingTasks/cartinhas_task_state.md) — ToDo
- [Lite shared Firebase](OngoingTasks/lite_shared_firebase_task_state.md) — InDevReview
- [Publish optimized release APK](OngoingTasks/optimized_release_task_state.md) — InDevReview
- [Home screen editorial redesign](OngoingTasks/home_screen_redesign_task_state.md) — InDevReview
- [Resume theme and game covers](OngoingTasks/resume_theme_and_game_covers_task_state.md) — InDevReview
- [Refatoração arquitetural de estado e reprodução](OngoingTasks/architecture_refactor_task_state.md) — ToDo
- [Harden Motorola / Android 15–17 playback and icon crashes](OngoingTasks/motorola_crash_hardening_task_state.md) — InDevReview
- [Fix SnakeYAML R8 crash, Spotify SDK connection and media access](OngoingTasks/release_crash_spotify_media_fix_task_state.md) — InDevReview
- [Private APK inputs](OngoingTasks/private_apk_task_state.md) — InDevReview
