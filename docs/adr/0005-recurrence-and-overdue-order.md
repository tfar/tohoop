# ADR-0005: Recurrence and overdue order

- **Status:** Superseded by ADR-0011
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

Household tasks repeat ("clean bathroom every week", "clean sink every 3
days"). Lists need a shared default order, for example "most overdue first".
Two people can mark the same task done at nearly the same time.

## Decision

1. **Recurrence kinds:**
   - `floating` (default): next due = last completion + interval.
   - `fixed`: next due follows a calendar rule (every N days from an anchor
     date, or given weekdays).
   - Interval unit is days. Weeks and months map to days only for display.
2. **Never done:** a repeating task without a completion counts as due at its
   creation time.
3. **Overdue ratio:** `(now − due) / interval`. The "most overdue" order sorts
   by this ratio, highest first. Ties sort by title.
4. **Default order:** each list has a shared `defaultSort` field (LWW):
   `manual`, `mostOverdue`, `alphabetical` or `tag`.
5. **Near-simultaneous completions:** all completion facts are kept. For
   statistics, completions of the same task within 30 minutes merge into one
   occurrence. Each user in that group gets credit.
6. **Time zone:** due dates use the device's local date. Completions store an
   instant (UTC) in the fact.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Sort by absolute lateness | Simple | A late monthly task always beats a late daily task. |
| Count every completion separately | Exact log | Double counts when two people tap at once. |
| Only first completion counts | Clear rule | The second person gets no credit for real work. |

## Consequences

- All values are derived from facts, so they never conflict.
- Tests in `core/sync` must cover: floating and fixed due dates, never done
  tasks, merge window edges, and daylight saving changes.

## Decision outcome (2026-11-28)

- ✅ `floating` is the default. Merge window is 30 minutes.
- ✅ Every user in a merged group gets credit.
