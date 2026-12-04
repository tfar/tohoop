# ADR-0053: A shared chore time tracker with optional high scores

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (decided in chat on 2026-12-04)
- **Amends:** ADR-0038 rule 3 ("no award compares people, and no list ranks them")

## Context

The maintainer wants a time tracker for household chores: start, pause and finish a chore
with little effort, fix times later when someone forgot to stop, see statistics per person and
per chore, see high scores between the people of a household per day, week, month and quarter,
and get a reminder when one is behind. It ties into streaks and awards (ADR-0038).

ADR-0038 rule 3 rules out rankings between people, and the research of 2026-12-04 found that
score keeping between adults can drive people away from chore apps. The maintainer chose to
allow rankings **as an opt-in** for the household.

## Decision

1. **Timer.** Each task gets Start, Pause, Resume and Finish. Several people can time the same
   chore; each person has at most one running timer at a time. Finish records a completion
   (ADR-0011) for a repeating task, or marks a one-time task done.
2. **Data.** A timed stretch is an element of the task's set field **`timeLog`** (format 1.x,
   like `attachments` in ADR-0029): a small JSON object with `id`, `user`, `start` and, once
   stopped, `end` (instants). Pause ends the stretch, Resume adds a new one. **Editing** a
   stretch removes the element and adds the corrected one, in one change with undo. A stretch
   left running shows a notice after 4 hours ("Still cleaning?") with Fix time.
3. **Statistics.** Statistics (ADR-0038) gets time per person and per chore for the chosen
   period, the average time per occurrence of a chore, and time on the per-task page. These are
   visible to everyone in the folder.
4. **High scores, opt-in.** A household setting "Compare time" (shared; the list field
   `compareTime` = `true` on every list, written as in ADR-0047) shows high scores of tracked
   time between people per day, week, month and quarter. Off by default; with it off, no screen
   ranks people, as ADR-0038 rule 3 says.
5. **Behind reminder.** With "Compare time" on, a person whose tracked time this week is below
   70 % of an even share (household total ÷ people who tracked time) gets one notification,
   at most once a day, at their daily summary time (ADR-0013). Each person can switch it off.
6. **Awards and streaks.** New awards: household — 10, 50 and 100 hours tracked together;
   personal — first timed chore, 10 hours tracked. With "Compare time" on: "Top of the week"
   and "Top of the month" per person. Streaks (ADR-0038 rule 2) stay per chore and unchanged.

## Decision outcome (2026-12-04)

The maintainer chose, before the build:

- **Where:** every row of a timeable task has a Start button. A running or paused timer shows in
  a bar at the bottom of the app with Pause or Resume and Finish; Android also shows an ongoing
  notification with the same actions while the timer runs.
- **Which tasks:** repeating chores and one-time tasks, in all lists except shopping lists.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| No ranking (ADR-0038 as is) | No pressure between partners | The maintainer wants high scores |
| Rankings always on | Simple | Imposes competition on every household |
| **Opt-in rankings** (chosen) | Each household decides | A shared setting to explain |
| A new entity type for time entries | Clean model | Needs a new major format (ADR-0021 rule 3) |

## Consequences

- ADR-0038 rule 3 holds unless a household switches "Compare time" on.
- The `timeLog` set grows with use; compaction (ADR-0003) may fold old stretches into monthly
  totals per person and task, as for completions. That needs its own decision when sets grow.
- Built in its own pull request after ADR-0044 to ADR-0052.
