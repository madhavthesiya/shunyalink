<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-dark.svg">
    <img alt="ShunyaLink" src="docs/assets/logo-light.svg" height="56">
  </picture>
</p>

<p align="center">
  <strong>Short links that are still checked after you share them.</strong><br>
  A link shortener with bio pages and coding profiles, built around LinkGuard: every link is checked<br>
  before it works and again every 6 hours, and every number here links to how it was measured.
</p>

<p align="center">
  <a href="https://github.com/madhavthesiya/shunyalink/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/madhavthesiya/shunyalink/actions/workflows/ci.yml/badge.svg"></a>
  <a href="https://github.com/madhavthesiya/shunyalink/actions/workflows/codeql.yml"><img alt="CodeQL" src="https://github.com/madhavthesiya/shunyalink/actions/workflows/codeql.yml/badge.svg"></a>
  <a href="https://shunyalink.madhavv.me"><img alt="Live: shunyalink.madhavv.me" src="https://img.shields.io/badge/live-shunyalink.madhavv.me-0d3b2e"></a>
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> &nbsp;·&nbsp;
  <a href="#results">Results</a> &nbsp;·&nbsp;
  <a href="#how-it-works">How it works</a> &nbsp;·&nbsp;
  <a href="#whats-guaranteed">Guarantees</a> &nbsp;·&nbsp;
  <a href="#documentation">Documentation</a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/stats-dark.svg">
    <img alt="1,686 redirects per second with a warm cache, p95 53.7 ms, on 3 replicas on one laptop. ±1%: what LinkGuard changed in warm redirects, measured with both builds run in both orders. 0 serious accessibility issues on 20 pages, checked in every CI run. 55 KB of the coding-profile page's own JavaScript, against 495 KB when it drew charts with a library." src="docs/assets/stats-light.svg" width="100%">
  </picture>
</p>

A page that was safe when you shortened it can change hands, be broken into, or start sending visitors somewhere else.
ShunyaLink keeps asking. It checks every address before a link to it exists, queues a fuller check that survives restarts,
re-checks every link every 6 hours along with the page it lands on, and makes one decision for every way a visitor can reach
a destination. Around that: bio pages, a coding-profile page for competitive programmers, click insights, QR codes,
password-protected and expiring links.

> [!IMPORTANT]
> **It runs on free plans, and LinkGuard is in observe mode.** The API sleeps after 15 minutes without traffic and takes
> about 3.5 minutes to start ([measured](docs/adr/0045-render-free-with-ghcr.md)), so the first click after a quiet spell
> is slow. Blocked links stop visitors today; links still being checked, or that couldn't be checked, are counted rather than
> stopped until enforcement is switched on ([ADR 0038](docs/adr/0038-one-visitor-gate-and-a-cache-that-is-rechecked.md)).

## Inside

<table>
  <tr>
    <td width="50%" valign="top">
      <b>A job queue in PostgreSQL, not in memory</b><br>
      Scans are rows, claimed with <code>FOR UPDATE SKIP LOCKED</code> and leased. Between claim and publish no transaction or connection is held, because the pool has two. A lease token, the destination's version and a lock on the link fence every publish: a scan can run twice, but only one result lands. <a href="docs/adr/0031-linkguard-in-the-monolith-with-a-postgres-job-queue.md">ADR 0031</a>
    </td>
    <td width="50%" valign="top">
      <b>Rules decide, and say why</b><br>
      Policy v1 is six ordered rules in a pure function. Every verdict names the rule that matched and cites its evidence. An outage never makes a link "allowed", and a scan never lifts a block; only a person does. <a href="docs/adr/0035-policy-v1-deterministic-rules-ai-advisory.md">ADR 0035</a>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <b>Checked again, where it really leads</b><br>
      Each link has its own due time, so a server that slept catches up. Every 6 hours (±10%) it goes back to Safe Browsing in batches of 250, with the page the link lands on, found by HEAD requests (at most 6 hops in 10 s). A new landing site gets a full check. <a href="docs/adr/0042-every-link-has-a-due-time.md">ADR 0042</a>, <a href="docs/adr/0043-follow-where-a-page-sends-visitors.md">0043</a>
    </td>
    <td valign="top">
      <b>One gate for every way in</b><br>
      Redirects, cached or not, link previews for WhatsApp and Slack, the password page and bio pages all ask the same <code>VisitorGate</code>. The right password doesn't open a blocked link. In observe mode it counts what enforcement would have stopped. <a href="docs/adr/0038-one-visitor-gate-and-a-cache-that-is-rechecked.md">ADR 0038</a>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <b>A cache that can't hide a block</b><br>
      A cached redirect is trusted for 60 s after PostgreSQL was read; then one request refreshes it while the rest keep using it. Missing links are remembered for 60 s, and entries expire at 24 h ± 30 min so they don't all go at once. Redis sits behind a circuit breaker: if it fails, redirects read PostgreSQL. <a href="backend/src/main/java/com/shunyalink/cache/RedirectCache.java">Code</a>
    </td>
    <td valign="top">
      <b>Fetching people's URLs without SSRF</b><br>
      Only http(s) on ports 80 and 443, to hosts whose every address is public, each redirect checked again. The HTTP client resolves names only through the guard, so DNS rebinding can't swap in an internal address between the check and the connection. <a href="docs/adr/0032-connect-only-to-the-address-the-guard-checked.md">ADR 0032</a>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <b>Short codes that can't be counted</b><br>
      Automatic codes are a keyed 4-round Feistel permutation of the row id: 7 characters, never a collision, never a retry, and they reveal neither the order links were made in nor how many exist. <a href="docs/adr/0034-unguessable-short-codes-keyed-feistel.md">ADR 0034</a>
    </td>
    <td valign="top">
      <b>Deploys that prove themselves</b><br>
      CI publishes a non-root image that Trivy has scanned. The deploy waits until the API reports the new commit, checks health and a real redirect, and rolls back on its own if any of that fails. Tests run the previous release's own SQL against the new schema, so a rollback still blocks what was blocked. <a href="docs/adr/0045-render-free-with-ghcr.md">ADR 0045</a>
    </td>
  </tr>
</table>

> [!TIP]
> **If you read one page:** [ADR 0031](docs/adr/0031-linkguard-in-the-monolith-with-a-postgres-job-queue.md), on why the scan queue is a PostgreSQL
> table and how three fences keep two workers from publishing the same check twice.

## What it looks like

<table>
  <tr>
    <td width="50%" valign="top"><img alt="The home page: the headline 'Every link you share, under control', a field to paste a long link with a Shorten button, and four things every link gets: a short address, a QR code, a safety check, and an optional end date and password." src="docs/screenshots/home.jpg"></td>
    <td width="50%" valign="top"><img alt="The dashboard: five links with when each was made, its clicks and its safety; one is marked Blocked, and a banner says four links are fine and one is blocked. Beside the list, the open link shows 'No issues, checked 3 minutes ago', its short address with a Copy button, and a chart of its clicks." src="docs/screenshots/dashboard.jpg"></td>
  </tr>
  <tr>
    <td valign="top"><img alt="The page a visitor sees instead of a blocked link: 'This link is blocked', on orange, explaining that the destination was flagged and isn't shown so nobody opens it by accident." src="docs/screenshots/blocked.jpg"></td>
    <td valign="top" align="center"><img alt="A bio page on a phone, in dark mode: a name, a short bio and three links, each with its site and 'Checked 3 minutes ago'; below, a note that a link that turns dangerous disappears from the page." src="docs/screenshots/bio-mobile.jpg" width="240"></td>
  </tr>
</table>

<sub>A local copy with a seeded demo account, so the short addresses start with <code>127.0.0.1</code>.</sub>

## Quick start

With Docker and OpenSSL:

```bash
git clone https://github.com/madhavthesiya/shunyalink.git && cd shunyalink
cp .env.example .env
```

In `.env`, set four values and leave the API keys empty:

| Setting | Value |
|---|---|
| `DB_PASSWORD` | anything |
| `JWT_SECRET` | `openssl rand -hex 32` |
| `LINK_PASSWORD_KEY` | `openssl rand -base64 32` |
| `SHORTCODE_SECRET` | `openssl rand -hex 32` |

```bash
docker compose up --build        # PostgreSQL, Redis, 3 API replicas behind nginx, the scraper, the site
```

The site is on http://localhost:3000 and the API on http://localhost, with its OpenAPI docs at
http://localhost/swagger-ui/index.html. Without keys, nothing calls an outside service, and each check says so:
`SAFE_BROWSING_DISABLED`, `AI_UNAVAILABLE`.

<details>
<summary><b>Tests</b></summary>
<br>

```bash
cd backend && ./mvnw verify      # 557 tests; the integration tests start PostgreSQL 16 and Redis in Docker
cd frontend && npm ci
npm run typecheck && npm run lint && npm test       # 64 unit tests
npx playwright install chromium && npm run test:e2e # 108 browser tests, against a mock API
```

CI runs all of these on every pull request, plus `actionlint`, a dependency review, CodeQL, the deploy scripts' own tests,
and an image scan that first proves it rejects a known-vulnerable image.

</details>

## Results

### Redirects

LinkGuard added a security state to every cached link, a freshness check on every cached entry and one decision on every
visit. Measured against the release before it, that costs nothing measurable:

| Medians of 3 runs | Before LinkGuard (`576cfcc`) | Now (`543a631`) | Change |
|---|---:|---:|---:|
| Warm cache, requests/s | 1,704 | 1,686 | −1.1% |
| Warm cache, p95 | 53.1 ms | 53.7 ms | +1.1% |
| Cold cache, requests/s | 1,346 | 1,413 | +5.0% |
| Cold cache, p95 | 69.2 ms | 69.3 ms | +0.1% |

No request failed in any of the 24 runs.

**How it was measured.** k6 with 50 virtual users and no think time against 3 replicas behind nginx, with PostgreSQL and
Redis, all in Docker on one laptop; 60 s per run. Warm: 20 links that stay cached. Cold: 2,000 links after Redis is emptied.
Both builds ran back to back, in both orders. [Script](loadtest/baseline/run.sh) &nbsp;·&nbsp;
[raw results](loadtest/results/matched-2026-12-08/README.md)

**Where it doesn't win.** Every run of both builds has a request that took 2.3–3.3 s, not yet explained. The first round
showed main 34% slower; it ran first, sped up from run to run, and matched when run second, so it is reported, not used.

**Limits of these numbers.** One machine runs the load and the servers, so they compare builds, not capacity. The same
build's warm median was 1,127 requests/s on 2 Dec and 1,458 and 1,704 on 8 Dec. Production is one small instance on a free
plan, in Singapore, and slower.

### The web app

Measured with [`tools/ui-audit`](tools/ui-audit/capture.mjs) on 14 pages, at 360 px and 1280 px, in light and dark.

| | Before the redesign | After |
|---|---:|---:|
| Critical and serious accessibility issues (axe) | 10 and 22 | **0 and 0** |
| Moderate accessibility issues | 128 | **0** |
| Pages that scroll sideways at 360 px | 2 | **0** |
| Lighthouse accessibility, home and bio page | 95, 100 | **97, 100** |
| JavaScript, all pages together | 1,710 KB | **1,476 KB** |
| The coding-profile page's own JavaScript, beyond what every page loads | 495 KB | **55 KB** |

Since then, every pull request runs axe on 20 pages in both themes and fails on any serious or critical issue.

**Where it doesn't win.** Lighthouse mobile performance is 58 on the home page and 60 on the bio page, against a target of 90.
Five runs of the same page here scored 49 to 78, and an almost empty page scores the same, so the machine and the framework set
most of it. [What was tried](docs/ui/report.md#why-performance-misses-90-and-what-was-tried)

## How it works

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/flow-dark.svg">
  <img alt="Three columns. When a link is made: Safe Browsing and URL-shape checks; a URL on Google's list is never created; otherwise the link and its first check are saved in one transaction. In the background: a scan queue in PostgreSQL (claim, work, publish, fenced by a lease token and the destination version) gathers evidence (Safe Browsing on the address and the page it lands on, shape signals, the AI's opinion), and policy v1 decides; every 6 hours the link is checked again, and a block emails its owner. When someone opens it: a Redis entry or PostgreSQL, then VisitorGate, then either a 302 to the destination or a page that says why not." src="docs/assets/flow-light.svg" width="100%">
</picture>

A link carries two things: whether it is live, and what LinkGuard last concluded about where it leads, one of six
[security states](docs/adr/0033-security-state-separate-from-lifecycle-status.md). A link that would start blocked is never made. Any other link starts
with what can be known in under a second (Google Safe Browsing, and signals in the address itself, such as `paypa1.com` or a
Cyrillic `а` in a Latin name) and gets a queued check that adds the landing page and the AI's opinion.

Redirects never wait for any of this. They read a Redis hash of what a redirect needs, including the security state, and the
state is written by the check, not by the redirect. Blocked links are also stored with the older `FLAGGED` status, so the
previous release, if it is ever rolled back to, still blocks them.

Spring Boot 4.1 on Java 21 with virtual threads; Next.js 16 and React 19; PostgreSQL 16 with 25 Flyway migrations; Redis 7.
In production: the API on Render's free plan from an image on GHCR, the site on Vercel, the database on Supabase.

[Threat model](docs/linkguard/threat-model.md) &nbsp;·&nbsp; [All 53 decisions](docs/adr/README.md)

## What's guaranteed

| When | What happens |
|---|---|
| A URL is on Google's lists | it never becomes a link |
| Safe Browsing can't be asked | the link starts as *couldn't check*, never as allowed; its check is retried 3 times with growing waits, then again every 15 minutes |
| A worker dies in the middle of a check | its 2-minute lease runs out and another replica takes the job; the first worker's late result is refused |
| A link's destination changes during a check | that check's result is thrown away |
| A check finds nothing wrong with a blocked link | the result is kept, the block stays; only an operator can lift it |
| A link is blocked, and the message dropping its cache entry is lost | the entry is trusted for at most 60 s more, so the block applies within about a minute; it is never instant |
| Redis is down | redirects read PostgreSQL; rate limits let requests through, and the log says when that starts and stops |
| PostgreSQL is down | links in the cache keep redirecting with their last known answer, for up to 24 hours |
| Someone has the right password to a blocked link | it stays blocked |
| An AI provider is down | the verdict is made from the other evidence, and records that the AI wasn't available |
| A link points at an internal address, on any hop | nothing is fetched from it |
| A deploy doesn't serve the new commit, isn't healthy, or can't redirect | the previous deploy is restored |

**What it doesn't do yet.**
- The sign-in token lives in `localStorage`. Moving it to an httpOnly cookie, with CSRF protection, is planned.
- The AI check hasn't been evaluated against labelled data. Until it is, a model's flag alone can't block a link once
  enforcement is on; in observe mode it still blocks, as the older check did.
- A durable click pipeline (Redis Streams, a consumer group, dead letters, HyperLogLog unique visitors) is built and tested but
  switched off. Clicks are counted in Redis and written to PostgreSQL every 30 s.
- No custom domains and no teams.

## How it grew

| When | What changed |
|---|---|
| Mar 2026 | First version, built in a month: shortener and accounts on Azure, and a local cluster of 3 replicas behind nginx. Caching each redirect as a Redis hash took local p95 from 90 to 35 ms ([k6, then](docs/k6-local-benchmark%20v2.png)) |
| Apr–Jul | Bio pages, the coding-profile page, AI link titles |
| Nov 2026 | Hardening: circuit breakers, the SSRF guard, timeouts on every call, a deploy that checks itself and rolls back, Spring Boot 4. On Nov 18 a cache warm-up at startup took production down for 22 minutes; it now runs after the app is up |
| Dec 1–7 | LinkGuard: the scan queue, policy v1, the visitor gate, re-checks, reports and review. The API moved from Azure to Render's free plan, and two keys were lost with the deleted Azure app ([what that cost](docs/adr/0051-lost-keys-start-fresh.md)) |
| Dec 3–8 | A new design, an accessibility pass, the dashboard and the coding profile rebuilt |

## Documentation

| Page | Read it for |
|---|---|
| [Decisions](docs/adr/README.md) | 53 records: what was chosen, what else was considered, and why |
| [Threat model](docs/linkguard/threat-model.md) | What LinkGuard defends against, and what it doesn't |
| [Load tests](loadtest/README.md) | The k6 scripts and the reproducible baseline |
| [UI report](docs/ui/report.md) | Accessibility and page weight, before and after the redesign |
| [Design system](docs/ui/design-system.md) | The colours, type and components |
| [Running on Render](docs/operations/render.md) | Deploying, settings, rolling back |
| [Reviewing links](docs/operations/review.md) | The operator's queue: reports, held links, decisions |
| [Demo](docs/demo.md) | A 90-second walk through LinkGuard |

<br>

<p align="center">
  <sub>Shunya (शून्य) is Sanskrit and Hindi for zero.<br>
  Made by <a href="https://www.linkedin.com/in/madhavthesiya/">Madhav Thesiya</a></sub>
</p>
