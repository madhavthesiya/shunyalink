# ADR 0059: Usage numbers are totals read on demand, without the owner, for the operator only

- **Status:** Accepted (8 Dec 2026)
- **Code:** `UsageNumbers`, `UsageController` (`GET /api/v1/admin/usage`), `UsageIntegrationTest`, the dashboard's Usage page
- **Related:** [ADR 0050](0050-operator-review.md) (operators)
- **Plan:** PR 15, step 1

## Context

The first real users arrive in the coming days, invited by the owner. Claims about them ("N people signed up, M links
were checked") need numbers that can be checked, starting from a reading taken before they arrive. Production keeps the
analytics pipeline switched off, so there is no event history to count from. Visits exist only as a running total per
link (`urls.click_count`), not per day. The owner's own account holds most of today's links and visits, which would
swamp a handful of new users.

## Options

1. **An analytics product** (a hosted script or a self-hosted counter). Per-day history and charts. But it means a
   third-party script on every page, a cookie or consent question, and another service to run on a free tier.
2. **Turn the analytics pipeline back on.** Per-event history. But it is off in production on purpose, and switching it
   on for a handful of users is a bigger change than the question needs.
3. **Count what the database already holds, when asked.** Totals and "in the last 7 days" for people, links, checks and
   reports, by SQL at the moment of reading. No new storage, no tracking. Weekly visits come from comparing two
   readings, because there is no per-day visit history.

## Decision

Option 3. The numbers are aggregates only, never a person or a link. Accounts with the operator role, and their links,
checks and reports, are left out, so the numbers are other people's. The endpoint answers only an operator; to anyone
else it is a 404, as the review queue is. The page has a "Copy as text" button, so a reading can be saved in the repo
(as counts) and compared with the next.

## Consequences

- A week's visits needs two readings a week apart; a missed reading can't be rebuilt later.
- "Signed up" counts accounts, not people: one person with two emails counts twice.
- Links made without an account have no owner, so they count as other people's even when the owner made them signed out.
- Each reading runs a handful of counting queries. That is cheap at this size; if it stops being cheap, it can be cached
  for a minute.
