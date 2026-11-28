# ADR-0016: Compaction rollout in two steps

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer
- **Amends:** ADR-0003, rule 4 (segment cleanup)

## Context

ADR-0003 lets each device delete its own old segments after compaction. Deleting files on
the server is the riskiest part of sync: a bug could lose data on every device.

## Decision

We will roll out compaction in two steps:

1. Writing snapshots, updating `HEAD.json` and reading from snapshots are **on** at once.
   They only add files.
2. Deleting old segments and snapshots (ADR-0003 rules 4 and 5) is behind the setting
   "Clean up old sync files", **off by default**, until the maintainer has run it against
   a real Nextcloud. A later change turns it on by default.

## Consequences

- The folder keeps growing until cleanup is on. Snapshots still keep new devices fast.
- Turning cleanup on by default needs no new ADR; it closes this rollout.
