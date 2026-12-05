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
  TASK ||--o{ TASK : "parent of (one level)"
  TASK }o--o{ TAG : "tagged with"
  TASK ||--o{ COMPLETION : "has"
  USER ||--o{ COMPLETION : "did"
  USER ||--o{ FAVORITE : has
  FAVORITE }o--|| LIST : marks
```

| Entity | Fields (all LWW per field unless noted) |
|---|---|
| User | `nickname`, `avatarEmoji`, `colorToken`, `deleted` |
| Device | `userId`, `name`, `platform`, `clockOffsetMinutes` (ADR-0027), `deleted` |
| List | `name`, `emoji`, `colorToken`, `parentId`, `sortKey`, `defaultSort`, `showFlat` (shared default; each device can override it locally), `kind` (`shopping` / `household` / `plain`), `hideDone` (ADR-0021), `deleted` |
| Task | `listId`, `parentId` (parent task, ADR-0022), `title`, `notes`, `quantity`, `sortKey`, `recurrence`, `done` (non-repeating tasks only), `deleted`; `tags` and `attachments` (ADR-0029) are add-wins sets |
| Tag | `name`, `emoji`, `colorToken`, `kind` (`shop` / `general`), `deleted` |
| Completion | Immutable fact: `taskId`, `userId`, `deviceId`, `at`. Can be revoked by id (undo). |
| Favorite | Add-wins set per user of list ids |

- `colorToken` is a palette key (for example `teal`), not a hex value. The
  theme maps it to light, dark and dynamic colors (AGENTS.md §8.2).
- `sortKey` is a fractional index string. Manual reordering changes one item only.
- **Sub-tasks (ADR-0022).** One level, in the same list as the parent. Read-time rules
  show a sub-task at top level when its parent is missing, in another list, or a sub-task
  itself, so concurrent edits give the same tree on every device. A sub-task's `sortKey`
  orders it among its siblings. Completing a repeating parent resets its sub-tasks.
- **Attachments (ADR-0029).** Photos, pictures and files on tasks. References live in the
  task set `attachments`; the files are in `attachments/` on the server, written once and
  uploaded before the segments. Photos are scaled to 2048 px JPEG without metadata (25 MB
  limit). Devices download files on demand into a 200 MB cache.
- **Uploads (ADR-0028).** A segment holds only the newest write of each field of the outbox.
- **Clock check (ADR-0027).** Each device compares its clock with the server's `Date`
  header and stores the offset in its device record; a wrong clock shows a warning.
- **Smart sync (ADR-0024).** An optional sync frequency that learns from other devices'
  changes in the last 28 days, in 6 day parts × weekday/weekend, within the Often and
  Rarely bounds.
- **Badges and desktop (ADR-0025).** The due count shows as a launcher badge (with the
  Android summary notification), on the dock or taskbar icon, and in the tray. On desktop,
  closing the window keeps Tohoop in the tray; a menu bar offers the main commands.
- **About and licenses (ADR-0026).** A build task lists every shipped library with its
  license; the About screen shows the list with the app version.
- **Motion (ADR-0023).** One set of spring tokens (Material 3 expressive values) in
  `core/ui`. Rows slide and fade, checks pop, a checked row keeps its place for 0.8 s,
  and a short burst marks a finished list or parent. "Reduce motion" (app setting, or
  Android's "Remove animations") turns all of it off.
- **Moving.** "Move to…" is a bottom sheet on phones and a dialog on wide windows, with
  search and the 3 lists this device used last. Every change to the order or the
  hierarchy also works without drag: screen reader actions, and Alt+arrow keys on a
  focused row.
- IDs are random UUIDv7 strings, so a new entity never collides.
- **Times and history (ADR-0020).** Created, last changed and done times come from
  the HLCs of the field registers; the HLC's device leads to the person. The state
  keeps the newest 50 changes per task, and snapshots carry them in `history`.
- **Hide done (ADR-0021).** With `hideDone`, done items are hidden, and a repeating
  task is hidden from its completion until it is due again. New fields on existing
  entity types are allowed in format 1.x; new entity types are not.
- **Suggestions.** Typing a new task suggests titles of earlier tasks (also done
  and deleted ones, until their tombstones expire) from lists of the same kind.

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
├── tohoop.json                 # repo marker: format version, repo id, shared name (ADR-0018)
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

**Several shared folders (ADR-0017).** One install connects to several folders, each
with its own login, database, user and device id. All of them sync; the UI shows one at
a time. The first folder keeps `tohoop.db` and the old account keys.

**Undo and redo (ADR-0036).** Each local change records its inverse steps; undo applies
them as new operations, and the inverse of the undo becomes the redo step. Deletes wait
until the undo snackbar closes, the next change, or the app going to the background. The
UI offers undo with a snackbar after deletes and "done", Undo and Redo buttons in the
header, and Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z on desktop.

**Navigation (ADR-0037).** Lists, All tasks, Statistics and People are destinations of
a bottom bar on compact windows and a rail on wider windows. Lists shows the lists and
the open list side by side when both get 360 dp.

**When the app syncs.** `SyncPolicy` decides per trigger. Three device settings
control it: "Sync automatically" (`SyncFrequency`), "On battery, sync only when
I ask" (on by default) and "Send changes after" (`SendDelay`, 30 s by default).

| Trigger | When | Battery saver | On battery, only on demand | Only when I ask |
|---|---|---|---|---|
| `MANUAL` | "Sync now" | runs | runs | runs |
| `LOCAL_CHANGES` | `SendDelay` after a change, batched | runs | runs | runs |
| `APP_START` | the app becomes visible | skipped | runs | runs |
| `DAILY_SUMMARY` | before the daily summary (ADR-0013) | skipped | runs | runs |
| `TIMER` | `SyncFrequency` while open and in the background | skipped | skipped | skipped |

Android runs background syncs with WorkManager, with `setRequiresCharging` when
"only on demand" is on, and sends changes with one-time work. Desktop reads the
battery from `pmset` (macOS) or the .NET power status (Windows).

**Home servers on Android 17.** Android 17 blocks connections to the local network
for apps that target API 37, unless the user grants `ACCESS_LOCAL_NETWORK`. The app
asks only if the server address is on the local network: a `.local` name, or a name
or IP address in a private, link-local or shared range (`LocalAddresses`). It asks in
the onboarding before the login, and at app start if the permission is missing. A
short explanation (`LocalNetworkDialog`) comes before the system prompt. ADR-0012
covers HTTPS and private CAs for these servers.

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

Details: ADR-0004 and ADR-0015.

- A user has a `userId`, an avatar emoji and an optional nickname. A device has
  a `deviceId`.
- The avatar replaces the name everywhere: an emoji from a fixed set of 60
  (`AvatarEmojis`), on the user color. Each person in a household has their own
  emoji. The nickname shows only on hover or long press, and screen readers read
  it as the avatar's description. Without an emoji, the app shows the nickname.
  The People screen is the exception: it names each person, so it shows the
  nickname next to the avatar.
- "Link a device" on the People screen writes a 6-character link code to the
  user record. The code expires after 15 minutes. The screen shows it as text
  and as a QR code `tohoop://link?v=1&repo=…&user=…&code=…`.
- During onboarding, the new device chooses "I already use Tohoop on another
  device", then scans the QR code (Android, CameraX) or types the code. It
  registers only itself and clears the code.
- The QR code uses the zxing bit matrix, drawn with Compose: rounded modules,
  the user color, and the user emoji in the center. Error correction level H
  keeps it readable with the center logo.

## 8. Distribution and updates

Details: ADR-0014 (supersedes ADR-0006).

- A tag `vX.Y.Z` on `main` starts `.github/workflows/release.yml`. It builds a
  signed APK, a DMG and an MSI, writes `SHA256SUMS`, signs it with Ed25519, and
  publishes all files to the public repository `tfar/tohoop-releases`.
  The DMG is the native macOS app (ADR-0033, `scripts/package-macos-app.sh`); the
  MSI is the JVM app for Windows. Desktop builds are unsigned. A JVM app on macOS
  updates to the native app through the same DMG: it keeps the data folder and the
  keychain entries.
- `UpdateChecker` (`core/data`) reads the latest release at most once a day,
  if the setting is on. It trusts only `SHA256SUMS` with a valid signature and
  files with the signed hash.
- Android installs with `PackageInstaller`. Desktop opens the installer and
  quits.
- Required secrets: `TOHOOP_KEYSTORE_BASE64`, `TOHOOP_KEYSTORE_PASSWORD`,
  `TOHOOP_KEY_ALIAS`, `TOHOOP_KEY_PASSWORD`, `TOHOOP_UPDATE_SIGNING_KEY` and
  `TOHOOP_RELEASES_TOKEN`.

## 8a. Snapshots and statistics

Details: ADR-0003 and ADR-0016.

- After a successful sync, a device may compact, at most once per day. It
  writes `snapshots/<hlc>-<device>.json.zst` and replaces `HEAD.json` with
  `If-Match`, then reads `HEAD.json` back. On Nextcloud, two writes of the same
  size in the same second keep the ETag, so `If-Match` alone is not enough.
- `HEAD.json` keeps the frontier of the current snapshot and a short history.
  Cleanup of own segments needs a snapshot that is at least 30 days old.
- Completions older than 90 days fold into monthly counts per task and user.
  The newest completion of each task stays a fact.
- Statistics count occurrences (ADR-0011 rule 5): who did how much, per list,
  per task, and a heat map of the last 13 weeks.

## 9. Milestones

| # | Milestone | Done when |
|---|---|---|
| M0 | Build scaffold | `build-logic`, version catalog, empty Android and desktop apps, CI runs `./gradlew check` |
| M1 | Sync engine | `core/sync` with HLC, ops, merge and materializer. Property tests prove convergence. |
| M2 | WebDAV and Nextcloud login | Login Flow v2, credential storage, segment read and write against a real Nextcloud in a manual test |
| M3 | Lists and tasks UI | Hierarchy, flat view (shared default, per-device override), favorites, tags with shop sections, shopping use case. Navigation 3 with one pane on compact screens and two panes from 840 dp. |
| M4 | Household tasks | Recurrence editor (after last done, every N days, weekdays), "done" records a completion, overdue sort as default for household lists, due and last-done text, history with undo of the user's own newest completion |
| M4b | Notifications | Daily summary of due household tasks (ADR-0013): shared list setting with a synced personal override, personal summary time, dismissal closes the summary on all of the user's devices with their next sync. Android: WorkManager and `POST_NOTIFICATIONS`. Desktop: tray while the app runs. |
| M5 | Users and devices | QR linking on Android, code entry on desktop |
| M6 | Statistics | Per user, per task and per list, with accessible text summaries |
| M7 | Compaction | Snapshots, HEAD pointer, cleanup of own segments, tombstone expiry |
| M8 | Release pipeline and self-update | Tagged release produces all packages. Update flow works on Android and desktop. |
| M9 | Translation review | Native speakers reviewed `de` and `nds` strings |

## 10. Open questions

- Low German reviewer (ADR-0009).
- Latest stable Android version, to set `compileSdk`, `targetSdk` and `minSdk`.
