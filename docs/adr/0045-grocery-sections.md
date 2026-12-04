# ADR-0045: Grocery sections that learn

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Shopping list apps are praised for sorting items by store section without effort, learning
from corrections (research of 2026-12-04). Tohoop sorts by shop tag only. The maintainer chose
built-in sections that learn.

## Decision

1. Twelve built-in **sections**, in walking order: produce, bakery, dairy & eggs, meat & fish,
   frozen, pantry, snacks & sweets, drinks, household, personal care, baby & pet, other.
2. A task in a shopping list gets the task field **`section`** (wire name, format 1.x).
3. Quick add (ADR-0030) gives a new shopping item a section: the section of the newest item
   with the same title in a shopping list, else a guess from a built-in word list in English,
   German and Low German, else none.
4. The task editor lets the user change the section. That correction is learned through rule
   3: the next item with that title gets the corrected section.
5. Shopping lists get the sort mode **"By section"** (`defaultSort` = `"section"`, ADR-0011
   rule 4): open items in section order under section headings; items without a section last.
   Older apps read the unknown mode as their default order.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| User-defined sections | Fits every store | Setup work before any benefit |
| Sections per shop with own order | Exact aisle order | Much more setup; few users need it |
| **Built-in sections that learn** (chosen) | Works at once; corrections stick | One order for all stores |

## Consequences

- The word list needs care and a native-speaker review for German and Low German.
- Sections are a fixed set: a new section is a code change.
