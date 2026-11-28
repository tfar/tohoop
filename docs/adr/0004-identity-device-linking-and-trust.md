# ADR-0004: Identity, device linking and trust model

- **Status:** Accepted
- **Partly amended:** linking flow by ADR-0015.
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

Users have a nickname and a user id. Devices have a device id. A device links
to an existing user by scanning a QR code. The folder has no access control
of its own: every account with write access to the folder can write any file.

## Decision

### Trust model

- Every person with write access to the shared folder is trusted. Tohoop
  identity is for attribution ("who did this task"), not for security.
- Devices do not sign operations in version 1. A malicious folder member could
  write segments in the name of another device.
- The Nextcloud account and its credentials stay per device. The QR code never
  contains a password or token.

### Linking flow

```mermaid
sequenceDiagram
  participant E as Existing device (user U)
  participant N as New device
  participant R as WebDAV folder
  N->>N: Log in to Nextcloud, pick the shared folder
  E->>E: Show QR: repoId, userId, nickname, emoji, color, one-time code
  N->>N: Scan QR, check repoId matches the folder
  N->>R: Write op: set device {userId: U}
  E->>R: Sync, see the new device, show "Linked"
```

- QR payload: a URI `tohoop://link?v=1&repo=<repoId>&user=<userId>&code=<6 chars>`.
  The one-time code lets the existing device show "Linked" for the right request.
- A device that does not link creates a new user.
- Desktop has no camera in most cases. Desktop shows the QR code, and can
  link by typing the 6-character code plus picking the user from a list.
- The QR code is drawn from the zxing bit matrix with Compose Canvas: rounded
  modules, user color, the user emoji in the center, error correction level H.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Signed operations with device keys | Detects forged writes | Key management, key rotation and revocation. Little value when folder members trust each other. |
| QR contains Nextcloud credentials | One-step setup | Leaks a secret through a screenshot or photo. Breaks per-device revocation in Nextcloud. |

## Consequences

- Simple linking with no secrets in the QR code.
- Revisit this ADR if repositories are shared with people who do not trust
  each other. Signed operations would then be a new ADR.

## Decision outcome (2026-11-28)

- ✅ "Folder members are trusted" model accepted.
- ✅ Code entry is the desktop fallback.
