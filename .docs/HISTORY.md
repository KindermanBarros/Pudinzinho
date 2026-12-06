# HISTORY

> **Sealed.** Edit only when the user explicitly asks.

[`HistoryRecords/history_records.md`](HistoryRecords/history_records.md) is the audit log of every modification an agent makes to the project. It is written for the human developers.

## Rules

- When you finish a modification (the task enters `InDevReview`, see [TASK_PLANNING](TASK_PLANNING.md#states)), append **one** entry for it. Doc-only changes count. If the review leads to more changes, append a new entry for them.
- **Don't read** `history_records.md`. Append only, and never edit or delete an entry.
- Get the timestamp in `America/La_Paz`. On POSIX use `TZ=America/La_Paz date '+%Y-%m-%d %H:%M'`. Then append:

```bash
cat >> .docs/HistoryRecords/history_records.md <<'EOF'

## <Modification objective>
**Date:** YYYY-MM-DD · **Time:** HH:MM · America/La_Paz

<One paragraph: what was changed and where (modules, files, docs). Name the checks that passed and the ones that could not run.>
EOF
```

