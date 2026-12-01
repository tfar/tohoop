# ADR-0034: Shared folder facts in Statistics

- **Status:** Accepted
- **Date:** 2026-12-01
- **Deciders:** Maintainer (decided in chat on 2026-12-01)

## Context

Issue #21 ("repo statistics") asks for statistics about the shared folder itself. The
Statistics screen shows who did how much, per list and as a heat map, but nothing about the
folder: how many lists and tasks it holds, who and what is connected, and how much space its
sync files use on the server.

Lists, tasks, people and devices are in the local state. The number and size of the sync
files are only on the server (ADR-0002). `RemoteEntry` has no file size today.

## Decision

1. The Statistics screen gets a section **"Shared folder"** at its end, for the folder that
   the statistics show (ADR-0032: in the merged overview the user picks the folder first).
2. It shows these facts:

   | Fact | Meaning | Source |
   |---|---|---|
   | Lists | All lists, sub-lists included | local |
   | Tasks | All tasks, sub-tasks included | local |
   | Open | One-time tasks not done, and repeating tasks due today or overdue (#23, `Scheduler.isOpen`) | local |
   | Done | Done one-time tasks, plus completions of repeating tasks; folded months count as the statistics count them (ADR-0003) | local |
   | People | Members of the folder | local |
   | Devices | Devices of all members | local |
   | Sync files | Files below the folder on the server | server |
   | Storage | Total size of those files | server |

3. The server facts load when the screen opens: one WebDAV listing per folder level. Until they
   arrive they show a progress label; offline or on an error they show "unknown". They are not
   cached.
4. `RemoteEntry` gets an optional `size` (additive, default null). The WebDAV listing asks for
   `getcontentlength`.
5. Sizes use the locale's number format and the units kB, MB and GB (base 1000), with one
   decimal for MB and GB.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Folder facts in Settings, next to the folder name (ADR-0031) | Close to other folder data | Settings is for this device | Maintainer chose Statistics |
| Only local facts | No server request | No sync files or storage size | Maintainer chose server numbers |
| Nextcloud folder size property (`oc:size`) | One request | Nextcloud only; no file count | The listing gives both and works on any WebDAV server |

## Consequences

- Opening Statistics makes a few extra WebDAV requests: one per folder level (about one per device).
- The facts help to see when a cleanup (ADR-0003) is due.
- The SwiftUI app (ADR-0033) shows the same section from the same ViewModel.
