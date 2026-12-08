# LinkGuard release checks

**Checked:** 8 Dec 2026, against `3157958` (main). The checks come from the plan's release gates. Each row says what
proves it, or what is missing. "Superseded" means the check no longer applies, and says why.

**Updated:** 8 Dec 2026, with plan PR 12: checks 8 and 9 are now met.

| # | Check | Status | Evidence |
|---|---|---|---|
| 1 | All tests pass; the before and after commits are recorded | **Met** | Before: `1d6dc30`, backend unchanged since `576cfcc` ([baseline.md](baseline.md)). After: `3157958`, CI run 48027539718: 675 backend, 64 unit and 114 browser tests, all passing |
| 2 | Connection-level SSRF tests pass | **Met** | `SafeUrlFetcherTest`: DNS rebinding never connects to the internal address; it connects only to addresses the guard resolved; cloud metadata and private networks are refused before connecting; every redirect hop is checked |
| 3 | Queue recovery, idempotency and version fences hold across two workers | **Met** | `ScanQueueIntegrationTest`: two workers scan and publish each job once; a dead worker's lease expires and its late result is rejected; a stale token can't publish; a destination change, deletion or expiry mid-scan cancels or discards the result; enqueuing twice is a no-op |
| 4 | `576cfcc` boots on the final schema, and blocked stays blocked | **Superseded** | No `576cfcc` image exists (GHCR images start at PR 13b), and the keys its password links need were lost ([ADR 0051](../adr/0051-lost-keys-start-fresh.md)). Rollback now means an earlier GHCR image ([ADR 0045](../adr/0045-render-free-with-ghcr.md)), done automatically when a deploy fails its smoke test. The database still refuses `BLOCKED` without `FLAGGED` (`LinkSecurityMigrationTest`) |
| 5 | Deterministic rules own enforcement; the AI is bounded, validated, has a kill switch, and is justified by an evaluation or removed | **Partly met** | Met: ordered rules (`PolicyV1Test`); only an exact `{"phishing": boolean}` reply is used; `app.linkguard.ai.mode=OFF` decides every case without it (`LinkScanPipelineTest`); an AI outage never allows. **Missing:** no evaluation (plan PR 11), and while LinkGuard observes, an AI flag alone blocks ([ADR 0035](../adr/0035-policy-v1-deterministic-rules-ai-advisory.md), rule 5). The README says both |
| 6 | Every public path honours the security state, and the password, expiry and deletion rules | **Met** | `EnforcementIntegrationTest`: for each of the six states, the redirect (from the database and from the cache), the password page, the unlock call, the link preview and the bio page. Expiry and deletion mid-scan: check 3 |
| 7 | The cache contract is documented and measured; "instant revocation" is never claimed | **Met** | [ADR 0038](../adr/0038-one-visitor-gate-and-a-cache-that-is-rechecked.md). `RedirectCacheIntegrationTest`: a block whose cache drop was lost still applies within a minute. The README and the demo say "within about a minute, never instantly" |
| 8 | A destination that turns bad gives detection, restriction and notification, each timed | **Met** | [failures.md](failures.md): the work of each stage measured against real PostgreSQL and Redis, and the schedules added up for the worst case. Found within about 6 h 40 min; visitors stopped in the same run; owner emailed about a minute later. `LinkSafetyRecheckIntegrationTest` |
| 9 | Provider, Redis, database, worker and notification failures are tested and documented | **Met** | [failures.md](failures.md). PostgreSQL down: `DatabaseOutageIntegrationTest`, which found three gaps, fixed in PR 12 (visitors kept waiting, 500 instead of 503, and Render's health check would have restarted a server still serving cached links). Safe Browsing down: retried, never allowed. AI down: recorded, the rest decides. Redis hanging: `RedisOutageIntegrationTest`, `RateLimiterOutageIntegrationTest`, `StartupWithoutRedisIntegrationTest`. Worker death: check 3. Email failure: retried |
| 10 | The evaluation compares approaches A–D on held-out cases | **Not done** | Plan PR 11. The README makes no detection claim for the AI |
| 11 | Matched k6 runs show the performance impact honestly | **Met** | [matched-2026-12-08](../../loadtest/results/matched-2026-12-08/README.md): both builds, both orders, ±1% on warm redirects |
| 12 | The owner UI is accessible and authorized; the runbook covers false positives, a stuck queue and a stale cache | **Met** | axe on 20 pages in both themes in every PR; the review page is a 404 to anyone but an operator; others' links answer like missing ones (`LinkSecurityIntegrationTest`). Runbooks: [review.md](../operations/review.md), [linkguard.md](../operations/linkguard.md) |
| 13 | The README, demo and resume use measured results only | **Partly met** | README and [demo script](../demo.md): every number links to its measurement. Still to do: the demo video and resume bullets |
| 14 | Every revamped page meets the U9 targets, or the miss is written down | **Met** | [UI report](../ui/report.md); the local Lighthouse miss is recorded, and PageSpeed on the live home page scores 100 for performance (ADR 0044) |
| 15 | The frontend works against the release backend and `576cfcc` | **Superseded** | `576cfcc`: as check 4. Against the release backend: the frontend is typed against the checked-in API description, which `ApplicationContextWiringTest` keeps equal to the real one, and the smoke test checks the live API after every deploy |
| 16 | Stop and decide whether anything else is needed | **Open** | After the real-users phase. The default is no |

## The gaps, and where they go

- **AI justified or removed (5, 10):** plan PR 8 and PR 11, optional. Until then the README claims nothing for the AI.
  Switching enforcement on turns an AI flag into a hold for review instead of a block.
- **Demo video and resume (13):** last, by the owner.
