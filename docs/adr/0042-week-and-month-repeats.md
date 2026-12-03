# ADR-0042: Repeats in weeks and calendar months

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Maintainer (decided in chat on 2026-12-03)
- **Amends:** ADR-0011 rule 1 (interval unit)

## Context

ADR-0011 rule 1 counts every interval in days: "Weeks and months map to days only for
display". The editor never showed weeks or months, only "Every how many days". The
maintainer found that weekly and monthly chores are hard to set up:

- "Every 2 weeks" needs the user to type 14.
- "Every month on the 15th" is not possible. 30 days drift through the calendar.
- "Every 2 weeks on Monday and Thursday" is not possible: weekdays repeat every week.

The format 1.x rule (ADR-0021 rule 3) allows new fields, but an unknown recurrence kind reads
as "no repeat" in older apps. They would then treat a chore as a one-time task.

## Decision

1. **Units in the editor.** "After last done" and "On fixed dates" take a number and a unit:
   days, weeks or months. Weeks are stored as days (7 × N), as ADR-0011 says.
2. **Calendar months.** The kinds `floating` and `everyNDays` get an optional key `months`
   (1 to 120). With it:
   - `floating`: next due = last completion + N calendar months.
   - `everyNDays`: due on the anchor date + k × N months (k = 0, 1, …). A day the month does
     not have, such as the 31st in April, moves to the month's last day.
   - `days` holds 30 × N. Older apps ignore `months` and repeat about every 30 × N days.
3. **Week rhythm for weekdays.** The kind `weekdays` gets optional keys `weeks` (1 to 52)
   and `anchor` (a date in the first week). With `weeks` = N > 1 the task is due on the given
   weekdays in every N-th week, counted in Monday-to-Sunday weeks from the anchor's week.
   Older apps ignore both keys and show the task every week.
4. **Start date.** "On fixed dates" and a week rhythm show their start date (the anchor) with
   a date picker, so "every month on the 15th" starts on a 15th. A new schedule starts today.
5. The overdue ratio (ADR-0011 rule 3) divides by 30 × N days for months and by
   7 × N / (number of weekdays) for a week rhythm.
6. Quick add (ADR-0030) recognizes "every N months", "monthly", "jeden Monat", "alle N Monate",
   "monatlich", "elk Maand", "all N Maanden" and "maandlich" as floating months.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Months as 30 days (ADR-0011 as written) | No format change | Dates drift; "on the 15th" is not possible |
| A new kind `monthly` | Clear model | Older apps read the task as one-time and can mark it done for good |
| **Extra keys in the existing kinds** (chosen) | Format 1.x; older apps keep a close repeat | Two fields describe one interval; `days` must stay 30 × N |

## Consequences

- Older apps show monthly chores about every 30 days and week rhythms every week until they
  update. Nothing is lost.
- The scheduler gets calendar arithmetic for months and weeks; tests cover month ends and
  week counting.
- New strings in three languages for the units, the week rhythm and the start date.
