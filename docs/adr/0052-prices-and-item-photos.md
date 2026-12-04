# ADR-0052: Prices and item photos in shopping lists

- **Status:** Accepted
- **Date:** 2026-12-04
- **Deciders:** Maintainer (asked for this ADR and its implementation in chat on 2026-12-04)

## Context

Shopping list users ask for prices, running totals and item photos (research of 2026-12-04).
Tasks can already have photos as attachments (ADR-0029).

## Decision

1. A task gets the optional field **`price`**: a decimal number as text with a dot, such as
   `"1.29"`, for the whole row. Format 1.x. No currency is stored: each device shows the
   amount in the currency of its locale. A household in more than one currency is not
   supported.
2. Quick add finds a price at the end: "Milch 1,29 €", "milk $1.29", "1.29€".
3. A shopping list shows the total of its open items with a price under the list name
   ("Open: 12,40 €").
4. A row whose task has a photo attachment shows the first photo as a small thumbnail.

## Alternatives considered

| Option | Pros | Cons |
|---|---|---|
| Price per unit | Exact for weight | Needs units and quantities as numbers |
| Currency per folder | Correct across countries | A setting few need |
| **Row price, local currency** (chosen) | Simple | Mixed currencies show wrong symbols |

## Consequences

- Older apps ignore the field.
