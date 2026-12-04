# ADR-0050: A visible sync status

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Users of sync-based apps want to know that their changes reached the others (research of
2026-12-04). Tohoop shows a one-line status in the list overview (ADR-0002 sync).

## Decision

1. The overview's status line adds when the last sync finished ("Synced 5 min ago") and, if
   any, how many local changes wait for upload ("3 changes waiting").
2. A tap on the status line opens "Sync": per shared folder the last successful sync, the
   waiting changes, the last problem in plain words, and "Sync now".
3. Waiting changes are the operations in the device's outbox. No data changes.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Status per list | Precise | Sync works per folder, not per list |
| **Overview line and dialog** (chosen) | One place; plain words | One more dialog |

## Consequences

- The coordinator exposes the outbox size.
