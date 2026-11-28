# ADR-0013: Notifications for due household tasks

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

Requirements (design §1, G10):

1. Notifications have **shared settings** with a **personal override**.
2. A notification that user A dismisses on one device closes on A's **other devices**.

Constraints:

- No server: devices learn about changes only on sync (5 minutes in the foreground, 30
  minutes in the background, never in battery saver mode).
- Android 14 (minSdk 34) and later: `POST_NOTIFICATIONS` is a runtime permission. Exact
  alarms need `SCHEDULE_EXACT_ALARM`, which is denied by default, or `USE_EXACT_ALARM`, which
  Play allows only for alarm and calendar apps.
- New entity types or operation kinds break older app versions (ADR-0002: unknown
  operations stop reading a device). New *fields* on existing entities are safe.
- Only repeating tasks have due dates (ADR-0011). One-time tasks have none.

## Options

### A. What triggers a notification

| # | Option | Notes |
|---|---|---|
| A1 | One daily summary at a set time: "3 household tasks are due" | Few notifications, simple to dismiss |
| A2 | One notification per task when it becomes due | More precise, can be noisy |

### B. Where settings live

| # | Option | Pros | Cons |
|---|---|---|---|
| B1 | Shared settings on the **list** (on/off, time of day). Personal override per **user**, stored as fields on the user entity (`notify.<listId>`), so it applies on all of the user's devices | Matches G10. Only new fields, no format break | Override per device is not possible |
| B2 | Shared settings on the list, override per **device** (local preference) | Simple, no sync | User must set it on each device; does not match "personal" |

### C. How a dismissal reaches the user's other devices

| # | Option | Pros | Cons |
|---|---|---|---|
| C1 | Last-writer-wins field on the user entity: `dismissed.<taskId>` = due date of the dismissed occurrence (or `summary` = date for A1). Each device cancels notifications that are at or before it. | One value per task: data does not grow. No format break | Arrives with the next sync, not at once |
| C2 | Add-wins set of dismissed occurrences | Keeps all dismissals | Grows without limit, needs cleanup in compaction |
| C3 | New operation kind `dismiss` | Explicit | Breaks older app versions (ADR-0002) |

Completing a task always closes its notification on all devices of all users, through
the completion fact (no extra data).

### D. Scheduling on Android

| # | Option | Pros | Cons |
|---|---|---|---|
| D1 | WorkManager one-time work at the reminder time (existing dependency) | No extra permission besides `POST_NOTIFICATIONS`. Respects Doze | Can be late by about 15 minutes, more in Doze |
| D2 | AlarmManager inexact window (`setWindow`) | Usually closer to the set time | More platform code. Still inexact without the exact alarm permission |
| D3 | Exact alarms | On time | Permission denied by default; Play policy risk |

### E. Desktop

| # | Option | Notes |
|---|---|---|
| E1 | Notify only while the app runs, through the Compose tray notification API | No background process |
| E2 | Start with the OS and run in the tray | Needs autostart setup per OS (M8 packaging) |

## Recommendation

**A1 + B1 + C1 + D1 + E1.** A daily summary fits household chores and keeps noise low.
B1 and C1 add only fields, so older app versions keep working. D1 needs no new dependency and
no exact alarm permission. E1 avoids new desktop infrastructure before packaging (M8).

```mermaid
sequenceDiagram
  participant P as Phone (Anna)
  participant R as Shared folder
  participant L as Laptop (Anna)
  P->>P: 18:00 summary "3 tasks due"
  L->>L: 18:00 summary "3 tasks due"
  P->>P: Anna dismisses
  P->>R: set user anna: dismissed.summary = 2026-11-28
  L->>R: sync (≤ 5 min in foreground)
  L->>L: dismissed.summary ≥ today → cancel notification
```

## Decision

We will use **A1 + B1 + C1 + D1 + E1** (accepted by the maintainer on 2026-11-28):

1. **Trigger (A1):** one daily summary of the repeating tasks that are due or overdue in
   lists with notifications on.
2. **Settings (B1):** each list has a shared on/off setting (`notify`). Each user can override
   it per list with fields on the user entity (`notify.<listId>`: on, off or not set). The
   summary time is a personal setting on the user entity (`notifyTime`, default 18:00): one
   summary has one time.
3. **Dismissal (C1):** dismissing the summary sets `dismissed.summary` on the user entity to
   the local date. Each device of the user cancels a shown summary whose date is at or before
   it. Completing a task updates or closes the summary on all devices.
4. **Android (D1):** WorkManager one-time work at the summary time. `POST_NOTIFICATIONS` is
   requested in context, with a rationale, when the user turns notifications on.
5. **Desktop (E1):** tray notifications only while the app runs.

## Consequences

- New Android permission `POST_NOTIFICATIONS`, requested in context when the user turns on
  notifications for a list, with a rationale (AGENTS.md §7.4).
- New fields: list `notify`; user `notifyTime`, `notify.<listId>`, `dismissed.summary`.
- Dismissals arrive on other devices with the next sync. In battery saver mode they wait
  until a manual sync or the end of battery saver mode.
