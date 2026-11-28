# ADR-0010: Split app modules for AGP 9

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer
- **Supersedes:** ADR-0001

## Context

ADR-0001 puts the Android `Activity`, the desktop `main()` and the shared UI
into one `composeApp` module. Since Android Gradle Plugin (AGP) 9.0, the
Kotlin Multiplatform plugin is not compatible with `com.android.application`
or `com.android.library` in the same module. The latest stable AGP is 9.5.3.
See the Kotlin guide "Updating multiplatform projects with Android apps to
use AGP 9".

All other parts of ADR-0001 still hold: targets are Android and Desktop (JVM),
iOS is out of scope for version 1, and the `core/*` and `feature/*` modules
stay as planned.

## Decision

We will split the app entry points from the shared app module:

| Module | Plugins | Content |
|---|---|---|
| `androidApp` | `com.android.application` (built-in Kotlin) | `Activity`, manifest, Android resources (`locales_config.xml`, launcher icon) |
| `desktopApp` | `kotlin("jvm")`, Compose | Desktop `main()`, window setup, packaging |
| `composeApp` | `kotlin("multiplatform")`, `com.android.kotlin.multiplatform.library`, Compose | Root composable, DI graph, navigation host, shared Compose resources |
| `core/*`, `feature/*` | Same as `composeApp` | Unchanged from ADR-0001 |

The targets, the iOS scope and the convention plugin names in ADR-0001 stay
in force. `tohoop.android.application` applies to `androidApp` only.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Stay on AGP 8.x | ADR-0001 unchanged | Outdated toolchain. Blocks Kotlin and Compose updates. Conflicts with AGENTS.md §7.2. |

## Consequences

- Two more small modules. Entry points hold no logic.
- `AGENTS.md` §2 layout changes to match.
