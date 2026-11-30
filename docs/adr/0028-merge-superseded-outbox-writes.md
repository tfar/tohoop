# ADR-0028: Merge superseded field writes in the outbox

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (accepted on 2026-11-30 by asking to implement it)

## Context

Local changes wait in the outbox for the send delay (default 30 seconds) and then go up as
one segment. Each change is its own operation, also when a later change in the same outbox
writes the same field of the same entity again, for example:

- dragging a task several times (each drop writes `sortKey`, sometimes for all siblings),
- editing and saving a task twice,
- checking and unchecking an item.

With last-writer-wins registers, only the newest write of a field matters to other devices.
Delta-state CRDTs use the same idea: send the join of local changes, not each change. See
docs/research/crdt-techniques.md.

## Decision

1. When the outbox is encoded for upload, for `SetFields` operations: drop a field from an older
   operation when a newer operation in the same outbox, from this device, writes the same
   field of the same entity. Drop an operation that has no fields left.
2. Sets, deletes, completions and revokes stay as they are (their meaning depends on the
   history of adds and removes).
3. The outbox itself keeps every operation until the segment is accepted; the merge happens
   only in the uploaded segment. The merge is deterministic, so a retried upload has the
   same bytes (lost-response check, ADR-0002).
4. No format change; older apps read the result as usual.

## Options

| Option | Pros | Cons |
|---|---|---|
| Merge superseded field writes (proposal) | Smaller segments, fewer operations to replay | Other devices see fewer entries in the task history (ADR-0020) |
| Keep every operation | Full history on every device | More data, more work on every device |
| Merge all operation kinds | Most compact | Set and completion semantics make it risky |

## Consequences

- Segments get smaller after drag reorders and repeated edits.
- The task history on other devices shows one change instead of several made within the
  send delay.
- Undo (ADR-0019) is not affected: it writes new operations.
