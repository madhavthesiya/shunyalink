# Architecture Decision Records

Short records of decisions that had real alternatives, written when the decision was made.
Each one states the context, the options considered, what was chosen and what it costs.

| ADR | Decision | Status |
|-----|----------|--------|
| [0001](0001-encrypt-link-passwords-with-aes-gcm.md) | Link passwords are encrypted with AES-256-GCM, not hashed | Accepted |
| [0002](0002-client-ip-from-rightmost-public-hop.md) | Client IP = right-most public `X-Forwarded-For` hop | Accepted |
| [0003](0003-ssrf-guard-validates-every-redirect-hop.md) | Server-side URL fetches validate every redirect hop | Accepted |
| [0004](0004-user-wide-session-revocation.md) | User-wide JWT revocation with an "issued-before" cutoff | Accepted |
| [0005](0005-failure-policy-per-dependency.md) | Fail fast on secrets, fail open on rate limiting, fail closed on revocation | Accepted |
| [0006](0006-gated-deploys-with-smoke-test-and-rollback.md) | Deploys are gated on CI, verified by a smoke test, and rolled back automatically | Accepted |
| [0007](0007-supply-chain-controls-for-the-pipeline.md) | Pin actions to SHAs, cool down new releases, gate images on fixable criticals | Accepted |
| [0008](0008-ratchet-quality-gates.md) | Quality gates are ratchets on today's baseline, not fixed targets | Accepted |
| [0009](0009-upgrade-frontend-security-dependencies.md) | Upgrade frontend dependencies to address production advisories | Accepted |
| [0010](0010-manual-deploys-use-existing-main-images.md) | Manual deployments reuse images from main history | Accepted |
| [0011](0011-preserve-unknown-analytics-countries.md) | Keep unresolved click countries unknown | Accepted |
| [0012](0012-classify-analytics-bots-by-user-agent.md) | Classify analytics bots using User-Agent markers | Accepted for Phase 3 |
| [0013](0013-local-country-lookup.md) | Resolve countries from a local DB-IP database | Accepted for Phase 3 |
| [0014](0014-transactional-analytics-rollups.md) | Apply analytics events transactionally with stable identities | Accepted for Phase 3 |
| [0015](0015-scope-visitor-pseudonyms-by-link-and-day.md) | Scope visitor pseudonyms to a link and UTC day | Accepted for Phase 3 |
| [0016](0016-transactional-daily-unique-sketches.md) | Keep daily unique-visitor sketches with transactional rollups | Accepted for Phase 3 |
| [0017](0017-bound-analytics-labels.md) | Bound analytics labels before queueing events | Accepted for Phase 3 |
| [0018](0018-phishing-check-outside-the-transaction.md) | Run the phishing check before the transaction, and fail open visibly | Accepted |
| [0019](0019-request-ids-and-structured-logs.md) | Request IDs, JSON logs in production, and what is never logged | Accepted |
| [0020](0020-redirect-cache-ownership-negative-caching-jitter.md) | One owner for the redirect cache, negative caching and jittered expiry | Accepted |
| [0021](0021-virtual-threads-bulkheads-and-portfolio-deadlines.md) | Virtual threads for waiting, separate pools for background work, deadlines for the portfolio | Accepted |
| [0022](0022-platform-failures-are-thrown-not-cached.md) | Platform failures are thrown, never returned, so they are never cached | Accepted |
| [0023](0023-timeouts-and-circuit-breakers-per-upstream.md) | A timeout and a circuit breaker per external service, and no retries | Accepted |
| [0024](0024-safe-browsing-before-the-ai-check.md) | Google Safe Browsing first, the AI check second | Accepted |
| [0025](0025-shared-anonymous-links-under-concurrency.md) | Let the database decide which identical link wins, then return the winner | Accepted |
| [0026](0026-problem-details-and-validation-at-the-edge.md) | Problem Details for errors (without breaking clients), and validation at the edge | Accepted |
| [0027](0027-instants-in-code-utc-in-storage-schema-later.md) | Instants in the code and the API now; column types later, in a rollback-safe way | Accepted |
| [0028](0028-spring-boot-4-upgrade-proven-by-tests.md) | Spring Boot 4.1 as a version bump on its own, proven by the tests rather than by the compiler | Accepted |
| [0029](0029-public-responses-are-allowlists.md) | Public responses are allowlists (a protected link's destination leaked through the public profile) | Accepted |
| [0030](0030-links-work-at-once-ai-check-after-creation.md) | A link works at once; the AI check runs after it exists, and can block it | Accepted |
| [0031](0031-linkguard-in-the-monolith-with-a-postgres-job-queue.md) | LinkGuard lives in the monolith, and its work runs on a PostgreSQL job queue | Accepted |
| [0032](0032-connect-only-to-the-address-the-guard-checked.md) | Connect only to the address the SSRF guard checked (DNS rebinding closed) | Accepted |
| [0033](0033-security-state-separate-from-lifecycle-status.md) | A link's security state is separate from its lifecycle status; a block is mirrored for rollback | Accepted |
| [0034](0034-unguessable-short-codes-keyed-feistel.md) | Automatic short codes are a keyed permutation of the id | Accepted |
| [0035](0035-policy-v1-deterministic-rules-ai-advisory.md) | Policy v1: deterministic first-match rules decide, and the AI is advisory | Accepted |
| [0036](0036-design-tokens-on-tailwind-and-radix.md) | One design language through tokens, with old pages restyled by a bridge | Accepted |
| [0037](0037-one-api-client-with-types-from-the-backend.md) | One way to call the backend, with types generated from it | Accepted |
| [0038](0038-one-visitor-gate-and-a-cache-that-is-rechecked.md) | One gate for visitors, and a redirect cache that's re-checked every minute | Accepted |
| [0039](0039-the-home-page-shows-the-real-dashboard.md) | The home page shows the real dashboard, in a new look | Accepted |
| [0040](0040-undo-a-delete-by-waiting.md) | Undo a delete by waiting, and TanStack Query for the dashboard | Accepted |
| [0041](0041-owners-see-reasons-not-evidence.md) | Owners see why a link was blocked, not the evidence behind it | Accepted |
| [0042](0042-every-link-has-a-due-time.md) | Every link has a due time, and a block carries its own notice | Accepted |
| [0043](0043-follow-where-a-page-sends-visitors.md) | Follow where a link's page sends its visitors, without opening it | Accepted |
| [0044](0044-measured-speed-and-touch-targets.md) | Touch targets for thumbs, and speed changes only when measured | Accepted |
| [0045](0045-render-free-with-ghcr.md) | The backend moves to Render's free plan, with images on GHCR | Accepted (amended: public image) |
| [0046](0046-coding-profile-as-a-climb.md) | The coding profile is drawn as a climb, rendered on the server | Layout superseded by 0052 |
| [0047](0047-public-bio-links-show-site-and-check.md) | A public bio link shows the site it goes to, and when it was last checked | Accepted |
| [0048](0048-dashboard-summary-in-words.md) | The dashboard says how every link stands, in words, counted by the database | Accepted |
| [0049](0049-visitor-reports-ask-for-a-check.md) | A visitor's report asks for a check; it never blocks a link | Accepted |
| [0050](0050-operator-review.md) | A person decides what the checks couldn't settle, and a person's allow is remembered | Accepted |
| [0051](0051-lost-keys-start-fresh.md) | The production keys were lost with the Azure app; start with new ones, and drop the legacy cipher | Accepted |
| [0052](0052-coding-profile-as-a-portfolio.md) | The coding profile is laid out like the coding portfolios people know | Accepted |
| [0053](0053-emails-in-html-with-a-text-copy.md) | Emails are HTML in the site's colours, with a plain-text copy, built in Java | Accepted |
| [0054](0054-session-in-httponly-cookies.md) | The session lives in HttpOnly cookies, with a rotating refresh token and a CSRF header | Accepted |
| [0055](0055-database-outage-liveness-and-503.md) | During a database outage, Render checks liveness, cached links stop asking, and the rest answers 503 | Accepted |
| [0056](0056-email-through-an-http-api.md) | Email can go out through Resend's HTTP API, because Render's free plan says it blocks SMTP | Accepted |
| [0057](0057-codechef-without-a-headless-browser.md) | CodeChef stats come from its profile page over plain HTTP, built to survive a block | Accepted |
| [0058](0058-evaluate-on-uncommitted-feeds-against-a-fixed-gate.md) | LinkGuard is evaluated on feed data that stays out of git, against a decision rule fixed in advance | Accepted |
| [0059](0059-usage-numbers-are-totals-read-on-demand.md) | Usage numbers are totals read on demand, without the owner, for the operator only | Accepted |
| [0060](0060-ask-the-ai-only-about-ambiguous-links.md) | The AI is asked only about links with a URL-shape signal | Accepted; `ai.mode` superseded by 0061 |
| [0061](0061-ai-off-and-a-flag-only-holds-for-review.md) | The AI is off, and when it comes back its flag only holds a link for review | Accepted |
| [0062](0062-a-pool-sized-for-one-instance.md) | A database pool sized for one instance (4), and logs that say what they saw | Accepted |
| [0063](0063-click-chart-for-a-few-busy-days.md) | A click chart that reads right when the clicks came on only a few days | Accepted |
| [0064](0064-jjwt-jwe-decompression-not-reachable.md) | jjwt's unbounded JWE decompression (CVE-2026-142242) can't be reached here; a test keeps it that way | Accepted |

Format: *Context → Options → Decision → Consequences*. A superseded decision stays in place with
its status changed, so the history of *why* is never lost.
