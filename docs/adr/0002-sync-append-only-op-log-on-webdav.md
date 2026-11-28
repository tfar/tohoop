# ADR-0002: Sync with an append-only operation log on WebDAV

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

The only shared storage is a WebDAV folder (Nextcloud first). WebDAV has no
server-side logic. Several devices write while offline. Operational transform
needs a central sequencer, so it does not fit. General CRDT libraries (Yjs,
Automerge, Loro) target rich documents and have no mature Kotlin
Multiplatform version. Our data is records with fields, sets and facts. Simple
CRDTs cover it.

## Decision

We will store all changes as an append-only operation log.

### Files

- Each device writes only into `ops/<deviceId>/`. No two devices write the
  same file.
- A sync writes one **segment** `ops/<deviceId>/<seq>.jsonl.zst`. `seq` is a
  10-digit, zero-padded, gap-free counter per device. A segment holds one or
  more operations, one JSON object per line. The file is compressed with
  zstd (one frame per file).
- Segments are immutable. The device writes with `If-None-Match: *`. If the
  file exists (a retry after a lost response), the device reads it back and
  compares it.
- A reader accepts a segment only if it decompresses and every line parses. Otherwise it retries
  the segment at the next sync. A missing `seq` stops reading for that device
  until the gap fills.
- `tohoop.json` at the root holds `formatVersion` and `repoId`. A device
  refuses to write to a repository with a higher major `formatVersion`.

### Clocks

- Each operation carries a hybrid logical clock (HLC):
  `(wallMillis, counter, deviceId)`. The triple gives a total order.
- A device advances its HLC past every HLC it reads. This keeps causal order
  even when device clocks drift.

### Operation format (format version 1)

```json
{"hlc":"0001764327600000-0000-dev_7f3a","op":"set","type":"task","id":"0193…","fields":{"title":"Milk","listId":"0193…"},"user":"usr_…"}
```

| `op` | Meaning | CRDT rule |
|---|---|---|
| `set` | Set one or more fields of an entity. Creates the entity if needed. | Last-writer-wins per field, by HLC |
| `add` / `remove` | Add or remove a member of a set field (tags, favorites) | Add-wins observed-remove set. `add` carries a tag id. `remove` names the tag ids it saw. |
| `complete` | Record a completion fact | Grow-only set, keyed by operation id |
| `revoke` | Undo a completion by id | Removes the fact. Revocation wins. |
| `delete` | Mark an entity deleted | LWW on the `deleted` field. Tombstone is kept (ADR-0003). |

### Derived data

- "Last done", "done by", counts and "most overdue" order are calculated from
  completion facts. They are never stored as fields.
- List hierarchy uses a LWW `parentId`. If concurrent moves create a cycle,
  the materializer breaks it in a fixed way: it ignores the `parentId` write
  with the highest HLC in the cycle. All devices get the same tree.
- Manual order uses LWW fractional index strings (`sortKey`). Ties sort by id.

### Change detection

- The device reads the repository folder ETag with `PROPFIND Depth: 0`. If the
  ETag did not change since the last sync, it stops. Nextcloud updates folder
  ETags when content below changes.
- Otherwise it lists `ops/` with `PROPFIND Depth: 1` per device folder.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Uncompressed JSON Lines | Readable without tools | Larger uploads on slow mobile links. |
| One file per operation | Simplest | Many small WebDAV requests. Slow on Nextcloud. |
| One shared state file with `If-Match` | Few files | Every write is a compare-and-swap. Concurrent devices retry often. Offline edits need a three-way merge. |
| Automerge or Loro through native bindings | Proven CRDT | No stable KMP binding. Native libraries on every platform. Binary format is hard to inspect. |
| CalDAV (VTODO) | Existing standard | No completion history per person. Limited hierarchy and tags. |

## Consequences

- Merge logic is pure Kotlin in `core/sync` and can be tested without I/O.
  Tests must prove convergence: any order of the same operations gives the
  same state.
- The log grows. ADR-0003 handles compaction.
- Developers need `zstd -dc` to read segments by hand. A debug screen in
  the app can show decoded operations.
- The JSON format is a public contract between app versions. A change to it
  needs a new format version and a migration plan (AGENTS.md §11.2).
- Clock skew larger than the LWW window can make an older edit win. The HLC
  limits this, and it is acceptable for a household app.

## Decision outcome (2026-11-28)

- ✅ Operation log design accepted.
- ✅ Segments and snapshots are JSON Lines / JSON, compressed with zstd
  (`.jsonl.zst`, `.json.zst`). Library: zstd-jni (ADR-0007).
