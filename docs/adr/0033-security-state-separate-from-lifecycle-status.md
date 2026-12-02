# ADR 0033: A link's security state is separate from its lifecycle status, and a block is mirrored for rollback

- **Status:** Accepted (3 Dec 2026; LinkGuard plan PR 2).
- **Code:**
  - `V20__link_security_state.sql`, `safety/SecurityState`;
  - `UrlEntity` (security fields), `UrlRepository.block`, `safety/LinkSafetyReview.flag`;
  - `UrlStatsResponse.securityState`;
  - tests: `LinkSecurityMigrationTest` and `LinkSafetyIntegrationTest`.

## Context

Since 3.4c (ADR 0030), one column, `urls.status`, held both what a link *is* (`ACTIVE`) and what the safety checks
*concluded* (`FLAGGED`). LinkGuard needs more conclusions than that:
- not assessed yet;
- being checked;
- allowed until a date;
- ambiguous;
- blocked;
- checks failed.

Lifecycle states are coming too, such as a paused link (old 3.11). Putting both into one column gives combinations
nobody can read, like "paused but also flagged".

There is also a hard constraint. Until go-live has been stable, the rollback target is `576cfcc`, and that build only
knows `status IN (ACTIVE, FLAGGED)`. It must start on the new schema, and **a rollback must never unblock a link
already known to be bad** (plan §3.6).

## Options

| Option | For | Against |
|---|---|---|
| Add the new values to `status` | One column | `576cfcc` can't load rows with values it doesn't know, so it breaks rollback. Mixes two concepts |
| A separate table of verdicts only | No change to `urls` | Every redirect needs a join or a second lookup; the cache loses its single source |
| **New columns on `urls`: `security_state`, `security_version`, `destination_version` and the scan times, with BLOCKED mirrored into `status = FLAGGED`** | One row is the truth for the redirect; `576cfcc` ignores the new columns and still sees blocks through `status` | The mirror is duplication, so it must be enforced |

## Decision

1. **`security_state` holds six values,** with a CHECK constraint: LEGACY, PENDING, ALLOWED, REVIEW, BLOCKED, UNKNOWN.
   - Every existing and new link is `LEGACY` ("not yet assessed by LinkGuard's policy") until the creation path changes
     (plan PR 5).
   - Links already `FLAGGED` were backfilled to `BLOCKED` at version 1.
2. **The mirror is enforced by the database,** with the one-way check `urls_blocked_is_flagged`: `BLOCKED` ⇒ `FLAGGED`.
   It's one-way on purpose. `576cfcc` flags by setting `status` alone, and that statement must keep working after a
   rollback. A test runs that exact SQL on the new schema.
3. **One statement blocks:** `UrlRepository.block` sets `BLOCKED`, sets `FLAGGED`, and increments `security_version`,
   all in one UPDATE.
   - A repeated verdict is a no-op.
   - A link that `576cfcc` flagged by status alone is brought up to `BLOCKED` by the next verdict.
4. **Behaviour is unchanged in this PR.** AI flags still block, exactly as since 3.4c. The plan's rule that "a model
   alone only raises REVIEW" takes effect when REVIEW is actually enforced on the redirect path (PR 5/6). Switching
   earlier would quietly stop blocking links the AI flags.
5. **New timestamps are `timestamptz`,** mapped explicitly (`@JdbcTypeCode(SqlTypes.TIMESTAMP_UTC)`), because Instants
   default to plain `timestamp` in this codebase (ADR 0027). Hibernate schema validation passes against the migrated
   database.
6. **The owner sees `securityState`** next to `status`, an additive change. The public profile is unchanged: it's an
   allowlist (ADR 0029).

## Consequences

- (+) Lifecycle and security can evolve independently: pause later, REVIEW and UNKNOWN in PR 6.
- (+) **A rollback can't unblock a known-bad link.** The database refuses `BLOCKED` without `FLAGGED`, and `576cfcc`
  reads `FLAGGED`.
- (+) `security_version` exists from day one, ready for version-fenced cache writes (PR 6).
- (−) Under a rollback, REVIEW, PENDING and UNKNOWN links redirect, because `576cfcc` doesn't know them (plan §3.6,
  point 4). That's documented, not hidden.
- (−) The mirror is duplication. A contract migration can drop it once go-live has been stable and `576cfcc` is no
  longer a rollback target.
- **Migration safety:** V20 only adds columns with constant defaults, which PostgreSQL 11+ adds without rewriting the
  table. The production-schema rehearsal comes with PR 2c.
