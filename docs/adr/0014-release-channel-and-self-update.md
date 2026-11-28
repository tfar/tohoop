# ADR-0014: Release channel and self-update for a private repository

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer
- **Supersedes:** ADR-0006

## Context

ADR-0006 planned GitHub Releases in `tfar/tohoop` and Hydraulic Conveyor for desktop
packages and updates. Two facts changed:

- `tfar/tohoop` stays **private**. Release files of a private repository need a login, and
  the app cannot carry a GitHub token. Self-update could not download anything.
- Conveyor is free only for open-source projects. The maintainer does not want to open
  the source or buy a license.

Desktop builds stay unsigned (no Apple Developer ID, no Windows certificate).

## Decision

We will:

1. **Release channel:** publish releases to a **public, binaries-only repository**
   `tfar/tohoop-releases` (GitHub Releases, no source). CI in `tfar/tohoop` publishes there
   with a fine-grained token stored as a secret.
2. **Pipeline:** a tag `vX.Y.Z` on `main` builds a signed APK (Ubuntu), a DMG (macOS) and an
   MSI (Windows) with the Compose Gradle plugin (jpackage), writes `SHA256SUMS`, signs it,
   and creates the release in `tfar/tohoop-releases`.
3. **Update signature:** CI signs `SHA256SUMS` with an **Ed25519** key from a GitHub secret.
   Apps embed the public key and refuse files whose hash or signature does not match.
   Verification uses Tink (ADR-0007 approved it for Android; desktop adds the Tink JVM
   artifact of the same library).
4. **Android update:** check the latest release at most once a day, download the APK, check
   hash and signature, install with `PackageInstaller` (`REQUEST_INSTALL_PACKAGES`, approved
   in ADR-0006). Android also refuses an APK with another signing key.
5. **Desktop update:** same check. Download the DMG or MSI, check hash and signature, open
   the installer, and quit the app.
6. **Default:** update checks are **on** for new installs. A setting turns them off. Requests
   go only to `api.github.com` and `github.com` for the public releases repository and
   carry no personal data.
7. **Android signing key:** the agent generates the release keystore outside the
   repository. The maintainer stores it as GitHub secrets and keeps a backup.

```mermaid
flowchart LR
  T[tag vX.Y.Z in tfar/tohoop] --> CI[GitHub Actions]
  CI --> A[APK signed]
  CI --> M[DMG]
  CI --> W[MSI]
  A & M & W --> S[SHA256SUMS + Ed25519 signature]
  S --> R[(tfar/tohoop-releases, public)]
  R --> U[apps: check daily, verify, install]
```

## Alternatives considered

| Option | Why not chosen |
|---|---|
| Conveyor (ADR-0006) | Needs open source or a paid license. |
| Sparkle + WinSparkle | Native frameworks per OS bundled into the JVM app: much more build work. |
| Homebrew cask + winget only | Not automatic for users who do not use the package manager. |
| Update4j | New dependency; replaces jars, not installers; awkward with jpackage. |
| Releases on the maintainer's Nextcloud | CI needs Nextcloud credentials; server uptime matters. |
| Checksums without signature | Does not protect against a compromised release host. |

## Consequences

- New secrets: Android keystore and passwords, Ed25519 private key, token for
  `tfar/tohoop-releases`. The maintainer creates the token and the public repository.
- macOS and Windows warn at first install and may warn when an update installer opens.
- If the repository becomes public later, the channel can move back into `tfar/tohoop`
  without app changes beyond the feed URL.
