# ADR-0039: Sort direction, and the order of the list overview

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Maintainer (decided in chat on 2026-12-03; issue #54)

## Context

Issue #54 asks for the ability to reverse the sort order and for "better sorting of lists
altogether". A list has a shared default sort mode (ADR-0011 rule 4): manual, most overdue,
alphabetical or by tag. The list overview shows lists only in their manual tree order.

## Decision

1. A list gets the shared field **`sortReversed`** (default false), next to `defaultSort`. It
   is an additive field (ADR-0021 rule 3). The sort menu of the list has "Reverse order".
2. Reversing turns around the order **inside each section**: the sections (tags, Done) keep
   their order, and done items stay last. Sub-tasks stay under their parent.
3. In manual order, "Reverse" shows the newest items first. Drag and "Move up/down" are off
   while the order is reversed, as for any order that is not the stored one.
4. The **list overview** gets a sort setting with Manual (the stored tree order, the default),
   Name, Most open tasks and Most overdue. It sorts lists among their siblings; sub-lists stay
   under their parent, and favorites use the same order. The setting is per device
   (`ViewPreferences`): the overview is a personal view, and it also covers the merged
   overview of all folders (ADR-0032).
5. Sorting by name uses the same order as the alphabetical sort of tasks (case-insensitive),
   so lists and tasks sort alike.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Reverse per device only | Nothing new syncs | Differs from the shared sort mode it reverses; confusing in a household |
| **Shared reverse + per-device overview sort** (chosen) | Same rule as the sort mode; overview stays personal | Two places to look for sort settings |
| Shared overview sort | One order for everyone | There is no shared entity for "the overview" (a new entity type, ADR-0021 rule 3) |

## Consequences

- New list field `sortReversed`; older apps ignore it and show the order not reversed.
- New device setting `overviewSort`.
- New strings in three languages: "Reverse order" and the overview sort names.
