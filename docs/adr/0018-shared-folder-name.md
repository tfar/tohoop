# ADR-0018: Shared folder name in tohoop.json

- **Status:** Accepted
- **Date:** 2026-11-29
- **Deciders:** Maintainer

## Context

With several folders (ADR-0017), people need a name for each, for example "Family Müller".
Everybody in the folder should see the same name. App 0.2.0 stops reading a device's
segments when it finds an unknown entity type, so a new synced entity would break it.

## Decision

We will store the name as the optional key `name` in `tohoop.json`, the repository marker.

- 0.2.0 ignores unknown keys in the marker, so it keeps working.
- A rename reads the marker with its ETag and writes it with `If-Match`. On a conflict it
  reads again and retries once.
- The onboarding shows the name before the user joins. Without a name, the app shows the
  folder path.
- Each device caches the name in its account settings and refreshes it on sync.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| New `repository` entity in the operation log | CRDT merge, history | 0.2.0 stops syncing until updated |
| Name only on each device | No format change | Not shared |

## Consequences

- Two renames at the same moment: one wins after the retry. That is acceptable for a name.
- The marker stays small and readable.
