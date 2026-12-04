# ADR-0054: Invite a household member with a QR code

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and answered its open points in chat on
  2026-12-04)

## Context

A household shares one WebDAV folder, and each person has their own account on the server
(ADR-0004: the account stays per device, the folder is shared). Today the second person sets
up Tohoop by hand: server address, login, then finding the shared folder in a folder list
(ADR-0008 rule 4). The folder often sits at a different path for them: Nextcloud places shares
in the recipient's root or in a "Shared" folder, and the recipient can rename them (ADR-0008
rule 6).

The maintainer wants the first person to show a QR code. The second person scans it, logs in
with their own credentials, and Tohoop takes the server and the folder over from the code.

This is not the device link of ADR-0015: that one adds a device to an existing person. An
invite makes a new person in the household.

## Decision

1. **Invite code.** The People screen gets "Invite someone". It shows a QR code and the same
   link as text (to send by message, and for devices without a camera):
   `tohoop://join?v=1&server=<url>&path=<path>&repo=<repoId>&name=<folder name>&expires=<instant>`.
   - `server`: the server address the inviting device uses (WebDAV base URL for generic
     WebDAV, the Nextcloud address for Nextcloud).
   - `path`: the folder path of the inviting account, as a first guess.
   - `repo`: the `repoId` from `tohoop.json`, which identifies the folder for sure.
   - `name`: the folder name (ADR-0018), to show before joining.
   - `expires`: 7 days after the code was made (ISO instant). A joining device refuses an
     expired invite with "This invite has expired. Ask for a new one." The link holds no
     secret, so the expiry is a check on the joining device, not a security boundary.
   - No password, token or one-time code (ADR-0004 trust model). The code reveals only where
     the folder lives; access still needs an account that the folder is shared with.
2. **Joining.** The first onboarding screen gets "I have an invite": scan the QR code on
   Android, or paste the link on any device. The app then
   1. fills in the server address and shows "Join <name>";
   2. logs in with the person's own account (Nextcloud Login Flow v2, or user name and password
      for generic WebDAV, ADR-0008);
   3. looks for the folder: first at `path`, then in the account's top level and its "Shared"
      folder, one level deep. A folder counts only if its `tohoop.json` has the invited
      `repoId`;
   4. if no folder matches, shows the folder list with the hint "Ask <inviter> to share the
      folder with your account", and checks the `repoId` of the folder picked;
   5. continues with "I'm new" (nickname and avatar, ADR-0015 rule 1), never with linking to an
      existing person.
3. **Validation.** The app treats the link as untrusted input (AGENTS.md §11.4): unknown
   versions are refused with a message, `server` must pass the transport rules of ADR-0008
   rule 3, and the parameters have length limits.
4. **Sharing on the server stays manual.** The inviting person shares the folder in Nextcloud
   before the invite works; the invite screen says so with the existing sharing help.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Manual setup (today) | Nothing new | Slow; the folder path differs per account and confuses people |
| Path only in the code | Simple | Breaks when the share sits at another path for the new person |
| Share the folder through the Nextcloud API from the inviter's app | No manual share | Needs the invitee's Nextcloud user name; Nextcloud only; more permissions |
| **Server, path and repoId in the code** (chosen) | Works when paths differ; no secrets | The folder must be shared first |

## Consequences

- New onboarding and People screen parts in the Compose apps and the native macOS app, and
  strings in three languages.
- Android reuses the camera permission and the scanner of ADR-0015.
- The search covers the account's top level and its "Shared" folder, one level deep (decided
  2026-12-04); a share moved deeper needs the folder list.
- Old invite links stop working after 7 days; the inviter shows a new code.
