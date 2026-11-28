# Tohoop: design overview

- **Status:** Accepted ADRs 0001–0009 are binding. This file summarizes them.
- **Date:** 2026-11-28

Tohoop (Low German for "together") is a shared household task and shopping
list app. A shared WebDAV folder (Nextcloud first) is the only backend. There
is no Tohoop server.

## 1. Goals

| # | Goal |
|---|---|
| G1 | Several people and devices share lists through one WebDAV folder. |
| G2 | Devices work offline. Changes merge without conflicts (CRDT). |
| G3 | Lists have a hierarchy, a name, a color and an emoji. Any level can show its subtree flat. |
| G4 | Tasks have tags that are independent of lists (for example a shop). |
| G5 | Household tasks can repeat. The app tracks who did a task and when. |
| G6 | The app shows statistics that it calculates from the event log. |
| G7 | Android first. macOS and Windows desktop builds from the same code. |
| G8 | GitHub Actions builds release packages. The app can update itself outside the Play Store. |
| G9 | Automatic sync pauses in battery saver mode. Manual sync always works. |
| G10 | Notifications have shared settings and a personal override. A notification that a user dismisses on one device closes on that user's other devices. |

## 2. Non-goals for version 1

- End-to-end encryption of the folder content. The Nextcloud server sees all data.
- Access control inside one repository. Every person with folder access is trusted (ADR-0004).
- Real-time push. Sync runs on a timer, on app start and after local changes.
- CalDAV interoperability.

## 3. Architecture

```mermaid
flowchart LR
  subgraph UI["UI (Compose Multiplatform)"]
    F1[feature/lists] --- F2[feature/tasks] --- F3[feature/stats]
    F4[feature/onboarding] --- F5[feature/devices] --- F6[feature/settings]
  end
  subgraph Domain["Domain (pure Kotlin)"]
    M[core/model]
    S[core/sync<br/>HLC, ops, merge, materializer]
  end
  subgraph Data["Data"]
    D[core/data<br/>repositories, local DB]
    W[core/webdav<br/>Ktor WebDAV client]
  end
  UI --> Domain
  D --> Domain
  W --> Domain
  D --> W
```

- `core/sync` holds the CRDT logic. It has no I/O. It reads and writes
  through a `RemoteStore` interface. Tests use an in-memory fake.
- `core/data` keeps a local database. The database is a cache of the merged
  state plus an outbox of unsent local operations. The app can rebuild it from
  the remote log at any time.
- Module plan and targets: ADR-0001.

## 4. Data model

```mermaid
erDiagram
  USER ||--o{ DEVICE : "linked to"
  LIST ||--o{ LIST : "parent of"
  LIST ||--o{ TASK : contains
  TASK }o--o{ TAG : "tagged with"
  TASK ||--o{ COMPLETION : "has"
  USER ||--o{ COMPLETION : "did"
  USER ||--o{ FAVORITE : has
  FAVORITE }o--|| LIST : marks
```

| Entity | Fields (all LWW per field unless noted) |
|---|---|
| User | `nickname`, `avatarEmoji`, `colorToken`, `deleted` |
| Device | `userId`, `name`, `platform`, `deleted` |
| List | `name`, `emoji`, `colorToken`, `parentId`, `sortKey`, `defaultSort`, `showFlat` (shared default; each device can override it locally), `kind` (`shopping` / `household` / `plain`), `deleted` |
| Task | `listId`, `title`, `notes`, `quantity`, `sortKey`, `recurrence`, `done` (non-repeating tasks only), `deleted`; `tags` is an add-wins set |
| Tag | `name`, `emoji`, `colorToken`, `kind` (`shop` / `general`), `deleted` |
| Completion | Immutable fact: `taskId`, `userId`, `deviceId`, `at`. Can be revoked by id (undo). |
| Favorite | Add-wins set per user of list ids |

- `colorToken` is a palette key (for example `teal`), not a hex value. The
  theme maps it to light, dark and dynamic colors (AGENTS.md §8.2).
- `sortKey` is a fractional index string. Manual reordering changes one item only.
- IDs are random UUIDv7 strings, so a new entity never collides.

**Merge rules for deleted parents** (decided 2026-11-28):

- A list whose parent list is missing or deleted shows as a top-level list.
  A sub-list that another device adds at the same time is then never lost.
- A task whose list is missing or deleted is hidden.
- If concurrent moves create a cycle, the `parentId` write with the highest
  HLC in the cycle is ignored (ADR-0002).

## 5. Sync over WebDAV

Details: ADR-0002 (log), ADR-0003 (compaction).

```
<repo>/
├── tohoop.json                 # repo marker: format version, repo id
├── HEAD.json                   # pointer to the current snapshot (If-Match updates)
├── snapshots/<hlc>-<device>.json.zst
└── ops/<deviceId>/<seq>.jsonl.zst  # immutable zstd segments, one writer per folder
```

1. A device collects local changes as operations. Each operation has a hybrid
   logical clock (HLC) timestamp.
2. On sync, the device writes its outbox as one new segment file
   `ops/<deviceId>/<seq>.jsonl.zst`. It uses `If-None-Match: *`, so it never
   overwrites a file.
3. The device reads `HEAD.json`, the snapshot, and every segment after the
   snapshot frontier. It merges all operations in HLC order.
4. The device reads the folder ETag first. If it did not change, the device
   skips steps 3 and later.

**When sync runs** (decided 2026-11-28):

| Trigger | Type | Battery saver mode |
|---|---|---|
| App start and every 5 minutes while the main screen is visible | automatic | skipped |
| Android background job every 30 minutes (WorkManager, network required) | automatic | skipped |
| "Sync now" button | manual | runs |

The local database (SQLite) keeps every operation, the outbox and the read position per
device. The merged state is rebuilt from it on start.

```mermaid
sequenceDiagram
  participant A as Device A
  participant R as WebDAV folder
  participant B as Device B
  A->>R: PUT ops/A/0000000042.jsonl.zst (If-None-Match: *)
  B->>R: PROPFIND repo (ETag changed?)
  B->>R: GET HEAD.json, snapshot, new segments
  B->>B: merge ops by HLC, update local DB
```

## 6. Household tasks

Details: ADR-0011 (replaces ADR-0005).

- **Floating** recurrence (default): next due = last completion + interval.
- **Fixed** recurrence: next due follows a calendar rule, for example every Monday.
  A completion covers the nearest scheduled date. Doing a task one day early
  counts for that date.
- Default list order "most overdue" uses the overdue ratio
  `(now − due) / interval`. A late daily task ranks above a slightly late
  monthly task.
- "Last done", "done by whom" and "how often" are calculated from completion
  facts. They are never stored as mutable fields.

## 7. Identity and device linking

Details: ADR-0004.

- A user has a `userId` and a nickname. A device has a `deviceId`.
- A linked device shows a QR code. A new device scans it and joins the same user.
- The QR code uses the zxing bit matrix, drawn with Compose: rounded modules,
  the user color, and the user emoji in the center. Error correction level H
  keeps it readable with the center logo.

## 8. Distribution and updates

Details: ADR-0006.

- A git tag `v*` starts a GitHub Actions workflow. It builds a signed APK, a
  macOS DMG and a Windows MSI, and attaches them to a GitHub Release.
  Desktop builds are unsigned for now.
- The app checks GitHub Releases for a newer version and offers to install it.

## 9. Milestones

| # | Milestone | Done when |
|---|---|---|
| M0 | Build scaffold | `build-logic`, version catalog, empty Android and desktop apps, CI runs `./gradlew check` |
| M1 | Sync engine | `core/sync` with HLC, ops, merge and materializer. Property tests prove convergence. |
| M2 | WebDAV and Nextcloud login | Login Flow v2, credential storage, segment read and write against a real Nextcloud in a manual test |
| M3 | Lists and tasks UI | Hierarchy, flat view (shared default, per-device override), favorites, tags with shop sections, shopping use case. Navigation 3 with one pane on compact screens and two panes from 840 dp. |
| M4 | Household tasks | Recurrence editor (after last done, every N days, weekdays), "done" records a completion, overdue sort as default for household lists, due and last-done text, history with undo of the user's own newest completion |
| M4b | Notifications | Due reminders for household tasks. Settings are shared per list or task, and each user can override them. A dismissal is a per-user fact in the log, so the same notification closes on that user's other devices. Needs an ADR before work starts (data model, `POST_NOTIFICATIONS` permission, exact alarms or WorkManager). |
| M5 | Users and devices | QR linking on Android, code entry on desktop |
| M6 | Statistics | Per user, per task and per list, with accessible text summaries |
| M7 | Compaction | Snapshots, HEAD pointer, cleanup of own segments, tombstone expiry |
| M8 | Release pipeline and self-update | Tagged release produces all packages. Update flow works on Android and desktop. |
| M9 | Translation review | Native speakers reviewed `de` and `nds` strings |

## 10. Open questions

- GitHub owner for the update URL (ADR-0006).
- Low German reviewer (ADR-0009).
- Notification data model and permissions (M4b, ADR needed).
- Latest stable Android version, to set `compileSdk`, `targetSdk` and `minSdk`.
