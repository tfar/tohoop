# ADR-0051: Effort and a "quick tasks" filter

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Users praise apps that help on low-energy days, for example by showing only short tasks
(research of 2026-12-04).

## Decision

1. A task gets the optional field **`effort`**: `"quick"` (a few minutes) or `"big"`. No
   field means normal. Format 1.x.
2. The task editor has "Effort: Quick / Normal / Big"; rows show "Quick" or "Big" as text.
3. All tasks (ADR-0035) and Plan the day (ADR-0040) get the filter "Quick tasks only". It is a
   setting of this device.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Minutes per task | Precise | Tedious to enter; false precision |
| **Three levels** (chosen) | Fast to set | Coarse |

## Consequences

- Older apps ignore the field.
