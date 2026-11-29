# ADR-0020: Task change history in the state and in snapshots

- **Status:** Accepted
- **Date:** 2026-11-29
- **Deciders:** Maintainer
- **Amends:** ADR-0003 (snapshot content)

## Context

Users want to see when a task changed, who changed it, and when it was done. Every field
register already has the HLC of its last write: the wall time and the device, so the user.
A full history of all changes needs more: the replaced values. Snapshots (ADR-0003) keep
only the current values, and new devices start from a snapshot.

## Decision

1. **Times from registers.** "Created", "last changed" and "done" (shopping items and tasks
   without repetition) come from the HLCs in the state. Repeating tasks use completions.
2. **History in the state.** The state keeps, per task, a list of changes: HLC and the
   changed fields with their new values (or "deleted"). Applying an operation adds an
   entry. Merging two states joins the lists by HLC, so merge stays commutative.
3. **History in snapshots.** The snapshot gets the optional key `history`. App 0.2.0
   ignores it. A snapshot written by 0.2.0 has no history, so history from before it is
   lost until all devices run 0.3.0 or later.
4. **Limits.** Per task, the newest 50 entries. Entries older than the tombstone horizon
   (400 days, ADR-0003) are dropped at compaction. Tasks that are deleted keep their
   history until their tombstone expires.
5. The editor shows the history newest first: time, the avatar of the person, and what
   changed.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Local operation table only | No format change | New devices see no history before they joined |
| History of all entity types | Complete | Larger snapshots; lists and tags change rarely |

## Consequences

- Snapshots grow with the number of tasks times at most 50 entries. The 32 MiB limit stays.
- The format stays 1.x: the key is optional and additive.
