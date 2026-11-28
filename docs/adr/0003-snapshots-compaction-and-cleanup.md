# ADR-0003: Snapshots, compaction and cleanup

- **Status:** Accepted
- **Partly amended:** cleanup rollout by ADR-0016.
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

The operation log from ADR-0002 grows without limit. A new device must not
read years of segments. Old completions are needed only as counts and a last
done date. Deleted entities need tombstones, or late operations from an
offline device would bring them back.

## Decision

We will compact the log into immutable snapshots.

1. **Snapshot content:** the full merged state, the HLC of every field, the
   open set tags, the **frontier** (last included `seq` per device) and the
   `gcHorizon` HLC.
2. **Write:** any device may compact, at most once per 24 hours. It writes
   `snapshots/<hlc>-<deviceId>.json.zst`, then updates `HEAD.json` with
   `If-Match: <old ETag>`. On `412 Precondition Failed`, another device
   compacted first. The device reloads `HEAD.json` and drops its own snapshot.
3. **Completions:** a snapshot keeps the last 90 days of completion facts per
   task in full. Older facts fold into counters per task, per user and per
   month, plus the last done date. Statistics older than 90 days have month
   resolution.
4. **Segment cleanup:** a device deletes only its own segments. It deletes a
   segment only when the current snapshot includes it and the snapshot is
   older than 30 days. A reader that gets `404` for a segment reloads `HEAD.json`.
5. **Snapshot cleanup:** keep the current and the previous snapshot. A device
   deletes older snapshots that it wrote.
6. **Tombstones:** deleted entities keep a marker (`id`, `deleted`, HLC) for
   400 days. Then they leave the snapshot, and `gcHorizon` moves forward.
7. **Long offline devices:** a device whose last sync is older than
   `gcHorizon` discards its unsent outbox, shows a message, and reloads from
   the snapshot. Operations with an HLC older than `gcHorizon` are ignored.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| No compaction | Simple | New devices read all history. Folder grows forever. |
| Elected compactor device | No races | Needs a leader. The leader can be offline for weeks. |
| Keep all completion facts forever | Exact daily statistics | Snapshot grows with every completion. |

## Consequences

- Sync stays correct when a device that was offline for weeks returns, as long
  as it is inside the 400-day window.
- Correctness of `If-Match` on `HEAD.json` depends on the server. Verify it on
  Nextcloud in an integration test before M7.
- Statistics older than 90 days lose day resolution.

## Decision outcome (2026-11-28)

- ✅ Numbers accepted: 90 days of full history, 30-day segment grace period,
  400-day tombstones.
