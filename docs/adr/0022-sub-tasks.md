# ADR-0022: Sub-tasks

- **Status:** Accepted
- **Date:** 2026-11-29
- **Deciders:** Maintainer (decided in chat on 2026-11-29)

## Context

Lists nest (`parentId` on a list), but tasks do not. Households want to split a task into
steps, for example "Clean bathroom" with "sink", "mirror" and "floor", or a shopping item
"Taco evening" with its ingredients. Tasks also cannot move to another list today.

Constraints:

- The sync format is 1.x. New fields on existing entity types are allowed; new entity
  types and new operation kinds are not (ADR-0021 rule 3).
- Apps 0.2 and 0.3 are in use. They keep unknown fields and ignore them.
- Concurrent edits on two devices must never lose a task or show different trees.

## Decision

1. A task gets the optional field `parentId`: the id of its parent task. It is the same
   field name that lists use. Empty or missing means top level.
2. **One level.** A task with sub-tasks cannot become a sub-task, and a sub-task cannot
   get sub-tasks. Bigger structures use sub-lists.
3. **All list kinds** can have sub-tasks, shopping lists included.
4. **Read-time rules** (every client applies them, so all devices show the same tree):
   - A sub-task's parent must be a visible task in the same list. Otherwise the task shows
     at top level.
   - A parent must itself be at top level by its stored field. If two concurrent edits
     make A a sub-task of B and B a sub-task of A, both show at top level.
5. **Done is independent.** Marking a parent done changes only the parent. Open sub-tasks
   stay open and stay visible under it.
6. **Repeating parent: a checklist.** When someone completes a repeating parent, its
   sub-tasks reset to open for the next time, in the same undoable change. Sub-tasks
   themselves cannot repeat, and a repeating task cannot become a sub-task.
7. **Moves:**
   - "Move to…" sets `listId`. A parent's sub-tasks move with it. A sub-task that moves
     to another list becomes a top-level task there.
   - Sub-tasks keep their manual order (`sortKey` among siblings). Sort modes order the
     top-level tasks only.
8. **Deletes:** deleting a parent deletes its sub-tasks. One undo brings back all of them
   (ADR-0019). "Remove done" keeps a done parent while it has open sub-tasks.
9. **Older apps (0.2, 0.3)** show sub-tasks as normal tasks in the same list. A checklist
   reset written by a new app syncs to them as normal `done` changes.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Unlimited depth | Outliner power | Cycle handling, deep indentation on phones, complex drag rules | More than households need; sub-lists cover big structures |
| A new entity type "subtask" | Clear model | Needs format 2.0; 0.2 and 0.3 stall on it (ADR-0021) | Breaks older apps |
| Completing a parent completes all sub-tasks | One tap for everything | Hides open steps that are not done yet | Maintainer chose independent done |
| Asking before completing a parent | Safe | One more tap every time | Same |
| No sub-tasks under repeating tasks | Simpler | Loses the chore checklist | The checklist is the main use case |
| No sub-tasks in shopping lists | Keeps shopping simple | Loses "Taco evening" style items | Maintainer chose all kinds |

## Consequences

- Easier: checklists for chores, steps for projects, and moving tasks between lists.
- Harder: list rows, sorting, tag filter and "hide done" must handle two levels. The read
  rules in decision 4 are part of the format and need tests on every client.
- Older apps show sub-tasks as a flat list. They can make a sub-task repeat; new apps then
  still show it as a sub-task, and its schedule works as usual.
- Revisit if users ask for more than one level, or if the format moves to 2.0.
