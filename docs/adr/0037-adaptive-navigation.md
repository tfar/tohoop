# ADR-0037: Adaptive navigation with a bar or a rail

- **Status:** Accepted
- **Date:** 2026-12-02
- **Deciders:** Maintainer (decided in chat on 2026-12-02)

## Context

The connected app reaches its top-level screens through icons in the header of the lists
screen: All tasks, Statistics, People and Settings. Lists and the open list show side by
side only from 840 dp (window size class "expanded"). Medium widths (600–839 dp), for example
a small tablet or a foldable, show one screen at a time.

The maintainer's UI guidelines ask for:

- a **bottom navigation bar** on compact widths,
- a **navigation rail and list-detail** on medium and expanded widths,
- layouts that adapt through the Material **window size class**.

Header icons hide the main destinations behind small icons, and they compete for space
with undo, redo and the folder title. Material 3 offers `NavigationSuiteScaffold` in
`material3-adaptive-navigation-suite`. It switches between bar and rail by the window size
class from `material3-adaptive`.

Constraints:

- New dependencies need the maintainer's approval (AGENTS.md §4.3). The maintainer chose
  the adaptive libraries in chat on 2026-12-02.
- Experimental APIs need separate approval (AGENTS.md §7.2). `NavigationSuiteScaffold` and
  `currentWindowAdaptiveInfo()` are stable. `ListDetailPaneScaffold` and the Navigation 3
  `ListDetailSceneStrategy` (`adaptive-layout`, `adaptive-navigation3`) are
  `@ExperimentalMaterial3AdaptiveApi`.

## Decision

1. **Four destinations:** Lists, All tasks, Statistics and People, in this order. Lists is
   the start destination.
2. **`NavigationSuiteScaffold` shows them** (`material3-adaptive-navigation-suite` 1.9.0,
   the version of Material3 1.9.0) with the Material 3 expressive components. It uses its
   default rule, `NavigationSuiteScaffoldDefaults.navigationSuiteType`:
   - a **short navigation bar** when the width is compact, or the height is compact, or
     the device is in tabletop posture;
   - a **collapsed wide navigation rail** otherwise.
3. **On compact widths, the bar hides below a destination**: an open list, Settings and
   About. These screens have a back button, and the list keeps its add bar at the bottom.
   A destination's first screen has no back button.
4. **Settings stays a header action** of the lists screen, with the update dot (ADR-0014).
   It belongs to the Lists destination. Undo and redo (ADR-0036) also stay in the header.
5. **List-detail in the Lists destination** on medium and expanded widths: the lists on
   the left, the open list, Settings or About on the right.
   - The list pane has Material's fixed width of 360 dp. Two panes show when the content
     area next to the rail is at least 720 dp, so the detail pane also gets 360 dp.
   - A narrower medium window shows the rail and one pane, as Material's list-detail does
     by default. A test at 600–800 dp showed that 40 % panes break German list names
     into single letters.
   - The app keeps its own two-pane layout and does not use the experimental
     `ListDetailPaneScaffold`.
   - The bar or rail comes from the width size class of
     `currentWindowAdaptiveInfo().windowSizeClass` (`material3-adaptive`).
6. **Back stack.** One Navigation 3 back stack with Lists at the root. Choosing a
   destination keeps the root and puts the destination on top. Choosing the current
   destination again goes back to its first screen. Back from another destination returns
   to Lists, as Material recommends. Requests from the menu bar, the tray and widgets
   (ADR-0025, ADR-0030) use the same rules.
7. All tasks, Statistics and People use the full width of the content area.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Keep the header icons | No change | Does not meet the guidelines; destinations are hard to find |
| Bar and rail with plain `NavigationBar` / `NavigationRail` and fixed breakpoints | No new dependency | The maintainer chose the adaptive libraries; own rules for posture and height |
| **`NavigationSuiteScaffold` + own two panes** (chosen) | Stable APIs; Material's rules for bar and rail | Two new libraries |
| `ListDetailPaneScaffold` or `ListDetailSceneStrategy` for the panes | Material pane motion and predictive back between panes | Experimental API (AGENTS.md §7.2) |
| Settings as a fifth destination | Reachable from everywhere | Five long labels in German and Low German do not fit a phone's bar |

## Consequences

- New dependencies: `org.jetbrains.compose.material3:material3-adaptive-navigation-suite`
  and `org.jetbrains.compose.material3.adaptive:adaptive`, both Apache-2.0, for Android
  and desktop.
- The header of the lists screen keeps undo, redo and Settings only.
- Two panes start at about 820 dp window width (720 dp plus the rail), close to the old
  840 dp. Medium windows below that gain the rail, not a second pane.
- When `ListDetailPaneScaffold` becomes stable, revisit rule 5.
- The native macOS app (ADR-0033) follows macOS conventions with a sidebar, not this ADR.
