# ADR-0009: Tone of address and Low German spelling

- **Status:** Accepted
- **Date:** 2026-11-28
- **Deciders:** Maintainer

## Context

AGENTS.md §8.1 makes the tone of address and the Low German spelling variant
a human decision. Tohoop is a household app for family and flatmates.

## Decision

1. **German:** use "du" (informal). Household apps address people in
   their private life.
2. **Low German:** use "du". Use the Sass'sche Schrievwies spelling
   (Northern Low German), the most widely used written standard.
3. Mark all agent-drafted `de` and `nds` strings for native-speaker review
   (AGENTS.md §8.1).

## Alternatives considered

| Option | Why not chosen |
|---|---|
| "Sie" | Too formal for a family or flatmate app. |
| Regional Low German spelling (for example Westphalian or East Frisian forms) | Smaller readership. Hard to review without a local speaker. |

## Consequences

- Glossary terms in `docs/glossary.md` follow this choice.
- Revisit if the target audience shifts to formal settings (for example offices).

## Decision outcome (2026-11-28)

- ✅ "du" in German and Low German.
- ✅ Sass'sche Schrievwies.
- ✅ German reviewer: maintainer.
- ⚠️ No Low German reviewer yet. All `nds` strings stay marked as unreviewed.
