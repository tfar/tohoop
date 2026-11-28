# ADR-0006: Release pipeline and self-update

- **Status:** Superseded by ADR-0014
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

The code is hosted on GitHub. GitHub Actions must build packages. The app
must update itself outside the Play Store on Android, macOS and Windows.

Platform constraints:

- **Android:** installing an APK needs the `REQUEST_INSTALL_PACKAGES`
  permission and a user confirmation. Updates must use the same signing key.
- **macOS:** apps that are not signed with an Apple Developer ID and notarized
  are blocked by Gatekeeper. A Developer ID costs 99 USD per year.
- **Windows:** unsigned installers show a SmartScreen warning. Code signing
  certificates cost money.

## Decision

### Pipeline

| Trigger | Job | Runner | Output |
|---|---|---|---|
| Pull request, push to `main` | `./gradlew check` | `ubuntu-latest` | Test and lint reports |
| Tag `v*` | Android release | `ubuntu-latest` | Signed APK (+ AAB) |
| Tag `v*` | macOS package | `macos-latest` | DMG, unsigned |
| Tag `v*` | Windows package | `windows-latest` | MSI, unsigned |
| Tag `v*` | Publish | `ubuntu-latest` | GitHub Release with all files and `SHA256SUMS` |

- Signing keys live in GitHub Actions secrets only.
- Version name comes from the git tag. Version code comes from the tag
  (`major*10000 + minor*100 + patch`).

### Self-update

- The app reads `https://api.github.com/repos/<owner>/tohoop/releases/latest`
  at most once per day, and only if the user turned updates on.
- **Android:** download the APK, check its SHA-256 against `SHA256SUMS`,
  install with `PackageInstaller`. Android rejects an APK with a different
  signing key.
- **Desktop:** use Hydraulic Conveyor to build the DMG and MSI with its
  built-in update feed on GitHub Releases. Conveyor is free for open source
  projects.
- Releases also work with Obtainium, for users who prefer an external updater.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Obtainium only (no built-in updater) | No permission, no update code | Users must install a second app. No desktop support. |
| F-Droid | Trusted store, automatic updates | Slow review. Builds from source with their own key. |
| Compose `packageDmg`/`packageMsi` with a custom updater | No extra tool | We must write and maintain installers and an update replacer for two OSs. |

## Consequences

- New Android permission `REQUEST_INSTALL_PACKAGES` and new network endpoint
  `api.github.com`. Both need maintainer approval (AGENTS.md §11.2).
- Conveyor is a new build tool with a commercial license (free for OSS).
  It needs maintainer approval.
- Desktop builds are unsigned. macOS users must allow the app by hand on
  first start. Windows shows a SmartScreen warning. The README explains both.
- Keep the pipeline ready for signing: add signing steps that run only when
  the secrets exist.

## Decision outcome (2026-11-28)

- ✅ Built-in Android updater and `REQUEST_INSTALL_PACKAGES` accepted.
- ✅ Conveyor for desktop packages and updates.
- ✅ No Apple Developer ID and no Windows certificate for now. Builds are unsigned.
- ⚠️ GitHub owner is open. Use a build property placeholder
  (`tohoop.update.repo`). Fill it in before the first release.
