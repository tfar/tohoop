# ADR-0035: All open tasks in one view

- **Status:** Accepted
- **Date:** 2026-12-01
- **Deciders:** Maintainer (decided in chat on 2026-12-01)

## Context

Issue #22 asks for "a view that needs all tasks of all lists". Today a user opens each list to
see what is open. Only repeating tasks have a due date (ADR-0011); one-time tasks have none.
The overview can show the lists of several shared folders at once (ADR-0032).

## Decision

1. A new screen **"All tasks"** shows the open top-level tasks of all lists, grouped:

   | Group | Tasks | Order |
   |---|---|---|
   | Overdue | Repeating tasks due before today | Due date, then title |
   | Today | Repeating tasks due today | Title |
   | Next 7 days | Repeating tasks due tomorrow up to 7 days from today | Due date, then title |
   | No date | One-time tasks that are not done | List name, then the list's order |

   Empty groups are not shown. Repeating tasks due later than 7 days stay in their lists.
2. Sub-tasks stay with their parent, as in the widgets (ADR-0030).
3. It covers the folders that the overview shows: all folders in the merged overview
   (ADR-0032), else the active folder. Rows show their list; in the merged overview also the
   folder mark.
4. The check on a row completes the task: a one-time task becomes done, a repeating task gets
   a completion (ADR-0011). Undo works as everywhere (ADR-0019). Tapping a row opens its list.
5. Entry points: a header button "All tasks" next to Statistics, and View > All tasks in the
   desktop menu bar (ADR-0025). The native macOS app (ADR-0033) gets the same screen from the
   same ViewModel.
6. The view updates every minute, so tasks move between groups at midnight.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| All repeating tasks not due yet under "Upcoming" | Complete | Long in a big household | Maintainer chose the next 7 days |
| No "Upcoming" group | Matches the list counts (#23) | No look ahead | Maintainer wanted a look ahead |
| Sub-tasks as own rows | More detail | Loses the parent context | Maintainer chose top-level only |
| An "All tasks" row at the top of the overview | No new header button | Mixes lists and a view | Maintainer chose a header button |

## Consequences

- A new route, header button, menu item and strings in three languages.
- The rule for "open" is the shared `Scheduler.isOpen` plus the due date, so the view and the
  list counts agree.
