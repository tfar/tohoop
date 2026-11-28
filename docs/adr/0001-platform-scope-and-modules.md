# ADR-0001: Platform scope and module structure

- **Status:** Superseded by ADR-0010
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

The product targets are Android, macOS and Windows. AGENTS.md also names iOS
as a possible secondary target. Android is the primary target. Shared code
must compile for every configured target.

macOS and Windows can both run one Compose Desktop (JVM) target. A JVM-only
desktop target also lets common code use JVM libraries on Android and desktop,
but such code would not compile for iOS.

## Decision

We will:

1. Configure two Kotlin targets: `androidTarget` and `jvm("desktop")`.
   iOS is out of scope for version 1. Common code stays free of JVM types, so
   an iOS target can be added later.
2. Use this module structure:

| Module | Content | Depends on |
|---|---|---|
| `composeApp` | Android `Activity`, desktop `main`, DI graph, navigation host | all `feature/*`, `core/*` |
| `core/model` | Domain models and repository interfaces | — |
| `core/sync` | HLC, operation model, merge, materializer, `RemoteStore` interface | `core/model` |
| `core/webdav` | Ktor WebDAV client, Nextcloud Login Flow v2 | — |
| `core/data` | Repositories, local database, outbox, sync worker | `core/model`, `core/sync`, `core/webdav` |
| `core/ui` | Theme, color tokens, components, QR renderer | `core/model` |
| `feature/onboarding` | Repository setup, Nextcloud login | `core/*` |
| `feature/lists` | List tree, flat view, favorites | `core/*` |
| `feature/tasks` | Task detail, tags, recurrence, completions | `core/*` |
| `feature/devices` | Users, devices, QR linking | `core/*` |
| `feature/stats` | Statistics screens | `core/*` |
| `feature/settings` | Settings, language, self-update | `core/*` |

3. Put shared build config in `build-logic` convention plugins:
   `tohoop.kmp.library`, `tohoop.kmp.compose`, `tohoop.android.application`.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Add iOS now | Matches AGENTS.md defaults | Not a product target. Slower CI (macOS runner for every build). Blocks JVM-only libraries such as zxing in shared code. |
| One `shared` module | Less build config | Feature code mixes. Slower incremental builds. Harder to test the sync engine in isolation. |
| Separate native desktop apps | Native look | Much more code. No shared UI. |

## Consequences

- AGENTS.md §1 and §2 must say "Android and Desktop (JVM)". Update them in the
  scaffold change.
- Libraries that are JVM-only (for example zxing) can live in `commonMain`
  only behind an interface. Put them in `androidMain` and `desktopMain`, or in
  a shared `jvmMain` source set, so iOS stays possible.
- Revisit this ADR if iOS becomes a product target.

## Decision outcome (2026-11-28)

- ✅ iOS is out of scope for version 1.
