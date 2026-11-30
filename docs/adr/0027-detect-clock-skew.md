# ADR-0027: Detect clock skew between devices

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (accepted on 2026-11-30 by asking to implement it)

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

## Decision

Option A, detect and warn. The reference is the server clock:

1. The WebDAV client keeps the `Date` header of the newest server response and the local
   time it arrived. Nextcloud servers keep their clock in sync, so this is the best clock a
   device can see.
2. After each sync, a device compares its own clock with the server clock. An offset of more
   than **10 minutes** counts as wrong.
3. The device writes its offset, rounded to whole minutes, to the new device field
   `clockOffsetMinutes` (0 when the clock is right). It writes only when the state changes
   from right to wrong, back, or by more than 10 minutes, so this causes few operations.
   The write is not undoable (ADR-0019).
4. The device with the wrong clock shows a banner ("This device's clock is about 3 hours
   ahead. Turn on automatic date and time."). The people and devices screen shows a warning
   at that device on every device.
5. No change to merging. New field on an existing entity type, so format 1.x (ADR-0021).

### Change against the proposal

The proposal measured skew from the HLCs of received operations. A device that observed a
future operation takes over that time in its own HLC, and its later operations carry its
own device id; so the HLCs would blame devices with a correct clock. The server clock does
not have this problem. The maintainer accepted detect-and-warn; this is the measurement.

## Consequences

- People learn about wrong clocks and can fix them; data stays convergent.
- Writes made with the wrong clock keep their HLCs; they lose their lead only when real
  time passes them.
- Revisit option B if wrong clocks turn out to be frequent.
