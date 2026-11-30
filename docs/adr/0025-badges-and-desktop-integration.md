# ADR-0025: Notification badges and desktop integration

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

The daily summary (ADR-0013) tells people which household tasks are due. Users also
expect a count on the app icon, and desktop users expect a menu bar, a tray menu and an
app that keeps running in the background like other sync clients. The desktop app has a
tray icon today, used only for summary messages, and quits when its window closes.

## Decision

1. **Badge count:** the tasks of the daily summary: household tasks due today or overdue
   in lists that the user follows, over all folders (ADR-0013, ADR-0017).
2. **Android:** the summary notification carries the count (`setNumber`), and its channel
   allows badges. Launchers show it as a dot or number. Android has no badge API without a
   notification, so the badge exists while the summary notification exists. No third-party
   badge library.
3. **Desktop badge:** the dock badge on macOS (`java.awt.Taskbar` icon badge), the taskbar
   overlay on Windows (window icon badge), and the tray tooltip on all systems. The app
   refreshes it every minute and after each sync.
4. **Close to tray:** closing the window hides it; the app keeps syncing and shows the
   summary and the badge. The tray menu has Open, the due count, Sync now and Quit. The
   first time, a tray message explains this. The device setting "Keep running in the
   tray" (on by default) turns it off. Without tray support (some Linux desktops), closing
   quits.
5. **Menu bar:** File (New list, Sync now, Settings, Quit), Edit (Undo), View (Lists,
   People, Statistics) and Help (About), with shortcuts. macOS shows it in the system menu
   bar, Windows in the window.
6. No new dependency: Compose Desktop's `Tray`, `MenuBar` and AWT `Taskbar` cover it.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Badge for new changes by others | Shows activity | Needs a "last seen" marker | Maintainer chose due tasks |
| Badge choice in Settings | Flexible | More UI and tests | Same |
| ShortcutBadger and similar on Android | Badge without notification | Unmaintained, launcher hacks | Not modern Android practice |
| Quit on close | Simple | No background sync or summary on desktop | Maintainer chose tray |
| Minimal menus | Less work | Desktop users expect standard menus | Maintainer chose standard menus |

## Consequences

- On Android the badge goes away when the user dismisses the summary.
- Desktop gains a long-running process; it must stay light while hidden (no animation,
  sync only on the timer).
- Linux without tray support behaves as before.
