# ADR-0031: Shared folder description, and telling folders apart

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

ADR-0018 gives each shared folder a shared name. With several folders (ADR-0017), two
problems remain:

- Two folders can have the same name, or no name and the same path ("Tohoop"). The folder
  menu then shows two identical rows.
- The app refreshes the cached name only for the shown folder. The other rows can show an
  old name until the user switches to them.

People also want a short shared note on what a folder is for, for example "Shopping and
chores for Hauptstraße 5".

## Decision

1. **Description in `tohoop.json`.** The marker gets the optional key `description` next to
   `name`. It is written exactly like the name (ADR-0018): read with the ETag, write with
   `If-Match`, one retry. An empty description removes the key. Older apps ignore unknown
   keys and keep syncing. Limits: name up to 60 characters (required), description up to
   200 characters (optional).
2. **One dialog.** "Rename" in the folder menu becomes "Name and description" for the shown
   folder.
3. **Duplicate names get a second line.** In the folder menu, a row gets a second line with
   the server host and folder path only when another folder shows the same name. The
   description is shown in the dialog only.
4. **All names stay fresh.** The app refreshes name and description of every connected
   folder, not only the shown one, when the main screen opens. Each device caches both in
   its account settings.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| New entity in the operation log | CRDT merge, history | App 0.2.0 stops syncing on an unknown entity type (ADR-0018); more work | Maintainer chose `tohoop.json` |
| Always two lines in the menu | Never identical rows | More visual noise for the common case | Maintainer chose duplicates only |
| Also a "Shared folder" section in Settings | Easier to find | Second place for the same edit | Maintainer chose one dialog |

## Consequences

- Two edits at the same moment: one wins after the retry, as for the name.
- The menu stays one line per folder in the common case.
