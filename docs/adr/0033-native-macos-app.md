# ADR-0033: Native macOS app with SwiftUI and shared Kotlin logic

- **Status:** Accepted
- **Date:** 2026-12-01
- **Deciders:** Maintainer (decided in chat on 2026-12-01)

## Context

The maintainer wants a native macOS GUI for tohoop. It must share the business logic with
the Kotlin app. Today the targets are Android and Desktop JVM (ADR-0010). The desktop app
uses Compose Desktop on all systems, so on macOS it does not look or behave like a native
app.

Current state of the shared code (2026-12-01):

| Module | Portable to Kotlin/Native? | Blocker |
|---|---|---|
| `core/model` | Yes | None. `commonMain` only. |
| `core/sync` | Yes | None. `commonMain` only. |
| `core/webdav` | Yes | Needs a Ktor engine for Apple (`ktor-client-darwin`). xmlutil supports native. |
| `core/data` | Partly | JVM adapters in `desktopMain`: `ZstdCompressor` (zstd-jni), `KeyringCredentialStore` (java-keyring), `JvmUpdateCrypto` (Tink), Ktor Java engine, SQLDelight JDBC driver. |
| `feature/*` ViewModels | Yes, after a split | The 8 ViewModels import only `core/*`, coroutines and `androidx.lifecycle.ViewModel`. They live in Compose modules today. `ListDetailViewModel` uses `core.ui.MoveTarget`. |
| `core/ui`, Compose screens | No (not wanted) | The macOS app draws its own UI in SwiftUI. |

Forces:

- Business logic must exist once. Sync, merge and scheduling bugs must not be fixed twice.
- ADR-0002 and ADR-0003 fix the on-disk format: zstd segments and snapshots. The macOS
  app must read and write the same bytes.
- Strings exist in English, German and Low German (AGENTS.md §8.1). Translations must not
  be kept twice.
- ADR-0013 (notifications), ADR-0014 (self-update), ADR-0025 (badge, tray, menu bar) and
  ADR-0029 (attachments) all have desktop parts that need a macOS answer.

## Decision

We will build a SwiftUI app for macOS on top of one Kotlin/Native framework, `TohoopKit`.

```mermaid
flowchart LR
  subgraph Swift["macosApp (Xcode, SwiftUI)"]
    V[Views] --> A[Swift adapters: Observable wrappers]
  end
  subgraph Kotlin["TohoopKit.xcframework (Kotlin/Native)"]
    P[feature/*-presentation: ViewModels, UiState]
    D[core/data + macosMain adapters]
    S[core/sync, core/webdav, core/model]
    P --> D --> S
  end
  A --> P
```

1. **Target:** add `macosArm64` to the KMP library convention plugin for every module the
   framework needs. Apple silicon only. No iOS in this step.
2. **Presentation split:** move each ViewModel and its `UiState` from `feature/<name>` to
   a new Compose-free module `feature/<name>-presentation`. The Compose screens stay in
   `feature/<name>` and depend on it. Move `MoveTarget` from `core/ui` to `core/model`.
   This keeps one ViewModel per screen for both UIs.
3. **Framework module:** a new module `shared-apple` exports the presentation modules and
   `core/model` as `TohoopKit.xcframework`. It owns the Koin graph for macOS.
4. **macOS adapters in `core/data/src/macosMain`:**
   - HTTP: Ktor Darwin engine. HTTPS trust follows ADR-0012 through the system trust store.
   - Database: SQLDelight native driver.
   - Credentials: Keychain through the Security framework (platform interop, no library).
   - Compression: `square/zstd-kmp` on all targets. It replaces zstd-jni (Q3).
   - Update signature check: a native check with the Security framework (Q5).
5. **Swift interop:** hand-written wrappers, no dependency and no experimental API (Q2).
   `TohoopKit` exposes each ViewModel through a small `FlowWatcher`-style class. Swift code observes `StateFlow<UiState>` and
   sends events. It holds no business logic.
6. **Strings:** a Gradle task generates a String Catalog (`Localizable.xcstrings`) for
   `en`, `de` and `nds` from `composeResources/values*/strings.xml`. The XML files stay the
   single source.
7. **App module:** `macosApp/` holds an XcodeGen `project.yml` (the `.xcodeproj` is
   generated, not committed), `App`, scenes, views, menu bar,
   dock badge and notifications (`UserNotifications`). It holds no business logic.
8. **Scope of the first release:** full parity with the Compose app (Q4).
9. **JVM desktop app:** the native app replaces it on macOS. The JVM app stays for Windows (Q1).
10. **Self-update:** the macOS app uses the ADR-0014 release channel. It installs `.app`
    bundles with its own code (Q5).
11. **Minimum version:** macOS 26 (Q6).
12. **Signing:** unsigned builds for now. Signing and notarization come later (Q7).

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| **A. SwiftUI + Kotlin/Native framework (recommended)** | Real native look, menus, keyboard handling and accessibility. Logic shared. | New target, new build path (Xcode), new interop layer. All screens drawn twice. |
| B. Compose Multiplatform on `macosArm64` | Reuses all screens | Not a native look. Compose for native macOS is not a stable, supported target. Does not meet the request. |
| C. Keep the JVM desktop app, add native polish (menu bar, dock) | Little work, already partly done (ADR-0025) | Still Compose look. Not a native GUI. |
| D. SwiftUI app talks to the JVM app over local IPC | No Kotlin/Native port | Two processes, a JVM to ship, a private protocol to maintain. |
| E. Rewrite logic in Swift | No interop | Logic exists twice. Breaks the "fix once" force. |

## Questions and answers

| # | Question | Options | Recommendation | Decision |
|---|---|---|---|---|
| Q1 | What happens to the JVM desktop app on macOS? | (a) Native app replaces it on macOS; JVM app stays for Windows. (b) Both ship. | (a) | (a) |
| Q2 | Swift interop for Flows and suspend functions | (a) SKIE (Touchlab, Apache-2.0, new Gradle plugin). (b) Kotlin Swift export (check stability for Kotlin 2.4.21). (c) Hand-written `FlowWatcher` wrappers, no dependency. | (c) for the first step; revisit (a) if wrappers grow. | (c) Own wrappers (amended 2026-12-01) |
| Q3 | zstd on Kotlin/Native | (a) `com.squareup.zstd:zstd-kmp` for all targets, replacing zstd-jni (verify license, targets, maintenance). (b) cinterop to a bundled libzstd built from source. | (a), if the check passes | (a) |
| Q4 | First release scope | (a) Full parity. (b) Onboarding, lists, tasks, sync. People, stats and settings later. | (b) | (a) Full parity |
| Q5 | Self-update on macOS (ADR-0014) | (a) Reuse the ADR-0014 channel with a native signature check. (b) Sparkle (new dependency). (c) No self-update in the first release. | (c), then decide with Q1 | (a) ADR-0014 channel |
| Q6 | Minimum macOS version | (a) macOS 15. (b) macOS 26 (latest). | (a): `@Observable` and current SwiftUI APIs, wider reach | (b) macOS 26 |
| Q7 | Signing and notarization | Needs an Apple Developer ID and a macOS CI runner. | Maintainer decision | Unsigned for now |

## Consequences

- The wrappers are our own code. They need tests, and they grow with every ViewModel.
  Revisit SKIE or Swift export (Alpha on 2026-12-01) if they become a burden.
- Unsigned builds: users must allow the app in System Settings on first start.
- Full parity before the first release makes this a long project. Ship it in several
  branches that each leave `main` working.
- `build-logic` changes: the KMP library convention gains `macosArm64`. A new convention
  for the framework. Detekt and ktlint already cover `macosMain`.
- Module structure changes: 6 `feature/*-presentation` modules, `shared-apple`,
  `macosApp`. AGENTS.md §2 and §3 need updates (build and test commands for macOS).
- `./gradlew check` gains Kotlin/Native compilation. CI needs a macOS runner. Build time
  grows.
- Every new UI feature now needs a SwiftUI screen as well. The PR template should ask for it.
- `nds` in Apple String Catalogs: check that macOS resolves the `nds` locale before step 6
  is final. Otherwise, use a fallback rule and record it.
- Revisit this decision if Compose for native macOS becomes stable and native-looking, or if
  the SwiftUI screens fall behind the Compose screens.

## Decision outcome (2026-12-01)

- ✅ Option A, with the answers in the table above.
- ✅ `square/zstd-kmp` approved, on condition that a check of its license, targets and
  maintenance passes. Report the result before it goes into the version catalog.
- ✅ `ktor-client-darwin` and `sqldelight-native-driver` approved.
- ✅ XcodeGen approved as a build tool for `macosApp` (MIT, Homebrew).
- ✅ `square/zstd-kmp` check passed: Apache-2.0, 0.4.0 (2025-10-02), targets include
  `macos_arm64`, JVM (macOS, Windows, Linux) and Android. 64-bit Android libraries are
  16 KB aligned.

### Amendment (2026-12-01, before merge)

The maintainer changed Q2 from Swift export to hand-written wrappers. Swift export is Alpha
in the Kotlin docs, and AGENTS.md §7.2 avoids experimental APIs. Nothing was built on the
first answer.
