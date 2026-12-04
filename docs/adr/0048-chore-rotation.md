# ADR-0048: Chore rotation without ranking

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Chore apps are praised for fair rotation (research of 2026-12-04). Tohoop does not rank people
(ADR-0038), and the research shows that adults drop apps that keep score. The maintainer chose
a rotation that is **configurable** per chore.

## Decision

1. A repeating task can have a rotation: the task fields **`rotation`** (an ordered JSON array
   of user ids), **`rotationMode`** and, for weekly turns, **`rotationStart`** (ISO date).
   Format 1.x.
2. Modes:
   - `"afterDone"`: the turn is the person after whoever did the newest occurrence; with no
     occurrence, or a doer outside the rotation, the first person.
   - `"weekly"`: one person per calendar week (Monday to Sunday), in order from the week of
     `rotationStart`.
3. The row and All tasks show "Ben's turn". Anyone can still complete the chore. There are no
   points, no counts per person and no reminders to others.
4. The task editor sets the people, their order and the mode.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Fixed assignee | Simple | Not fair over time |
| Points and balance | Common in apps | Ranking; ADR-0038 rejects it |
| **Turns, configurable** (chosen) | Fair and cooperative | Turn after completion depends on who taps |

## Consequences

- Older apps ignore the fields: no turn shown.
