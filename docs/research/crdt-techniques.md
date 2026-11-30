# Modern CRDT techniques: what fits Tohoop

- **Date:** 2026-11-30
- **Scope:** which newer CRDT techniques improve Tohoop's sync (ADR-0002, ADR-0003, ADR-0016,
  ADR-0019, ADR-0020, ADR-0022). Research only; no sync code changes.

## Tohoop's sync today

| Part | Design |
|---|---|
| Transport | Per-device append-only segment files on WebDAV, read by every device (ADR-0002) |
| Clock | Hybrid logical clock (HLC) per operation; device id breaks ties |
| Data types | Last-writer-wins (LWW) register per field; add-wins set for tags and favorites; completions as add-only facts with revoke |
| Order | Fractional `sortKey` per item (LWW), compared among siblings |
| Trees | Lists and sub-tasks: LWW `parentId`, cycles broken at read time (ADR-0002, ADR-0022) |
| Size | Snapshots with compaction; tombstones kept 400 days, then `gcHorizon`; JSON + zstd (ADR-0003) |
| Undo | Compensating operations (ADR-0019) |

The data is small (a household: hundreds to a few thousand entities). Text fields are short
and edited by one person at a time. There is no server process, only a WebDAV store with
conditional writes.

## Assessment

| Technique | What it solves | Fit for Tohoop | Verdict |
|---|---|---|---|
| Tombstone-free or compact **sequence CRDTs** (Fugue, Eg-walker, Diamond Types, ESBT) | Large identifiers, tombstones and interleaving in collaborative **text** and long sequences | No collaborative text. Item order is one fractional key per item; two concurrent inserts at the same place can get the same key and are then ordered by id, but runs of text cannot interleave. | **Not now.** Revisit if task notes become collaboratively edited text; concurrent edits of one task's notes keep only the last one today. |
| **Garbage collection by causal stability** (version vectors) | Tombstones and old metadata that pile up | Tombstones are small and expire after 400 days. Devices publish what they *wrote* (frontier), not what they *read*, so causal stability is not known. It would need read receipts per device. | **Not now.** Measure snapshot size first; adopt only if tombstones become a noticeable share. |
| **Delta-state CRDTs** | Full-state shipping, strict causal delivery | Segments already are small deltas; snapshots are the full state. One idea from delta mutators fits well: merge superseded field writes in the outbox before upload. | **Adopt in part:** proposed in ADR-0028. |
| **Hybrid logical clocks** | Wall-clock trust, small causal metadata | Already used. Missing: a bound on clock skew. One device with a wrong clock (for example a year ahead) moves every clock forward and wins all LWW conflicts until real time catches up. | **Adopt:** skew detection proposed in ADR-0027. |
| **High-performance runtimes** (Yjs, Automerge, Loro, Diamond Types) | Fast merges, compact binary formats, undo | No first-class Kotlin/JVM binding was found; Rust cores would need native libraries for Android and desktop (and 16 KB page support). They model JSON documents and text; Tohoop's rules (completion facts, statistics, compaction, read-time tree rules) would sit on top anyway. | **Not adopt.** |
| **Compact binary encoding** | Payload size, parse speed | JSON + zstd is small at household scale. A binary format needs format 2.0 (ADR-0021). | **Revisit with format 2.0.** |
| **Move operation for replicated trees** (Kleppmann et al.) | Cycles and lost subtrees under concurrent moves | Tohoop breaks cycles at read time, deterministically (newest parent write in a cycle is ignored), which gives the same convergence for its small trees. | **Already covered.** |
| **Transactions over CRDTs** (AntidoteDB) and server ordering | Invariants that merging cannot keep | Tohoop keeps its invariants with deterministic read-time rules (cycles, one sub-task level) and uses conditional writes for `HEAD.json`. There is no server to order operations. | **Not needed.** |
| **Undo and history** | Local undo in collaborative data | Already covered by compensating operations (ADR-0019) and task history (ADR-0020). | **Already covered.** |

## Recommendations

1. **ADR-0027 (Proposed): detect clock skew.** Warn when a device's clock is far ahead or
   behind, and name the device. No format change.
2. **ADR-0028 (Proposed): merge superseded field writes in the outbox.** Fewer operations
   per upload after drag reorders and repeated edits. No format change.
3. Later, with data: measure snapshot and segment sizes on real repositories before any
   work on tombstone GC or binary encoding.

## Sources

- Weidner, Kleppmann: *The Art of the Fugue: Minimizing Interleaving in Collaborative Text
  Editing*, [arXiv:2305.00583](https://arxiv.org/abs/2305.00583).
- Gentle, Kleppmann: *Collaborative Text Editing with Eg-walker*, EuroSys 2025,
  [arXiv:2409.14252](https://arxiv.org/abs/2409.14252);
  [blog post](https://martin.kleppmann.com/2025/04/02/eg-walker-collaborative-text.html).
- *ESBT: A Scalable and Deterministic Sequence CRDT for Distributed Collaborative Editing*,
  [arXiv:2607.28101](https://arxiv.org/pdf/2607.28101) (date not checked).
- Almeida, Shoker, Baquero: *Delta State Replicated Data Types*,
  [arXiv:1603.01529](https://arxiv.org/abs/1603.01529).
- Kulkarni et al.: *Logical Physical Clocks* (hybrid logical clocks), OPODIS 2014.
- Kleppmann, Mulligan, Gomes, Beresford: *A highly-available move operation for replicated
  trees*, IEEE TPDS 2022.
- Loro: [repository](https://github.com/loro-dev/loro) and
  [Eg-walker notes](https://loro.dev/docs/advanced/event_graph_walker); no official
  Kotlin/JVM binding found on 2026-11-30.
