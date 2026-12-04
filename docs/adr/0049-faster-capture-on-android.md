# ADR-0049: Faster capture on Android

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Fast capture is among the most praised features: lock screen, quick settings, voice and
widgets (research of 2026-12-04). Tohoop has a widget, a share target and a speech button in
the add field.

## Decision

1. A **Quick Settings tile** "Quick add" opens the quick add screen (ADR-0030). On a locked
   phone the tile asks to unlock first: the quick add screen shows list names, which stay
   private on the lock screen.
2. Two **app shortcuts** (long press on the app icon): "Quick add" and "Add by voice". The
   voice shortcut opens quick add and starts speech input at once.
3. No new `uses-permission`. The tile service declares `BIND_QUICK_SETTINGS_TILE`, which the
   system requires of every tile.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Add over the lock screen | One step less | Shows the household's list names to anyone holding the phone |
| Assistant (Gemini) integration | Hands-free | Gemini adds only to Google Tasks; no stable third-party list API |
| **Tile and shortcuts** (chosen) | Standard Android; private | Unlock first |

## Consequences

- New strings for the tile and the shortcuts in three languages.
