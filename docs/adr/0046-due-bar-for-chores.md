# ADR-0046: A "how due" bar for repeating chores

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Chore apps such as Tody and Sweepy are praised for a bar per chore that fills up until the
chore is due, instead of hard deadlines (research of 2026-12-04). Tohoop already computes the
overdue ratio (ADR-0011 rule 3).

## Decision

1. Each repeating task row shows a thin bar. It fills from empty (just done) to full (due):
   fill = 1 + overdue ratio, between 0 and 1.
2. The bar uses theme colors: primary while not due, tertiary on the due day, error when
   overdue. The text ("Due in 3 days", "2 days overdue") stays and carries the meaning
   (AGENTS.md §8.2); screen readers skip the bar.
3. No data changes: the bar is derived.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Text only (today) | Simple | Hard to scan a long list |
| Room-based "dirtiness" view | Matches Tody | Tohoop has no rooms; lists play that role |
| **Bar per row** (chosen) | Scans fast; no new data | More visual weight per row |

## Consequences

- Rows of repeating tasks get taller by a few pixels.
