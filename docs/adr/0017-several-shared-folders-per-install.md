# ADR-0017: Several shared folders per install

- **Status:** Accepted
- **Date:** 2026-11-29
- **Deciders:** Maintainer
- **Supersedes:** ADR-0008 rule 8 (one repository per app install)

## Context

People share tasks with more than one group, for example the family and a flat share.
ADR-0008 rule 8 allows one repository (shared folder) per install. The groups may use
different Nextcloud servers or accounts.

## Decision

We will let one install connect to several shared folders:

1. **Separate login per folder.** Each folder has its own server address, Login Flow v2
   app password and account settings, even on the same server. The credential key includes
   the folder path.
2. **One SQLite database per folder.** Each folder has its own file, replica, user id and
   device id. The existing `tohoop.db` stays the database of the first folder, so existing
   installs need no migration. Removing a folder deletes its database and credentials.
3. **One active folder in the UI.** A switcher in the lists header shows each folder by its
   shared name (ADR-0018) and offers "Add a shared folder". The active folder is a device
   setting.
4. **Sync covers all folders.** The foreground timer, background work and change uploads
   sync every connected folder. `SyncPolicy` rules apply to each.
5. **One combined daily summary** (ADR-0013). It lists the due tasks of all folders, grouped
   by folder name. Dismissing it writes the dismissal to every folder.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| One login per server, reused for all its folders | Fewer browser logins | Couples folders; a revoked app password breaks all of them |
| One database with a folder column | One file | Schema migration of existing data; harder to remove one folder |
| One summary per folder | Simple dismissal | Several notifications at the same time |

## Consequences

- `SessionManager` keeps a map of sessions. Feature screens still work on one session.
- Background work time grows with the number of folders. Keep the number small (no limit
  in code).
- Revisit if people ask to see tasks of all folders in one list. ADR-0032 adds an overview of the lists of all folders.
