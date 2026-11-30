# ADR-0027: Detect clock skew between devices

- **Status:** Proposed
- **Date:** 2026-11-30
- **Deciders:** Maintainer (to decide)

## Context

Every operation carries a hybrid logical clock (HLC). `HlcClock.observe()` moves the local
clock past every remote HLC, with no bound. If one device's wall clock is far ahead (a wrong
date, a dead battery clock), its operations get HLCs in the future:

- Its field writes win every last-writer-wins conflict until real time catches up, so
  other people's later edits seem not to stick.
- Every device that syncs moves its own clock to that future time.
- Time-based rules (tombstone expiry, `gcHorizon`, history age) use these times.

Rejecting such operations would break convergence: devices with different clocks would
keep different states. See docs/research/crdt-techniques.md.

## Options

| Option | Pros | Cons |
|---|---|---|
| A. Detect and warn | No format or merge change; people fix the clock | The effect stays until the clock is fixed |
| B. Cap `observe()` at local wall time + limit | Stops the spread to other clocks | A later local edit can lose against the future write; this breaks "my latest edit wins" |
| C. Reject operations beyond a limit | Simple | Devices diverge; data loss |

## Proposal

Option A:

1. When a device reads an operation whose HLC wall time is more than **10 minutes** ahead of
   its own wall clock, it records the writing device and the offset (local only).
2. A device whose own wall clock is behind the newest observed HLC by more than 10 minutes
   (its clock is late) records that too.
3. The people and devices screen shows a warning on the affected device ("This device's
   clock is about 3 hours ahead"), and the device itself shows a banner with a hint to turn
   on automatic time.
4. No change to the format or to merging.

## Consequences

- People learn about wrong clocks and can fix them; data stays convergent.
- Writes made with the wrong clock keep their HLCs; they lose their lead only when real
  time passes them.
- Revisit option B if wrong clocks turn out to be frequent.
