# ADR-0040: Skip or postpone a repeating task, and plan the day

- **Status:** Accepted
- **Date:** 2026-12-03
- **Deciders:** Maintainer (decided in chat on 2026-12-03)
- **Amended by:** ADR-0043 (rule 2: one skip passes over all past occurrences)

## Context

A repeating chore that is missed, for example during a holiday, stays overdue until someone
completes it. The only way to clear it today is a completion that nobody did, which counts in
the statistics and the streaks (ADR-0038). People need two honest actions:

- **Skip this time:** this occurrence will not be done; the chore continues with the next one.
- **Postpone:** this occurrence is done later, for example tomorrow.

The format 1.x rule (ADR-0021 rule 3) allows new fields on existing entity types, but no new
entity types or operation kinds. A completion is an operation (`complete`) without fields, so
skips and postponements must be task fields.

## Decision

1. A repeating task gets the shared field family **`postpone.<due date>`**, where `<due date>`
   is the local date (ISO) of the occurrence as ADR-0011 computes it. The value is either an
   ISO date (the occurrence is due on that date instead) or `"skip"`.
   - The fields stay after the occurrence: they keep the history that streaks need
     (ADR-0038 rule 2). Last writer wins per occurrence, as for any field.
   - Undo writes the old value back (ADR-0036).
2. **Schedule:** after ADR-0011 computes the due date D:
   - with `postpone.D` = a date P, the task is due on P;
   - with `postpone.D` = `"skip"`, the task is due on the next occurrence after D, as if it had
     been completed on D (a floating task: D + interval; a fixed schedule: the next scheduled
     date after D). That next date can itself be skipped or postponed.
   - A completion ends the occurrence; the next due date follows ADR-0011 as before.
3. **Statistics:** skips are no completions. They do not count for anyone, and a skipped
   occurrence neither adds to nor breaks a streak. A postponed occurrence is on time if it is
   done by the postponed date.
4. **Actions:** "Skip this time" and "Postpone" (tomorrow, in 3 days, pick a date) in the row
   menu and the task editor of a repeating task, and on the plan-the-day cards. A skip shows
   the undo snackbar, as marking something done does (ADR-0036).
5. **Plan the day:** All tasks (ADR-0035) gets a "Plan the day" action when tasks are overdue
   or due today. It shows these tasks one card at a time, oldest first, with Done, Skip,
   Postpone and "Later" (leave it, next card). The daily summary notification (ADR-0013) opens
   it. It changes nothing on its own; each card writes only the chosen action.
6. One-time tasks with a due date (ADR-0041) get "Postpone" too, which changes their date; they
   have no "Skip".

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| A completion marked as skipped | One place for history | Completions have no fields; a new operation kind needs a new major format |
| One field `postponedTo` per task | Simple | Loses the history; a postponed occurrence done on time would break the streak |
| **`postpone.<due date>` fields** (chosen) | Format 1.x; keeps history; older apps degrade safely | Fields accumulate on long-lived chores (a few bytes each) |
| Skip by completing the task | No change | Credits nobody's work to someone; distorts statistics |

## Consequences

- Older apps ignore the fields and show a skipped or postponed task as due. That is safe:
  nothing is lost, and the next update shows it right.
- Devices in different time zones may name an occurrence by different local dates near
  midnight, as ADR-0011 already accepts for due dates.
- The daily summary and the badge (ADR-0013, ADR-0025) leave out skipped and postponed tasks
  until their new date.
- New strings in three languages: Skip this time, Postpone, Tomorrow, In 3 days, Pick a date,
  Plan the day, Later.
