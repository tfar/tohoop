# ADR-0019: Undo with compensating changes

- **Status:** Superseded by [ADR-0036](0036-undo-and-redo.md)
- **Date:** 2026-11-29
- **Deciders:** Maintainer

## Context

Users want to undo their own changes, also after a swipe gesture. The operation log is
append-only (ADR-0002), and other devices may already have the change. The sync format has
no way to restore a deleted entity: app 0.2.0 rejects `deleted: false`.

## Decision

1. **Undo writes a compensating change.** Each command records the inverse of what it
   changed: the old field values, the added or removed tags, or the completion to revoke.
   Undo applies the inverse as a normal local change, so it syncs like any other change.
2. **A history of the user's own changes, this session.** Undo goes back step by step,
   with the Undo button in the header, and on desktop with Ctrl+Z (Cmd+Z on macOS). A
   snackbar with "Undo" appears after a delete and after marking something done, the
   changes that happen by mistake most often, also by a swipe. Other changes show no
   snackbar, so editing stays quiet. There is no redo. Changes by other people are never
   undone.
3. **Deletes wait.** A delete hides the item at once, but the delete operation is written
   only when the snackbar closes (8 seconds), when the user makes another change, or when
   the app goes to the background. Until then, undo cancels it. After that, the delete is
   final and leaves the undo history.
4. If a field changed again on another device after the user's change, undo still writes
   the old value. Last writer wins, as for any edit.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Restore operation, format 1.1 | Deletes undoable any time | 0.2.0 stops syncing |
| Restore a deleted item as a copy | No format change | New ids: a repeating task loses its completions |
| Snackbar for the last change only | Simple | No history |

## Consequences

- A pending delete is lost if the process is killed in the 8 seconds. The item then
  reappears, which is safe.
- Undo history lives in memory and ends with the session.
