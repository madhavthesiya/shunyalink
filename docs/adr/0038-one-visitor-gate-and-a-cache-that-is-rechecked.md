# ADR 0038: One gate for visitors, and a redirect cache that's re-checked every minute

- **Status:** Accepted (3 Dec 2026; plan PR 6). Replaces the delayed double delete in ADR 0030 (point 5).
- **Code:** `safety/VisitorGate`, `cache/RedirectCache`, `url/RedirectController`; frontend `components/stopped-link.tsx`.
- **Tests:** `EnforcementIntegrationTest` (every path to a destination, under every security state), `VisitorGateTest`,
  `RedirectCacheIntegrationTest.aBlockWhoseCacheEvictionWasLost…` (red on the old code), `RedirectControllerTest`.

## Context

1. **Only "blocked" stopped visitors.** Links being checked, or that couldn't be checked, redirected as if they were safe.
   Each path (redirect, cached redirect, preview, password, bio page) had its own check.
2. **A block could be missed for 24 hours** (threat T3). Blocking a link drops its cached redirect. If that message was
   lost, the old copy kept sending visitors to the bad destination until it expired.

## Options for the cache

| Option | For | Against |
|---|---|---|
| The plan's design: versioned writes (a Lua script), an outbox table with a relay, and a lease | Fast and ordered | Three mechanisms. The lease alone already bounds how long a copy can be wrong |
| Expire entries after a minute | One line | Loses the cache's other job: links keep working while the database is down |
| **Re-check a copy once it's a minute old, by one request at a time** | Bounded, small, and links survive a database outage | One read per popular link per minute |

## Decision

1. **`VisitorGate` decides for every path.** Open, blocked, being checked, or check delayed; each has its own page.
2. **`app.linkguard.enforcement`** is `OBSERVE` by default: only blocked links stop visitors, and what `ENFORCE` would stop
   is counted. With `ENFORCE`, an AI flag alone holds a link for review instead of blocking it (ADR 0033).
3. **A cached copy is trusted for 60 seconds** after PostgreSQL was read. Then one request re-reads it, while the others use
   the copy. Otherwise a popular link would send all its clicks to a 2-connection pool at once, every minute.
4. **If PostgreSQL can't be asked, the last known answer is used,** for up to 24 hours.
5. The outbox isn't built. Owner notifications (plan PR 9) need one, and can add it.

## Consequences

- (+) A block takes effect at once in the normal case, and within about a minute if the eviction is lost.
- (+) A new path that forgets the gate fails the grid test.
- (−) **While the database is down,** a block whose eviction was also lost isn't seen. Both must fail together.
- (−) **`ENFORCE` must wait for two things.** Nothing re-checks an `UNKNOWN` link yet (PR 9), and an owner can't appeal a
  link held for `REVIEW` (PR 10). Turned on before that, a wrongly held link stays unreachable.
- An `ALLOWED` verdict past its 24 hours still opens, for the same reason: nothing renews it until PR 9.
- The 60 seconds is a choice, not a measurement. PR 12's load test checks its cost.
- **Rollback:** no schema change. `576cfcc` ignores the new cache fields, and this build reloads entries without them.

## Update (24 Dec 2026): a saved change drops the copy after its commit

Two gaps meant "at once in the normal case" wasn't true for everything:
- **An operator's decision never dropped the cached copy.** A blocked link could keep opening for up to a minute.
- **Edits and deletes dropped it only before their commit.** A visitor in between read the old row and cached it again, so a
  link just given a password could open without it for up to a minute.

Now the copy is dropped after the commit in each case. Edits and deletes keep the strict drop before it too: if Redis is
down, nothing is saved, and the owner sees an error instead of a "deleted" link that still opens. That costs one more Redis
command per edit or delete, and none per visit.

**Still open, and bounded by the 60 seconds:** a visitor who read the old row before the commit and stores it after the last
drop. Closing that needs versioned writes, rejected above for the same reasons.

Tests, red before the change: `LinkReviewIntegrationTest.aDecisionOnACachedLink…` and three in
`RedirectCacheIntegrationTest` (`…WhileSomeoneVisits…`).
