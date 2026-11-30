# ADR-0030: Quick add syntax, sharing and home-screen widgets

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

Most items reach a household list in passing: a thought in the kitchen, a recipe in a
browser, a message from a partner. Today every item needs the app opened, a list chosen,
the title typed, and the quantity, tags and repeat set in the editor. Other apps solve this
with natural language input (Todoist), sharing into the app (Bring!), voice input and
home-screen widgets (Microsoft To Do, Google Tasks).

## Decision

1. **Quick add syntax**, parsed when an item is added (en, de, nds), by one pure parser in
   `core/model`:
   - **Quantity** at the start, only in shopping lists: `2 l Milch`, `3x Brot`, `500 g Mehl`.
   - **Tags** with `#`: `#Rewe`. A known tag is matched without case; an unknown one is
     created (a shop tag in shopping lists, a general tag elsewhere).
   - **Repeat** phrases at the end: "every day / täglich / elk Dag", "every 3 days / alle 3
     Tage / alle 3 Daag", "weekly / jede Woche / elk Week", "every 2 weeks / alle 2 Wochen /
     alle 2 Weken", weekday names ("every Saturday / jeden Samstag / samstags / elk
     Sünnavend", also lists like "Mon and Thu"). Intervals repeat after the last completion
     (ADR-0011 rule 1); weekdays are a fixed schedule.
   - The add field shows chips for what the parser found. Tapping a chip's close button
     keeps that part as literal text. Suggestions (earlier titles) add the title literally.
2. **Sharing into Tohoop (Android):** an exported activity accepts `text/plain` shares.
   Each non-empty line becomes an item (list bullets and check boxes removed), parsed with
   the quick add syntax. The person picks the list; recent lists come first. The activity
   reads only the shared text.
3. **App shortcuts:** dynamic shortcuts "Add to <list>" for up to three favorite lists open
   the list with the add field focused.
4. **Voice:** a microphone button in the add field starts the system speech input
   (`RecognizerIntent`). It needs no permission; the button is hidden where no speech input
   exists, and on desktop.
5. **Widgets (Android), with Jetpack Glance** (approved as a new dependency on 2026-11-30):
   - **List widget:** the person chooses a list when placing it. It shows the list's open
     top-level items with check boxes; checking one marks it done (a repeating task records a
     completion). The title opens the list; a + button opens the list with the add field
     focused. Several widgets can show several lists.
   - **Quick add widget:** one button that opens the add screen of point 2 with an empty text.
   - Widgets refresh after local changes and after syncs.
6. **Desktop:** the tray menu gets "Quick add…", which opens the same add screen in a small
   window.
7. No change to the sync format: items are created with existing fields.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Plain RemoteViews widgets | No new dependency | More code, harder Material 3 styling | Maintainer approved Glance |
| A widget for "due today" across lists | Overview | Less useful for shopping | Maintainer chose one list per widget |
| Quantity parsing in every list | Uniform | "2 Fenster putzen" would lose its number | Quantities belong to shopping lists |
| An in-app speech engine | Offline, own UI | Dependency or microphone permission | The system speech input needs neither |
| Chore assignment and rotation | Fairness | Product decisions open | Maintainer skipped it for now |

## Consequences

- Typing `#` and repeat words in a title now has a meaning; the chips make it visible and
  reversible before the item is added.
- The exported share activity is a new entry point; it treats the shared text as untrusted
  input and only creates items after the person confirms.
- Glance adds to the Android app size; revisit if it grows too much.
