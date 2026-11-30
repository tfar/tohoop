# ADR-0032: All folders in one overview

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

ADR-0017 rule 3 shows one shared folder at a time. People with several folders (family,
flat, club) have to switch to see their lists. ADR-0017 says to revisit this when people
ask to see all folders together, and the maintainer asked for it.

Research on unified views (mail apps with one inbox for several accounts, calendars with
several calendars):

- Each row gets a marker of its source, mostly a colored bar or dot at the start of the row
  (Mimestream, Nextcloud Mail, BlueMail, Mailbird, Canary).
- The user picks the color per source, and colors are not reused.
- Color alone fails for color-blind people (WCAG 1.4.1). A second cue is needed: text, an
  icon or a pattern.

## Decision

1. **"All folders" in the folder switcher** (first entry, only with two or more folders).
   The choice is a device setting. Choosing one folder leaves the merged view.
2. **Mixed overview.** Favorites of all folders first, then the list trees of all folders,
   in folder order. No folder headers: each row is marked.
3. **Folder look: color and pattern.** Each folder has a color (the list palette) and a
   pattern: solid, stripes, dots, waves, checks or zigzag.
   - Stored as the optional keys `color` and `pattern` in `tohoop.json`, written like the
     name (ADR-0018, ADR-0031). Older apps ignore them.
   - Set in the "Name and description" dialog, so everyone in the folder sees the same look.
   - A folder without a look gets the first free color and pattern, in folder order, on
     each device.
4. **Row marking.** In the merged view each row has a 6 dp bar at its start, drawn in the
   folder color with the folder pattern, and a faint tint of the folder color behind the
   row. Screen readers hear the folder name ("Einkauf, in Familie"). The single-folder
   view has no marks.
5. **Actions in the merged view.**
   - Opening a list switches to its folder (`AppRequests.openList`). Back returns to the
     merged overview.
   - "New list" asks for the folder. People and Statistics ask for the folder, then switch.
   - "Move to" offers only lists of the same folder: a list cannot move between folders.
   - The sync line shows the worst state of all folders. Pull to refresh syncs all.
6. ADR-0017 stays in force otherwise: separate login, database and sync per folder.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Whole row background with a pattern | Very visible | Busy; text contrast suffers | Maintainer chose bar and tint |
| Bar and a folder name chip | Clearest text | Takes width on phones | Same |
| A section per folder | Clear grouping | Longer list; favorites split | Maintainer chose a mixed list |
| Look per device only | No format change | People see different colors | Maintainer chose shared |
| Merged view always on | No extra choice | Less focus on one folder | Maintainer chose a switcher entry |

## Consequences

- The overview works on a list of folder sessions; rows and dialogs carry their folder.
- Opening a list of another folder rebuilds the main screen for a moment (folder switch).
- Revisit if people want tasks of all folders in one list (for example "due today").
