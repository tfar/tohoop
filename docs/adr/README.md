# Architecture Decision Records

Format and rules: `AGENTS.md` §5. Do not build on a `Proposed` ADR.

| ADR | Title | Status |
|---|---|---|
| [0001](0001-platform-scope-and-modules.md) | Platform scope and module structure | Superseded by ADR-0010 |
| [0002](0002-sync-append-only-op-log-on-webdav.md) | Sync with an append-only operation log on WebDAV | Accepted |
| [0003](0003-snapshots-compaction-and-cleanup.md) | Snapshots, compaction and cleanup | Accepted (cleanup rollout amended by ADR-0016) |
| [0004](0004-identity-device-linking-and-trust.md) | Identity, device linking and trust model | Accepted (linking flow amended by ADR-0015) |
| [0005](0005-recurrence-and-overdue-order.md) | Recurrence and overdue order | Superseded by ADR-0011 |
| [0006](0006-release-pipeline-and-self-update.md) | Release pipeline and self-update | Superseded by ADR-0014 |
| [0007](0007-library-stack.md) | Library stack | Accepted (zstd-jni replaced by ADR-0033) |
| [0008](0008-nextcloud-login-and-repository-setup.md) | Nextcloud login and repository setup | Accepted (rule 3 superseded by ADR-0012, rule 8 by ADR-0017) |
| [0009](0009-tone-of-address-and-low-german-spelling.md) | Tone of address and Low German spelling | Accepted |
| [0010](0010-split-app-modules-for-agp-9.md) | Split app modules for AGP 9 | Accepted |
| [0011](0011-recurrence-due-dates-for-fixed-schedules.md) | Recurrence and overdue order, with due dates for fixed schedules | Accepted (interval unit amended by ADR-0042) |
| [0012](0012-plain-http-for-lan-servers.md) | Plain HTTP and private certificates for home servers | Accepted |
| [0013](0013-notifications.md) | Notifications for due household tasks | Accepted |
| [0014](0014-release-channel-and-self-update.md) | Release channel and self-update for a private repository | Accepted |
| [0015](0015-device-link-codes.md) | Link codes in the shared folder | Accepted |
| [0016](0016-compaction-rollout.md) | Compaction rollout in two steps | Accepted |
| [0017](0017-several-shared-folders-per-install.md) | Several shared folders per install | Accepted |
| [0018](0018-shared-folder-name.md) | Shared folder name in tohoop.json | Accepted |
| [0019](0019-undo-with-compensating-changes.md) | Undo with compensating changes | Superseded by ADR-0036 |
| [0020](0020-task-change-history-in-snapshots.md) | Task change history in the state and in snapshots | Accepted |
| [0021](0021-hide-done-tasks-and-additive-fields.md) | Hide done tasks, and additive fields in format 1.x | Accepted |
| [0022](0022-sub-tasks.md) | Sub-tasks | Accepted |
| [0023](0023-motion-and-microinteractions.md) | Motion and microinteractions | Accepted |
| [0024](0024-smart-sync-intervals.md) | Smart sync intervals | Accepted |
| [0025](0025-badges-and-desktop-integration.md) | Notification badges and desktop integration | Accepted |
| [0026](0026-license-list-at-build-time.md) | License list from a build task | Accepted |
| [0027](0027-detect-clock-skew.md) | Detect clock skew between devices | Accepted |
| [0028](0028-merge-superseded-outbox-writes.md) | Merge superseded field writes in the outbox | Accepted |
| [0029](0029-attachments.md) | Attachments | Accepted |
| [0030](0030-quick-add-sharing-and-widgets.md) | Quick add syntax, sharing and home-screen widgets | Accepted |
| [0031](0031-shared-folder-description.md) | Shared folder description, and telling folders apart | Accepted |
| [0032](0032-all-folders-view.md) | All folders in one overview | Accepted |
| [0033](0033-native-macos-app.md) | Native macOS app with SwiftUI and shared Kotlin logic | Accepted |
| [0034](0034-shared-folder-facts.md) | Shared folder facts in Statistics | Accepted |
| [0035](0035-all-open-tasks-view.md) | All open tasks in one view | Accepted |
| [0036](0036-undo-and-redo.md) | Undo and redo | Accepted |
| [0037](0037-adaptive-navigation.md) | Adaptive navigation with a bar or a rail | Accepted |
| [0038](0038-task-statistics-streaks-and-awards.md) | Per-task statistics, streaks and awards | Accepted (rule 3 amended by ADR-0053) |
| [0039](0039-sort-direction-and-overview-order.md) | Sort direction, and the order of the list overview | Accepted |
| [0040](0040-skip-postpone-and-plan-the-day.md) | Skip or postpone a repeating task, and plan the day | Accepted (skip amended by ADR-0043) |
| [0041](0041-due-dates-for-one-time-tasks.md) | Due dates for one-time tasks | Accepted |
| [0042](0042-week-and-month-repeats.md) | Repeats in weeks and calendar months | Accepted |
| [0043](0043-skip-passes-over-past-occurrences.md) | One skip passes over all past occurrences | Accepted |
| [0044](0044-personal-reminders.md) | Personal reminders at a set time | Accepted |
| [0045](0045-grocery-sections.md) | Grocery sections that learn | Accepted |
| [0046](0046-due-bar-for-chores.md) | A "how due" bar for repeating chores | Accepted |
| [0047](0047-household-pause.md) | Pause the household's chores | Accepted |
| [0048](0048-chore-rotation.md) | Chore rotation without ranking | Accepted |
| [0049](0049-faster-capture-on-android.md) | Faster capture on Android | Accepted |
| [0050](0050-sync-status.md) | A visible sync status | Accepted |
| [0051](0051-effort-and-quick-tasks.md) | Effort and a "quick tasks" filter | Accepted |
| [0052](0052-prices-and-item-photos.md) | Prices and item photos in shopping lists | Accepted |
| [0053](0053-chore-time-tracker.md) | A shared chore time tracker with optional high scores | Accepted |
| [0054](0054-invite-household-members.md) | Invite a household member with a QR code | Proposed |

