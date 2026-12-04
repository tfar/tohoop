# ADR-0044: Personal reminders at a set time

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

The research of 2026-12-04 ranks timed reminders with Done and Snooze in the notification as
the most valued missing feature. Tohoop has only the daily summary (ADR-0013). The maintainer
chose **personal** reminders: each person sets their own, and nobody else sees or gets them.

## Decision

1. A reminder is the user field **`remind.<taskId>`** on the user's own record (format 1.x,
   like `notify.<listId>` of ADR-0013). It syncs to all devices of that person only.
   - `"HH:MM"`: at that time on the task's due date — each occurrence of a repeating task, or
     the due date of a one-time task (ADR-0041).
   - `"YYYY-MM-DDTHH:MM"`: once at that local time, for a task without a due date.
   - Null removes it.
2. A reminder fires for an open task only. A done, skipped or postponed occurrence moves it
   with the due date; a paused household (ADR-0047) gets no chore reminders.
3. The notification names the task and its list and has two actions: **Done** (a completion or
   "done", as the check does) and **Snooze** (one hour, on this device only). A tap opens the
   list.
4. Each device remembers locally which reminders it has shown, so each occurrence alerts once
   per device.
5. Timing is **inexact**: Android uses `setAndAllowWhileIdle`, which needs no new permission
   and may be some minutes late. The native macOS app checks every minute while it runs (also
   in the menu bar, ADR-0025) and shows system notifications with the two actions. The JVM
   desktop app checks the same way and has no actions (tray notifications cannot carry them).

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Shared reminder time per task | One setting for all | Everyone gets every alert |
| Exact alarms | To the minute | Needs the "Alarms & reminders" permission (`SCHEDULE_EXACT_ALARM`) |
| **Personal, inexact** (chosen) | No new permission; nobody is nagged by others' reminders | Minutes late on Android in deep sleep |

## Consequences

- New strings in three languages; a "Reminder" section in the task editor.
- Older apps ignore the fields: no reminders there, nothing breaks.
