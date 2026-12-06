# ADR 0048: The dashboard says how every link stands, in words, counted by the database

- **Status:** Accepted (6 Dec 2026).
- **Code:** `url/LinkSummary.java`, `UrlRepository.countByState`, `GET /api/v1/url/my-links/summary`;
  `frontend/components/links/link-summary.tsx`, `summaryInWords`, `worstState` and `summarize` in `frontend/lib/links.ts`.
- **Design:** the "chain status bar" of the dashboard concept the owner approved on 6 Dec.

## Context

LinkGuard checks every link again every six hours, but the dashboard showed this in only two places. A red strip
appeared when something was blocked ("1 link is blocked"), and each row had a chip. An owner couldn't answer the basic
question, "are my links all right?", without reading every row on every page.

The strip got its number by asking for a page of blocked links and reading `totalElements`. Counting the other states
the same way would take one request per state. Counting the rows on screen would be wrong as soon as there are more
than 20 links (one page).

## Options

| Option | For | Against |
|---|---|---|
| Count the links on the current page | No backend change | Wrong past one page, and changes as you page |
| One request per state (`totalElements`) | Uses the existing API | Six requests, each a separate count, so they can disagree mid-check |
| **One grouped query: counts by status and state, plus the oldest check of the fine links** | One request, one consistent snapshot, any number of links | A new endpoint and a projection to test against a real database |

## Decision

1. **`GET /api/v1/url/my-links/summary` returns `LinkSummary`:** the owner's links counted as fine, being checked,
   unusual (review), couldn't be checked, blocked, and never checked (`LEGACY`). It also returns the oldest last check
   among the fine links. One `GROUP BY status, security_state` query; Java folds the rows.
2. **A `FLAGGED` link counts as blocked whatever its state,** exactly as the list's chips do, so the summary and the
   rows can't disagree.
3. **The dashboard says it in a sentence:** "Four links are fine, one is being checked and one is blocked." Then:
   "Every fine link was checked in the last 2 hours."
   - Counts up to nine are words. The verb agrees ("one is", "two look unusual"). One state: "Both links are fine".
   - The age is rounded **up** (2 h 5 min is "the last 3 hours"), so the claim is never younger than the truth. It is
     said only when a link is fine.
4. **The bar takes the colour and sign of the worst state** (blocked, then unusual, then checking, then not checked),
   so a glance is enough; the words carry the meaning, never the colour alone. A blocked link adds "See the blocked one".
5. **The home page's example dashboard uses the same bar,** counted in the browser by `summarize` (it has no server).

## Evidence

- `LinkSummaryTest`: each state once; the oldest check taken only from fine links; flagged means blocked; no links.
- `LinkSecurityIntegrationTest`, real PostgreSQL: four of the owner's links in four states plus another user's link.
  The counts and the oldest check are exact, and the other user's link isn't counted. Without a sign-in: 401.
- `lib/links.test.ts`: the wording (numbers, verbs, "Both", "All five"), the rounding, no claim without a fine link,
  and the colour order. A browser test reads the sentence and follows "See the blocked one" there and back.
- Mutation checks, 8 of 8 caught. Two survived the first run, and each exposed a missing test:
  - taking the newest check instead of the oldest, if fine links ever come in several rows;
  - "unusual" not outranking "being checked" for the colour.

## Consequences

- (+) The first thing on the dashboard answers "are my links all right?", for all of them, in one request.
- (+) The blocked count no longer needs its own list request.
- (−) One more request per dashboard load, refreshed every 30 s (every 5 s while a check runs) like the list.
- (−) The sentence's rules live in one function, so other languages would need their own. The site is English-only.
