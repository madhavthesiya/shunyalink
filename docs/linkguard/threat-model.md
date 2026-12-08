# LinkGuard threat model

**Written:** 2 Dec 2026, against `1d6dc30`. It covers threats that exist **today** and threats **LinkGuard adds**.
Each one names its mitigation and the plan PR that delivers it. The paths and clients it refers to are listed in
[baseline.md](baseline.md).

## Assets

| Asset | Why it matters |
|---|---|
| Visitors' safety | A short link hides where it goes. Sending someone to phishing or malware is the harm this product exists to prevent |
| Owners' destinations | A password-protected or unlisted link's destination is private to its owner |
| The verdict (security state) | If an attacker can make a bad link "allowed", or a good link "blocked", the product fails either way |
| Internal network | The backend makes outbound requests to user-supplied URLs |
| Secrets and quotas | AI and Safe Browsing keys; free-tier request quotas |
| Availability of redirects | A shortener that doesn't redirect is broken |

## Trust boundaries

1. **Visitor → redirect:** anonymous and high-volume. The User-Agent is attacker-controlled, so a "bot" can be anyone.
2. **Owner → API:** authenticated, but an owner can be an attacker creating links on purpose.
3. **Backend → destination websites:** fully attacker-controlled. Content, DNS, redirects and timing can all be hostile.
4. **Backend → AI providers:** a third party sees whatever we send. The model's output is untrusted text.
5. **Backend ↔ Redis and PostgreSQL:** trusted, but they can be slow, empty or behind each other (the cache lags the
   database).

## Threats

| # | Threat | Today | Mitigation | Plan PR |
|---|---|---|---|---|
| T1 | **Bait and switch:** a URL is clean at creation and turns malicious later | Mostly covered: every 6 hours Google is asked about the address and where its page redirects; a new site gets a full check; the owner is emailed (ADR 0042, 0043). Script redirects and cloaking are not seen | Following script redirects | 3, 9 |
| T2 | **Known-bad link created** | Mitigated: Safe Browsing runs before the insert; **since PR 5** URL-shape signals (brand lookalikes, IP hosts, the `@` trick, mixed scripts) hold a new link for review at creation (ADR 0035) | Kept; policy v1 adds URL-shape signals | 5 |
| T3 | **A stale cache entry serves a blocked link** (a fill races the block, or an eviction is lost) | **Mitigated** by PR 6: a cached copy is re-checked after a minute, so a lost eviction can't last longer (ADR 0038) | Version-fenced cache writes (Lua compare-and-set), an allow lease, and the outbox writing the new state | 6 |
| T4 | **A side path leaks the destination**: previews, password unlock, profile, email, QR | **Mitigated** by PR 6: one gate decides for every path, tested under every state (`EnforcementIntegrationTest`) | A parity suite over every path × every new state | 6 |
| T5 | **SSRF through DNS rebinding:** the check sees a public IP, the connection reaches an internal one | **Closed** by PR 1 (ADR 0032) | Connect only to the validated address (HttpClient 5 `DnsResolver`); TLS still verifies the hostname | 1 ✅ |
| T6 | **SSRF through redirects or address tricks** (decimal or IPv6-mapped forms, `localhost` aliases) | Mitigated: every hop is checked (ADR 0003) | Asserted at the connection in PR 1's tests | 1 |
| T7 | **Prompt injection:** page text tells the model "this is safe" | Present but low impact: page text reaches `processMetadata` (title and category only) | The model can't write state, choose targets or change policy; schema and evidence validation; the AI alone can only raise `REVIEW`, never `ALLOWED` over evidence | 8 |
| T8 | **Secrets in URLs sent to third parties** (tokens in query strings) | **Not exposed while the AI check is off** (ADR 0061): no URL goes to a model; link titles send only the page's title and description. **Open again if it is switched on:** the full URL goes to the AI | Strip the query, fragment and userinfo; never send token-like URLs; mark the scan incomplete instead | 8 |
| T9 | **Quota exhaustion:** a mass import or re-check abuse burns the AI and Safe Browsing quotas | Partly covered: import 5/h, owners' re-checks 5 a day per link and 20 per account; the AI check is off (ADR 0061), and `AMBIGUOUS` asks it only about links with a URL-shape signal (ADR 0060) | Budgets in code, per-owner re-check quotas, the AI only on ambiguous links | 4, 7, 8 |
| T10 | **False positives:** a good link blocked by a model's mistake | **Mitigated:** every verdict names its rule and evidence (PR 5, ADR 0035), and an AI flag only holds a link for review, never blocks it (ADR 0061, `anAiFlagOnlyHoldsTheLinkForReview_aModelAloneNeverBlocks`); the AI check itself is off. Rules can still be wrong: 0 false alarms on the evaluation's 364 held-out safe links, but 2 of 30 on its hand-written tricky ones | A model alone raises `REVIEW`, not `BLOCKED`; manual review and reports; owners see the reason | 2, 5, 10 |
| T11 | **Lost work:** a restart drops queued reviews | **Mitigated** by PR 4: a new link's AI check is a job committed in the link's own transaction, so a restart can't lose it (`aNewLinksFirstCheck_isCommittedWithTheLink…`, red on the old code) | A durable PostgreSQL queue with leases | 3, 4 |
| T12 | **Conflicting verdicts:** two workers, or a slow worker after the link changed | **Mitigated for queue jobs** by PR 3: a stale lease token, a changed destination or an expired link stops the publication (ADR 0031; `ScanQueueIntegrationTest`, every fence mutation-checked) | Lease tokens, a destination-version fence, compare-and-set on `security_version` | 3 |
| T13 | **Enumeration:** sequential short codes let anyone list every link and its destination | **Mitigated** by PR 2b for new links (ADR 0034); old codes stay as created | Keyed Feistel codes for new links | 2b |
| T14 | **Report abuse:** reports used to take down a rival's link | Not applicable yet | A report triggers a priority scan and never blocks on its own; rate-limited | 10 |
| T15 | **Rollback unblocks a known-bad link** | **Mitigated** by PR 2: the database refuses BLOCKED without FLAGGED (ADR 0033) | Additive migrations; `BLOCKED` is mirrored into `status = FLAGGED`, which `576cfcc` honours | 2 |
| T16 | **Session theft by XSS** (the token sits in `localStorage`) | **Mitigated** by PR 7b (ADR 0054): the session is in HttpOnly cookies, the site keeps nothing a script can read and wipes old copies; a browser test proves no script can read the login | HttpOnly cookies, a rotating refresh token, a CSRF header | 7b |
| T17 | **Redirect availability under scanning load** | Not applicable yet | Scans never run on the redirect path; bounded worker concurrency; no connection held during provider calls; measured in k6 | 3, 12 |

## Out of scope

- Hosting-provider compromise, and Supabase, Upstash or Vercel account takeover.
- Denial of service beyond rate limits. There's no WAF on the free tiers.
- Active page fetching for scans in production. It stays off on the hosted backend, because egress can't be isolated
  there (plan §3.7). It runs only in local and demo environments.
