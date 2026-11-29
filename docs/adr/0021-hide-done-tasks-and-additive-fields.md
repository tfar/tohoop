# ADR-0021: Hide done tasks, and additive fields in format 1.x

- **Status:** Accepted
- **Date:** 2026-11-29
- **Deciders:** Maintainer

## Context

Lists fill up with done items. Users want to hide them. A repeating household task should
leave the list when it is done and come back when it is due again. The setting must be
shared, like the sort order.

## Decision

1. A list gets the shared field `hideDone` (default false), set in the list menu.
2. With `hideDone`, done tasks and done shopping items are not shown. A repeating task is
   hidden from its completion until its due date (ADR-0011), then it reappears.
3. **Rule for format 1.x:** new fields on existing entity types are allowed in a minor
   change. Older apps keep them in the state and ignore them. New entity types, new
   operation kinds and `deleted` in `setFields` need a new major format.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Device-only toggle | No shared field | Each device must set it |
| Reappear some days before due | Earlier warning | One more setting per list |

## Consequences

- Hidden items are still in search and in statistics.
- The rule in item 3 guides later format changes.
