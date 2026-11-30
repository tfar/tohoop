# ADR-0023: Motion and microinteractions

- **Status:** Accepted
- **Date:** 2026-11-30
- **Deciders:** Maintainer (decided in chat on 2026-11-30)

## Context

Tohoop has no animations. Rows jump when a task is checked, moved or deleted, and screens
change without a transition. Small animations ("microinteractions") confirm that an input
registered, keep the user's mental model of where things are, and make finishing a task
feel rewarding. Too much motion annoys people and can make some people feel unwell, so
the app needs clear rules and a way to turn motion off.

Constraints:

- Material 3 defines motion as spring tokens (`MotionScheme`, "expressive" and
  "standard"). In Compose Multiplatform Material3 1.9.0, `MotionScheme` and the
  `MaterialTheme(motionScheme = …)` parameter are `internal`. A newer pre-release would
  be a dependency change (AGENTS.md §11.2).
- Android has a system setting "Remove animations" (animator duration scale 0). Desktop
  has no reliable system setting in the JVM.
- Haptic feedback is out of scope (maintainer's choice).

## Decision

1. **One motion system.** `core/ui` defines `Motion` tokens with the spring values of the
   Material 3 **expressive** scheme. All UI motion uses these tokens, never ad-hoc
   durations:

   | Token | Damping ratio | Stiffness | Use |
   |---|---|---|---|
   | fast spatial | 0.6 | 800 | check pop, small scale changes |
   | default spatial | 0.8 | 380 | rows moving, sheets, drag lift |
   | slow spatial | 0.8 | 200 | screen transitions |
   | fast effects | 1.0 | 3800 | color and alpha of small parts |
   | default effects | 1.0 | 1600 | fades, cross-fades |
   | slow effects | 1.0 | 800 | strike-through, progress |

   Two motions are time-based, because they follow a time line, not a target: the
   milestone burst (rule 3, 600 ms, decelerating) and the sync icon spin (one turn per
   second, linear).

   When Material3 makes `MotionScheme` public, replace the tokens with it (follow-up).
2. **Limits.** Feedback finishes in about 200 ms, transitions in about 400 ms. No motion
   blocks input. Nothing loops, except a status indicator while work runs (the sync icon
   while syncing).
3. **Celebration at milestones only.** Every check gets a small pop. The checked row keeps
   its place for 0.8 s, so the pop and strike-through are seen; then it moves to "Done" or
   hides. A short particle
   burst (about 600 ms, no input blocking, no semantics) plays only when:
   - the last open task of the list is done, or
   - the last open sub-task of a parent is done.
4. **No sounds.**
5. **Reduced motion.** Motion is off when either is true:
   - Android: the system animator duration scale is 0 ("Remove animations").
   - The device-local setting "Reduce motion" in Tohoop's settings (all platforms).

   Then every token is an instant change, there are no bursts, and the sync icon does not
   rotate. Information never depends on motion: every animated change also has a final
   static state, text or semantics.

## Alternatives considered

| Option | Pros | Cons | Why not chosen |
|---|---|---|---|
| Material3 `MotionScheme` via a pre-release library | Official tokens | Dependency change to an alpha | Same values are available as our own tokens |
| Standard motion scheme | Calmer | Less lively | Maintainer chose expressive |
| Burst on every completion | More rewarding | Noisy in long shopping lists | Maintainer chose milestones |
| No particles | Minimal | Less reward | Same |
| Sounds, off by default | More "juice" | Audio code on two platforms, licensed assets, used in shops | Maintainer chose no sounds |
| System setting only | No new setting | Desktop could never turn motion off | Maintainer chose system plus app switch |

## Consequences

- New screens must use the `Motion` tokens and respect reduced motion. Reviews check it.
- UI tests can turn motion off through the setting, which keeps them stable.
- Revisit when Material3 exposes `MotionScheme`, or if users report motion problems.
