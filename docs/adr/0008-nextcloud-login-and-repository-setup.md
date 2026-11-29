# ADR-0008: Nextcloud login and repository setup

- **Status:** Accepted
- **Partly superseded:** rule 3 (transport security) by ADR-0012; rule 8 (one repository per install) by ADR-0017.
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

On first start, the app asks for a WebDAV endpoint or a Nextcloud shared
folder. Nextcloud is the first supported server. Users must not type their
main Nextcloud password into the app. Nextcloud users often use two-factor
authentication.

## Decision

1. **Nextcloud (default):** use Nextcloud Login Flow v2. The app opens the
   login page in the system browser and polls for the result. Nextcloud
   returns a per-device app password. The user can revoke it in Nextcloud
   settings.
2. **Generic WebDAV:** the user enters URL, user name and password.
3. **Transport security:** HTTPS is required for public hosts. Plain
   `http://` is allowed only for private-network hosts (`10.0.0.0/8`,
   `172.16.0.0/12`, `192.168.0.0/16`, `fc00::/7`, `*.local`), after a
   warning. The app checks the resolved address, not only the name. On
   Android, the network security config permits cleartext only for this case.
4. **Folder pick:** the app lists folders with `PROPFIND` and lets the user
   pick one, or create a new folder. Then the user shares the folder in
   Nextcloud with the other household members. The app shows how.
5. **Repository marker:** an empty folder becomes a repository when the app
   writes `tohoop.json`. A folder with `tohoop.json` is joined.
6. **Shared folder paths differ per account.** Each device stores its own
   folder path. Devices match the repository by `repoId` in `tohoop.json`.
7. **Storage:** the app password goes into Keystore-backed storage on
   Android and the OS keychain on desktop (ADR-0007). Logs never contain it.
8. **One repository per app install** in version 1. The data model allows
   more later.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| User types Nextcloud password | Simple | Fails with 2FA. Main password stored on device. |
| HTTPS only everywhere | Simplest secure rule | Blocks home servers on the LAN without a certificate. |
| OAuth2 app in Nextcloud | Standard flow | Admin must register a client on each server. |

## Consequences

- New network endpoints: the user's own Nextcloud or WebDAV server. They are
  user-supplied, but the change still needs approval (AGENTS.md §11.2).
- Login Flow v2 needs a browser on the device. All targets have one.

## Decision outcome (2026-11-28)

- ✅ One repository per install for version 1.
- ✅ Nextcloud Login Flow v2.
- ✅ Plain HTTP allowed on private networks only. AGENTS.md §11.4 updated.
