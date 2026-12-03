# ADR-0043: One skip passes over all past occurrences

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Maintainer (decided in chat on 2026-12-03)
- **Amends:** ADR-0040 rule 2 (skip)

## Context

ADR-0040 rule 2 lets a skip pass over one occurrence: the chore is next due as if it had been
done on the skipped date. A chore that is overdue by several intervals then stays overdue
after a skip. A daily chore missed for three days needs three skips, for example after a
holiday.

## Decision

1. "Skip this time" passes over the open occurrence and every later occurrence whose date is
   before today. The chore is next due on its first occurrence from today on.
2. The skip writes one `postpone.<date>` = `"skip"` field (ADR-0040 rule 1) per passed-over
   occurrence, in one change. One undo brings all of them back (ADR-0036).
3. Statistics are as in ADR-0040 rule 3: each skipped occurrence neither counts nor breaks a
   streak.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| One skip per occurrence (ADR-0040 as written) | Each skip is visible in the history | Many taps after a holiday |
| A single "skip until" field | One field | A new field kind; the scheduler needs a second rule |
| **One skip field per passed-over occurrence** (chosen) | Format and scheduler stay as they are; one undo | Several fields after a long break (a few bytes each) |

## Consequences

- Older apps of format 1.x that know ADR-0040 read the same fields and show the same date.
- A long break writes many fields at once; the loop stops after 1000 occurrences.
