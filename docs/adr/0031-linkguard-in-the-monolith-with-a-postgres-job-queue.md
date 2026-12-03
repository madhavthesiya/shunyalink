# ADR 0031: LinkGuard lives in the monolith, and its work runs on a PostgreSQL job queue

- **Status:** Accepted (2 Dec 2026). The queue is built (plan PR 3, 3 Dec 2026; see "Implementation" below).
- **Code:** `com.shunyalink.safety` (new subpackages `job`, `scan`, `policy`, `ai`, `api`); the migration that adds
  `link_scan_job` and `link_scan_result` (PR 3). Settings live under `app.linkguard.*`, metrics under
  `shunyalink.linkguard.*`.
- **Evidence it rests on:** `docs/linkguard/baseline.md` and `docs/linkguard/threat-model.md`.

## Context

LinkGuard keeps checking every link's destination after creation, not just once (threat T1). That needs background
work that:
- **survives a restart.** Today's AI review runs on an in-memory pool and is lost when the process stops (gap 1, T11);
- **is safe with several workers.** Locally there are three replicas, and a slow worker must not publish a verdict
  about a destination that has since changed (T12);
- **fits the limits:** a 2-connection database pool to Sydney, and a planned free host with a tenth of a CPU
  (baseline §5);
- **adds no new service to run.** It's one developer, on free tiers.

## Options

| Option | For | Against |
|---|---|---|
| Keep Spring `@Async` (today) | Already there | Not durable: a restart loses work. No retries, no visibility |
| Kafka, or a separate worker service | The industry-standard name | No workload here needs it. It adds a service to host, secure and monitor on free tiers. The hard part (fencing results) would still be ours to write |
| Redis Streams (as the analytics pipeline does, ADR 0014) | Already used | The verdict belongs in PostgreSQL, the source of truth. A stream would need its own exactly-once bridge into the database for every result |
| A job library (JobRunr, db-scheduler, Quartz JDBC) | Durable retries, built and tested | None of them fences a result by destination version or lease token; we'd write that anyway. Plus a dependency, its tables and its threads, under a 2-connection pool |
| **A PostgreSQL table as the queue, claimed with `FOR UPDATE SKIP LOCKED`** | Durable, in the same database and transactions as the verdict; about 200 lines we fully understand; nothing new to host | We own the code, so it must be tested hard: crashes, leases, races, stale results |

## Decision

1. **A modular monolith.** LinkGuard is a package inside the existing backend, not a service.
2. **The queue is a table** (`link_scan_job`), and each job moves through **claim → work → publish**:
   - **Claim** in one short transaction: `SKIP LOCKED`, a new `lease_token`, `lease_until`, and the attempt count + 1.
   - **Work with no transaction and no connection held.** Provider calls take seconds, and the pool has 2 connections.
   - **Publish** in one short transaction, and only if:
     - the job still holds the same lease token;
     - the link still exists and hasn't expired;
     - its `destination_version` hasn't changed.

     Publishing writes one `link_scan_result` (unique per job), updates the security state with a compare-and-set on
     `security_version`, and writes outbox rows. A stale result is cancelled and counted, never applied.
3. **At-least-once execution, idempotent publication.** A provider call can repeat after a crash, and that's budgeted.
   A result is applied at most once.
4. **Failure never means "allowed".** After 3 attempts with capped, jittered backoff, a job is `FAILED`:
   - a link with no earlier verdict becomes `UNKNOWN`;
   - a blocked link stays blocked.
5. **One outstanding job per (link, destination version),** enforced by a partial unique index, so a duplicate enqueue
   is a no-op.

## Consequences

- (+) Work survives restarts, can be inspected with SQL, and the verdict commits atomically with its evidence.
- (+) Nothing new to host. That matters on free tiers, and it's the honest scale for this project.
- (−) Polling adds latency (a few seconds). An after-commit nudge starts a new link's scan at once.
- (−) We own the queue's correctness. PR 3 must prove it against real PostgreSQL:
  - two workers on one queue: no double publication;
  - a crash after claiming: the lease expires and the job is reclaimed;
  - a late worker with a stale lease token is rejected;
  - a destination change mid-scan is fenced out;
  - retries end in `FAILED`, never `ALLOWED`;
  - a duplicate enqueue is a no-op;
  - no connection is held while a slow stage runs, on a 2-connection pool.
- (−) Every claim and publish is a round trip to Sydney. The batch size and worker count start small (2) and are tuned
  from measurements.
- If a real workload ever outgrows one database table, the claim/publish contract maps onto a broker. That's a
  decision to revisit with numbers, not now.

## Implementation (PR 3, 3 Dec 2026)

**Code:** `V21__link_scan_queue.sql`; `safety/job/`: `ScanJobRepository` (enqueue, claim, publish, retryOrFail),
`ScanJobProcessor`, `ScanWorker`, `ScanStage`, `ScanVerdict`, `RetryBackoff`, `ScanQueueConfig`.
**Tests:** `ScanQueueIntegrationTest` (19, on PostgreSQL 17), `ScanQueueRulesTest`, `ScanQueueConfigTest`.

Choices made while building it:
1. **The worker is off** (`app.linkguard.worker.enabled=false`) until a real stage exists (PRs 4 and 5). Enabling it
   without a `ScanStage` bean fails startup, so a placeholder can never judge production links. The repository
   always exists, so PR 4 can enqueue inside the link-creation transaction.
2. **The database clock decides everything:** leases, due times and expiry all use `now()`, so replicas with skewed
   clocks agree. `urls.expiry_time` is a plain `timestamp` holding UTC wall time (ADR 0027), so it's compared with
   `now() AT TIME ZONE 'UTC'`. Comparing with `now()` directly shifts by the session's zone. The tests run every
   connection at UTC+14 so that mistake fails (it did, as a mutation).
3. **Lock order: link, then job.** Deleting a link locks in the same order (the row, then its cascade), so a publish
   and a delete can't deadlock. The link is locked `FOR NO KEY UPDATE`, which doesn't block enqueues (their foreign
   key takes only `KEY SHARE`).
4. **A scan never lifts a block.** On a `BLOCKED` link the result is recorded, but the state stays. Unblocking is an
   explicit operator decision (PR 10). A scan *can* move REVIEW or UNKNOWN to ALLOWED.
5. **`attempts` counts claims.** A claim beyond the limit, meaning the previous holder died on the last attempt,
   runs nothing and fails the job (`LEASE_EXPIRED`). A crash therefore can't buy a fourth provider call.
6. **`security_version` goes up on every publication,** including ALLOWED → ALLOWED with a new expiry. A spurious
   cache refresh (PR 6) is harmless; a missed one isn't.
7. **Evidence is capped at 12 KB in Java,** checked before the transaction opens. The database's 16 KB `CHECK` is
   a backstop with headroom, because PostgreSQL prints jsonb with spaces and so its text is longer than Jackson's.
8. **Failure codes, never messages,** are stored and logged. Messages can carry the URL.
9. **No in-memory backlog.** A worker claims only as many jobs as it has free slots, so a job is either a row or
   being worked on.

**Evidence the fences work:** each was removed in turn (mutation checks), and a test failed every time. The removals
were: the lease token, the destination fence, the UTC expiry comparison, `SKIP LOCKED` (both workers then scanned
the same jobs), the "failure never allows" rule, the attempt cap, the sticky block, `ON CONFLICT`, and running the
stage inside a transaction (only 2 of 4 scans could even start on a 2-connection pool).

**Not in PR 3:** outbox rows (PR 6), the after-commit nudge, and moving the existing checks onto the queue (PR 4).
**Open for PR 9:** with no earlier verdict a failed job makes the link `UNKNOWN`. That includes `LEGACY` links, so a
provider outage during scheduled re-checks of old links would mark them all. Decide there whether a scheduled scan
of a legacy link should fail softer.

## Plan PR 4 (3 Dec 2026): today's AI check moved onto the queue

- **Creation enqueues in the link's transaction.** `DbUrlService.queueFirstCheck` inserts the job before the commit,
  using `saveAndFlush`, because the job's `INSERT … SELECT` must see the new row. After the commit, the worker is
  nudged so the check starts within about a second, not at the next 5 s poll. A link that is returned again (same
  URL, same alias) isn't checked again.
- **New links start `PENDING`** (`UrlEntity.awaitFirstAssessment`); the scan moves them on.
- **`AiPhishingStage`, policy "0":** phishing → `BLOCKED`, which is what 3.4c did, so visitors see no change. Clear →
  `ALLOWED` for 24 h. No verdict → a retryable failure, ending in `UNKNOWN`. `LlmIntegrationService.phishingVerdict`
  now returns *no verdict* instead of "not phishing".
  - The `BLOCKED` from a model alone is a known, temporary exception to ADR 0033. It becomes `REVIEW` with policy v1
    (PR 5), once `REVIEW` is enforced on the redirect path (PR 6).
- **Side effects after the commit** go through `ScanPublicationListener`. `LinkSafetyReview` drops the cached
  redirect twice and counts the block. PR 6's versioned cache writes replace this.
- **The worker is on** (`app.linkguard.worker.enabled=true`). Tests keep scheduling off and run the queue themselves
  (`BaseIntegrationTest.runScanJobs`).
- **Deviation from the plan, on purpose:** the daily Safe Browsing re-check stays a batched sweep, 500 URLs per
  request, and is not turned into one job per link. A job per link would mean one Safe Browsing call per link per
  day, and the sweep isn't lost work: it runs again the next day. PR 9's due-time scheduler replaces it, batching the
  lookups.
- **CSV import** creates links through the same path, so each new link gets its job. The existing 50-row cap per
  import bounds the burst.

**Plan PR 5:**
- `AiPhishingStage` is replaced by `LinkScanPipeline` (Safe Browsing, URL shape, the AI, then policy v1; ADR 0035).
- The AI becomes advisory, so an AI outage no longer retries. A Safe Browsing outage does, and still ends `UNKNOWN`.
- New links no longer start `PENDING`. They start with policy v1's provisional verdict from the checks that run before
  creation.
