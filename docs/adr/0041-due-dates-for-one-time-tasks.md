# ADR-0041: Due dates for one-time tasks

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Maintainer (decided in chat on 2026-12-03)

## Context

Only repeating tasks have due dates (ADR-0011, ADR-0035). A household also has single jobs
with a deadline: "call the plumber by Friday", "renew the car insurance by the 15th". Today
they sit in "No date" in All tasks and never reach the daily summary.

## Decision

1. A one-time task gets the shared field **`due`** (ISO local date, optional). It is an
   additive field (ADR-0021 rule 3). Repeating tasks ignore it: their due date comes from
   their schedule.
2. **Editing:** the task editor gets "Due date" with a date picker and "No due date". Quick add
   (ADR-0030) recognizes a due date: "today", "tomorrow", a weekday ("Friday": the next one)
   and a day of the month ("on the 15th"), in English, German and Low German. A recognized date
   shows as a chip, and the user can keep it as text, as for the other parts.
3. **All tasks** (ADR-0035) groups one-time tasks with a due date like repeating tasks
   (Overdue, Today, Next 7 days). A new group **Later** holds one-time tasks due after the next
   7 days. One-time tasks without a date stay in **No date**.
4. **Lists:** a one-time task with a due date shows "Due …" or "… overdue" in its row, with the
   texts of repeating tasks. The sort mode "Most overdue" includes them.
5. The **daily summary** and the badge (ADR-0013, ADR-0025) include one-time tasks that are due
   today or overdue, in the lists that the user follows, as for repeating tasks.
6. Postpone (ADR-0040 rule 6) moves the due date of a one-time task.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Keep one-time tasks without dates | No change | Deadlines live outside the app |
| Date and time | Precise | Households rarely need a time; reminders per time are a new notification model (ADR-0013) |
| **Date only** (chosen) | Fits the daily summary and All tasks | No "at 16:00" |

## Consequences

- Older apps ignore `due` and show the task without a date.
- The daily summary and the widgets count more tasks.
- New strings in three languages, and quick-add words for dates in each language.
