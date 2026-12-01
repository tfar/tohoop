# ADR-0007: Library stack

- **Status:** Accepted (zstd-jni replaced by zstd-kmp in ADR-0033)
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

The repository is empty. AGENTS.md §4.3 lists defaults but leaves the DI
framework and persistence open. Every new dependency needs maintainer
approval. Targets are Android and Desktop JVM (ADR-0001).

Verify every version and license against the current release before it goes
into `gradle/libs.versions.toml`.

## Decision

We will use these libraries:

| Area | Library | License | Targets | Why |
|---|---|---|---|---|
| UI | Compose Multiplatform, Material 3 | Apache-2.0 | all | AGENTS.md default |
| Navigation, lifecycle, ViewModel | JetBrains multiplatform AndroidX artifacts | Apache-2.0 | all | AGENTS.md default |
| Concurrency | kotlinx-coroutines | Apache-2.0 | all | AGENTS.md default |
| Serialization | kotlinx-serialization (JSON) | Apache-2.0 | all | Operation and snapshot format |
| Date and time | kotlinx-datetime | Apache-2.0 | all | AGENTS.md default |
| HTTP and WebDAV | Ktor client (OkHttp engine on Android, Java engine on desktop) | Apache-2.0 | all | Supports custom methods `PROPFIND`, `MOVE`. No mature KMP WebDAV library exists, so we write a thin client. |
| Local database | SQLDelight | Apache-2.0 | all | Mature on Android and JVM. Typed SQL for the materialized state and outbox. |
| Compression | zstd-jni | BSD-2-Clause | JVM (Android, desktop) | zstd for segments and snapshots (ADR-0002). Wraps the reference C library. |
| Preferences | DataStore (KMP) | Apache-2.0 | all | AGENTS.md default |
| DI | Koin | Apache-2.0 | all | Common in KMP. No code generation. |
| Secrets on Android | Tink with Android Keystore | Apache-2.0 | Android | AGENTS.md §7.4 |
| Secrets on desktop | java-keyring (macOS Keychain, Windows Credential Manager) | BSD-3-Clause | JVM | OS-backed storage instead of a plain file |
| QR encode and decode | zxing `core` | Apache-2.0 | JVM (Android, desktop) | Pure Java. We draw the matrix ourselves for a custom look. |
| Camera | CameraX | Apache-2.0 | Android | Camera preview for QR scanning. No Google Play services needed. |
| Charts | None. Draw with Compose Canvas. | — | all | Version 1 needs bar and line charts only. |
| Tests | kotlin.test, kotlinx-coroutines-test, Turbine, Ktor MockEngine | Apache-2.0 | all | AGENTS.md §9 |
| Code quality | ktlint (Gradle plugin), detekt, Android Lint, binary-compatibility-validator | Apache-2.0 / MIT | build | AGENTS.md §3 |

## Alternatives considered

| Choice | Alternative | Why not chosen |
|---|---|---|
| Koin | Metro, kotlin-inject | Compile-time safety is better, but Koin is simpler and more widely known. Revisit if runtime DI errors become frequent. |
| SQLDelight | Room KMP | Room KMP works, but SQLDelight has a longer track record on desktop JVM. |
| zxing + CameraX | ML Kit barcode scanning | ML Kit has Google terms of service and adds Google libraries. That blocks a later F-Droid release. |
| Canvas charts | Vico | Good KMP chart library. Add it later if chart needs grow. |
| java-keyring | Encrypted file with a password | The user would have to enter a password on every start. |

## Consequences

- A thin WebDAV client is our own code. It needs tests with Ktor
  `MockEngine` and one manual test against Nextcloud.
- zstd-jni ships native libraries. Check that its Android `.so` files are
  aligned for 16 KB pages (AGENTS.md §7.4) before M1 ends. Check APK size.
- zxing and zstd-jni are JVM-only. Keep them behind interfaces (`QrEncoder`, `QrDecoder`, `Compressor`),
  so iOS stays possible.

## Decision outcome (2026-11-28)

- ✅ All libraries in the table approved, including zstd-jni.
