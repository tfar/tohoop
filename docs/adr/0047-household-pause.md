# ADR-0047: Pause the household's chores

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Users want a vacation mode, so chores do not pile up while away (research of 2026-12-04). The
maintainer chose a pause for the **whole shared folder**. The format has no folder entity in
the op log (the folder name lives in `tohoop.json`, ADR-0018), and a new entity type needs a
new major format (ADR-0021 rule 3).

## Decision

1. A pause is the pair of list fields **`pauseFrom`** and **`pauseUntil`** (ISO dates, format
   1.x). "Pause chores" writes them on every list of the folder in one change (one undo). A
   list created during a pause gets the same fields. The app shows the pause of the folder:
   the latest pause found on its lists.
2. While a list is paused, every occurrence of its repeating chores due from `pauseFrom` up to
   the day before `pauseUntil` is skipped, as in ADR-0043: it neither counts nor breaks a
   streak. The chores are next due on or after `pauseUntil`.
3. One-time tasks with a due date (ADR-0041) keep their date: a deadline does not pause.
4. "End pause" sets `pauseUntil` to today. Removing the pause clears both fields.
5. The list overview shows "Chores paused until …" with "End pause".

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Key in `tohoop.json` | One place | No undo, no history, outside the op log the scheduler reads |
| New folder entity | Clean model | New major format |
| Pause per list | Fine-grained | The maintainer chose the folder |
| **Fields on every list** (chosen) | Format 1.x; undo; the scheduler sees it per task | A list could differ after a conflict; the app writes all lists again on change |

## Consequences

- Older apps ignore the fields and show chores as due during the pause.
