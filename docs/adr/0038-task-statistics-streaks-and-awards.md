# ADR-0038: Per-task statistics, streaks and awards

- **Status:** Accepted
- **Date:** 2026-12-03
- **Amended by:** ADR-0053 (rule 3: rankings as a household opt-in)
- **Deciders:** Maintainer (decided in chat on 2026-12-03; issues #51, #52, #53)

## Context

Statistics (G6) show who did how much, per list, per task and a calendar heat map. Issues
#51, #52 and #53 ask for statistics of one repeating task, streaks and awards. Tohoop is a
shared household app: numbers that rank people can turn chores into a contest, and long
streaks can cause guilt. The maintainer chose:

- a **streak per chore**, counted in on-time completions (not per person, not per household);
- **household awards** that everyone sees, and **personal awards** that only their owner sees.

All three can be calculated from the completions and the schedule rules (ADR-0011) that every
device already has. No new synced data is needed, except what ADR-0040 adds for postponed
occurrences.

## Decision

1. **Per-task statistics** (#51). For a repeating task, a "Statistics" section in the task
   editor and a detail view from Statistics → Per task show:
   - completions in total and in the chosen period;
   - the current and the best on-time streak (rule 2);
   - the on-time rate: on-time occurrences of all occurrences in the last 13 weeks;
   - the average days between completions, next to the planned interval;
   - who did it how often, by count (no ranking words);
   - the task's own 13-week heat map strip.
   One-time tasks show no statistics section.
2. **Streak per chore** (#52). An occurrence of a repeating task is **on time** when it was
   completed on or before its due date (the date of ADR-0011, or the postponed date of
   ADR-0040). The **streak** is the number of on-time occurrences in a row, up to the newest.
   - A late occurrence resets the streak to 0. A skipped occurrence (ADR-0040) neither counts
     nor breaks the streak. An overdue occurrence that is not done yet does not break it until
     it is done late.
   - The task row shows a small flame with the number from a streak of 3. The text says it too
     ("6 times on time in a row"), so the color is never the only carrier (AGENTS.md §8.2).
3. **Awards** (#53) are computed on each device from the history, so every device shows the
   same awards with the same date. A new award shows once per device with the milestone burst
   (ADR-0023); the devices remember shown awards locally.
   - **Household awards**, visible to everyone in the shared folder, in Statistics: first
     chore done together; 100, 500 and 1,000 completions; a calendar week with every due chore
     done on time; a streak of 10 and of 25 on any chore.
   - **Personal awards**, shown only to their owner, under "My awards" in Statistics: first
     completion; 50, 250 and 1,000 own completions; 10 completions before 8:00 ("Early bird");
     completions on 7 days in a row.
   - No award compares people, and no list ranks them.
4. **Calculation** lives in `core/model` (pure Kotlin, like `Statistics`) and runs on all
   targets, so the native macOS app (ADR-0033) shows the same numbers.
5. Completions older than 90 days are monthly counts after compaction (ADR-0003). Streaks and
   on-time rates use the detailed completions only; counts and count awards use both.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Household activity-day streak | One simple number | Hides who does the work; one missed day ends it for everyone |
| Per-person streaks or awards visible to all | Motivates some people | Ranking and comparison pressure in a household |
| **Per-chore streak, household + private personal awards** (chosen) | Rewards keeping chores on time, without ranking people | The flame needs a short explanation |
| Synced award records | Awards stay after history compaction | New entity type: a new major format (ADR-0021 rule 3) |

## Consequences

- New UI: the statistics section of a task, the flame on rows, "Awards" and "My awards" in
  Statistics, all in English, German and Low German.
- Streaks reach back only 90 days (rule 5). A streak longer than the detailed history shows as
  "90+ days"; this is rare for chores.
- Award texts and thresholds are product content and may change; changing them changes which
  awards everybody sees, on all devices at once.
