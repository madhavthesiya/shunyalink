# ADR 0046: The coding profile is drawn as a climb, rendered on the server

- **Status:** Accepted (6 Dec 2026). The layout (point 1) and the difficulty colours (point 5) are superseded by [ADR 0052](0052-coding-profile-as-a-portfolio.md) (8 Dec 2026).
- **Code:** `frontend/app/cp/[username]/page.tsx`, `frontend/components/cp/` (`cp-page.tsx`, `climb.tsx`, `roast.tsx`),
  `frontend/lib/cp.ts` (and its tests), `serverGet` in `frontend/lib/api.ts`.
- **Design:** the owner chose it on 6 Dec from three concepts (A chain, B scorecard, C climb): C's climb as the hero, A's table under it.

## Context

The coding profile was the last page in the old look. The U9 audit found:
- a grey glass design that nothing else uses;
- a headline of "0" when the numbers were missing;
- "Back to Bio" covering "Roast me" on phones;
- traffic-light colours for LeetCode difficulty, which read as good and bad;
- 947 KB of JavaScript, most of it a chart library used by two small widgets.

The page was a client component that fetched after loading, so it showed a spinner first, and search engines saw no numbers.

## Options

| Option | For | Against |
|---|---|---|
| Restyle the old widgets | Small change | Keeps the chart library, the spinner and five unrelated cards |
| One summary number per platform, no chart | Light | Loses the one thing that shows progress over time |
| **The rating history as the page's picture, and one table for every platform** | The data is the artwork; one table compares platforms whose scales differ, with no shared axis | A custom SVG chart to build and test |

## Decision

1. **The Codeforces rating history is the hero, drawn as a mountain.** Each layer is a Codeforces rank, in fixed colours
   that keep white text at 4.5:1. A flag marks the best rating. A dashed line marks the next rank when it's within 400 points.
   The headline says how far away it is ("258 points from Candidate Master"). Without a Codeforces history, the headline falls back to
   LeetCode, then other solved problems, then GitHub, and the page says plainly when nothing is linked.
2. **Every number is checked before it's shown** (`lib/cp.ts`). "N/A", "—" and 0 are treated as missing, never as a score.
   Platforms that didn't answer are named under the table.
3. **The chart is SVG with HTML text on top.** Labels stay readable at any width. On phones the chart stretches taller,
   and lines keep their width. Each contest can be reached with the pointer or the arrow keys, and is described in a status line.
4. **Rendered on the server, with streaming.** The name band appears at once; the numbers stream in when the platforms answer.
   Each person's numbers are kept for 5 minutes. All the site's server requests share one rate limit at the backend (30 a minute),
   so asking once per person per 5 minutes keeps a busy page from using it up. The backend still caches each platform for longer.
5. **No chart library.** recharts is removed. LeetCode difficulty is one bar per level in one colour, labelled, because
   it shows amounts, not good and bad.
6. **Every page now calls the backend through `lib/api`** (ADR 0037). `serverGet` is the server-side version. It answers
   "missing" for a 404 and null for an outage, so an outage is never shown as "not found". The bio page uses it too, and the
   lint exception list (`eslint-suppressions.json`) is gone.

## Consequences

- JavaScript on the page, measured in the same browser test against the same mock API: **495 KB before, 49 KB after.**
- A person's new contest shows up to 5 minutes later than before.
- The chart's geometry, ranks, headline and table are unit-tested. Six deliberate bugs, all caught: the goal shown out of
  reach, a rank edge off by one, 0 counted as a number, contests not sorted, the headline ignoring Codeforces, and "1 stars".
  Browser tests cover the keyboard and pointer, the roast, a real 404, both themes, axe, and no sideways scroll at 360 px.
