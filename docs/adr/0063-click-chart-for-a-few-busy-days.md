# ADR 0063: A click chart that reads right when the clicks came on only a few days

- **Status:** Accepted (24 Dec 2026).
- **Code:** `ClickChart` in `frontend/components/links/click-chart.tsx` (the dashboard's link panel, the insights page
  and the home page's example); tests in `click-chart.test.tsx`.

## Context

Most links get their clicks in bursts: shared once in a group, opened that day and the next, then quiet. A typical
30-day chart had two real bars and 28 quiet days. Every quiet day drew a 2 px stub, so the axis looked like a broken
dashed line. The two real bars had no numbers: the reader had to point at each one. In the dashboard panel the
columns are about 10 px wide, which is a small target to hit.

The data was right and the chart was honest. It just showed the wrong thing first: the empty days, not the busy ones.

## Options

| Option | For | Against |
|---|---|---|
| Keep the bar chart, drop days without clicks | Only bars that matter | Hides when nothing happened, and bunches up days that weren't next to each other: it lies about time |
| A different form for few busy days (a list of days, dots) | Every number readable | Two forms for one measure: the same link reads differently from one week to the next |
| **The same bars: nothing on a quiet day, numbers on up to five busy ones, and the headline says how few** | One form for every link; time stays to scale; the main number readable without pointing | A cut-off (five) to choose, and a rule for busy days side by side |

## Decision

1. **A quiet day draws nothing.** The axis line is the zero. Pointing at or focusing any day, a quiet one too,
   lights its whole column and puts its count in the headline, as before.
2. **Up to five busy bars (days, or weeks on a long range), each bar carries its number.** From six on, numbering
   every bar would crowd the chart, so the numbers stay with pointing, the headline and the screen reader's labels.
3. **Where busy days touch, only the tallest of them gets a number** (the first, if tied). In the 10 px columns of the
   dashboard panel, "128" next to "96" would overlap. The headline and pointing still give each one.
4. **The headline says how few:** "12 clicks in 30 days, all on 2 of them, most on 1 Dec". For a single day it names
   it: "4 clicks in 30 days, all on 3 Dec". It says nothing extra when every day had clicks, and doesn't name days
   on a weekly chart.
5. **Bars are at most 24 px wide, with 4 px rounded tops,** so a 7-day chart on a wide page isn't a row of slabs.

## Evidence

- `click-chart.test.tsx`, 8 tests:
  - the headline for few days, for one day, for every day busy, and for a weekly chart;
  - nothing drawn on a quiet day;
  - five busy days numbered and six not;
  - only the tallest of touching busy days numbered, the first when tied.
- Mutation checks, 11 of 11 caught. Among them: the cut-off moved to 4 or 6; ties going to the last; "all on"
  said for weeks or when every day was busy; a quiet day drawing a bar again.
- Looked at in light and dark, on a 1440 px screen and a 390 px phone: dashboard panel, insights page, home page
  example (14 busy days, so no numbers, as before). Browser suite, accessibility scans included: 126 passed.

## Consequences

- (+) What a link owner sees most often (a few busy days) reads at a glance, without pointing.
- (+) One form for every link, and time stays to scale.
- (−) Five is a judgement, not a measurement; a link with six busy days loses all its numbers at once.
- (−) Next to a taller busy neighbour, a busy day's number is only in the headline and on pointing.
