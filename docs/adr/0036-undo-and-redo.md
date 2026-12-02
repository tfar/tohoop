# ADR-0036: Undo and redo

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Maintainer (decided in chat on 2026-12-02)

Supersedes [ADR-0019](0019-undo-with-compensating-changes.md). Rules 1, 3 and 4 stay the same.
Rule 2 adds redo.

## Context

ADR-0019 gives the user an undo history of their own changes, and says "There is no redo".
The maintainer's UI guidelines ask for undo and redo in editors: `canUndo` and `canRedo` in
an immutable UI state, a history that a new change cuts off, and Ctrl+Z / Ctrl+Shift+Z.

Undo writes compensating changes (ADR-0019 rule 1). Sync format 1.x cannot restore a
deleted entity, so a creation that undo removed cannot come back with the same id.

## Decision

1. **Undo writes a compensating change.** Each command records the inverse of what it
   changed: the old field values, the added or removed tags, or the completion to revoke.
   Undo applies the inverse as a normal local change, so it syncs like any other change.
2. **Undo and redo history of the user's own changes, this session.**
   - Undo goes back step by step: the Undo button in the header, and on desktop Ctrl+Z
     (Cmd+Z on macOS).
   - **Redo** applies an undone change again: the Redo button in the header, and on
     desktop Ctrl+Shift+Z (Cmd+Shift+Z on macOS). Redo also writes normal changes, so it
     syncs. Redo is again undoable.
   - When undo runs, the coordinator records the inverse of the undo. That inverse is
     the redo step.
   - A new change clears the redo history. A change by another person does not.
   - **No redo after an undone creation.** Undo of a new item deletes it, and the
     format cannot restore it. That undo clears the redo history, because older redo
     steps can depend on the item.
   - A snackbar with "Undo" appears after a delete and after marking something done,
     also when redo repeats such a change. Other changes show no snackbar.
   - Changes by other people are never undone or redone.
   - The ViewModel exposes `canUndo` and `canRedo` together in one immutable state.
3. **Deletes wait.** A delete hides the item at once, but the delete operation is written
   only when the snackbar closes (8 seconds), when the user makes another change, or when
   the app goes to the background. Until then, undo cancels it, and redo hides it again.
   After that, the delete is final and leaves the undo history.
4. If a field changed again on another device after the user's change, undo and redo still
   write their values. Last writer wins, as for any edit.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Keep undo only (ADR-0019) | No work | Does not meet the UI guidelines; an accidental undo cannot be taken back |
| Redo from stored forward steps of each command | Independent of undo | Commands must record two step lists; the steps can go stale after undo |
| **Redo as the captured inverse of the undo** (chosen) | Reuses `captureInverse`; always matches the state after the undo | No redo after an undone creation |

## Consequences

- `SyncCoordinator` gets `redo()` and `redoable`. The history keeps at most 50 redo steps,
  as for undo.
- The task editor needs no history of its own: it edits a local draft and writes one
  change on save, so there are no continuous edits to debounce.
- Redo history lives in memory and ends with the session, as undo history does.
- The native macOS app (ADR-0033) gets the same commands when its list screen is built.
