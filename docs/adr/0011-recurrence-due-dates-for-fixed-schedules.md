# ADR-0011: Recurrence and overdue order, with due dates for fixed schedules

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer
- **Supersedes:** ADR-0005
- **Amended by:** ADR-0042 (rule 1: weeks and calendar months)

## Context

ADR-0005 has two rules that give wrong results for fixed schedules:

- Rule 2 makes every repeating task that was never done due at its creation
  time. A task created on Tuesday for "every Monday" is then overdue at once.
- A completion counts only for the next scheduled date after the day it was
  done. If someone does the "every Monday" task on Sunday evening, it is due
  again on Monday.

The M1 implementation (`Scheduler` in `core/model`) showed both effects.

## Decision

Rules 1 and 3 to 6 of ADR-0005 stay the same. Rule 2 changes, and rule 7 is new.

1. **Recurrence kinds:**
   - `floating` (default): next due = last completion + interval.
   - `fixed`: next due follows a calendar rule (every N days from an anchor
     date, or given weekdays).
   - Interval unit is days. Weeks and months map to days only for display.
2. **Never done:**
   - A `floating` task without a completion is due at its creation time.
   - A `fixed` task without a completion is due at its first scheduled date
     on or after the creation day.
3. **Overdue ratio:** `(now − due) / interval`. The "most overdue" order sorts
   by this ratio, highest first. Ties sort by title.
4. **Default order:** each list has a shared `defaultSort` field (LWW):
   `manual`, `mostOverdue`, `alphabetical` or `tag`.
5. **Near-simultaneous completions:** all completion facts are kept. For
   statistics, completions of the same task within 30 minutes merge into one
   occurrence. Each user in that group gets credit.
6. **Time zone:** due dates use the device's local date. Completions store an
   instant (UTC) in the fact.
7. **Fixed schedules, which date a completion covers:** the newest completion
   covers the scheduled date with the fewest days to the completion day. On a
   tie, it covers the later date. The task is next due at the scheduled date
   after the covered one.

| Example (every Monday) | Covered date | Next due |
|---|---|---|
| Done on Monday | that Monday | the Monday after |
| Done on Sunday (one day early) | the next Monday | the Monday after that |
| Done on Wednesday (two days late) | the previous Monday | the next Monday |

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Keep ADR-0005 rule 2 for fixed schedules | One rule for all kinds | New fixed tasks show as overdue at once. |
| Count a completion for the next date after the completion day (ADR-0005 behavior) | Simple | Work done one day early does not count. |
| Nearest date with a configurable tolerance | Flexible | Another setting. "Nearest" already gives a tolerance of half an interval. |

## Consequences

- `Scheduler` needs the previous and next scheduled date around a completion.
- Tests in `core/model` cover: early and late completions, ties, never-done
  fixed tasks, and daylight saving changes.
- A completion half an interval late or more counts for the next date. Users
  see the task as done until the date after that.
