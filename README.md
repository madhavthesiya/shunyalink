<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/logo-dark.svg">
    <img alt="ShunyaLink" src="docs/assets/logo-light.svg" height="56">
  </picture>
</p>

<p align="center">
  <strong>Every link you share, under control.</strong><br>
  A security-first link management platform. LinkGuard keeps checking where each link leads after it is shared,<br>
  and rules that show their evidence decide who gets through. Every number below links to how it was measured.
</p>

<p align="center">
  <a href="https://github.com/madhavthesiya/shunyalink/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/madhavthesiya/shunyalink/actions/workflows/ci.yml/badge.svg"></a>
  <a href="https://github.com/madhavthesiya/shunyalink/actions/workflows/codeql.yml"><img alt="CodeQL" src="https://github.com/madhavthesiya/shunyalink/actions/workflows/codeql.yml/badge.svg"></a>
  <a href="https://shunyalink.madhavv.me"><img alt="Live: shunyalink.madhavv.me" src="https://img.shields.io/badge/live-shunyalink.madhavv.me-0d3b2e"></a>
  <a href="LICENSE"><img alt="Licence: MIT" src="https://img.shields.io/badge/licence-MIT-0d3b2e"></a>
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> &nbsp;·&nbsp;
  <a href="#results">Results</a> &nbsp;·&nbsp;
  <a href="#how-it-works">How it works</a> &nbsp;·&nbsp;
  <a href="#whats-guaranteed">Guarantees</a> &nbsp;·&nbsp;
  <a href="#documentation">Documentation</a>
</p>

<p align="center">
  <a href="https://www.youtube.com/watch?v=3wk2gObJ3wY"><img alt="A link that was fine turns dangerous: the dashboard changes from 'No issues' to 'Blocked', and the same short link, on the same poster, now opens an orange page that says 'This link is blocked'. Opens the 75-second demo video on YouTube." src="docs/demo/preview.gif" width="100%"></a>
</p>

<p align="center">
  <a href="https://www.youtube.com/watch?v=3wk2gObJ3wY"><b>Watch the demo (75 seconds)</b></a> &nbsp;·&nbsp;
  <a href="https://www.youtube.com/watch?v=SsctaxOxN0E">The longer version (2 minutes)</a><br>
  <sub>Made from screens of a local copy with sample data; the longer one also shows one test on the live site. Google's warning is simulated, and the month in between is skipped.</sub>
</p>

<p align="center">
  <img alt="The dashboard: five links with when each was made, its clicks and its safety; one is marked Blocked, and a banner says four links are fine and one is blocked. Beside the list, the open link shows 'No issues, checked 4 minutes ago', its short address with a Copy button, and a chart of its clicks." src="docs/screenshots/dashboard.jpg" width="100%">
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/stats-dark.svg">
    <img alt="1,686 redirects per second with a warm cache, p95 53.7 ms, on 3 replicas on one laptop. ±1%: what LinkGuard changed in warm redirects, measured with both builds run in both orders. 0 serious accessibility issues on 20 pages, checked in every CI run. 55 KB of the coding-profile page's own JavaScript, against 495 KB when it drew charts with a library." src="docs/assets/stats-light.svg" width="100%">
  </picture>
</p>

A link that was safe when it was shared can change hands, be broken into, or start sending visitors somewhere else. Most
link tools check it once, if at all. ShunyaLink treats a link as something that lives on after it is made: it has an owner,
a lifecycle and a security state, and LinkGuard keeps that state current.

- **It keeps checking.** A new link is checked against Google Safe Browsing and signals in the address itself, then gets a
  fuller check from a queue that survives restarts. After that it is due again every 6 hours, together with the page it
  really lands on.
- **It manages the whole life of a link.** Edit, tag, search, set an end date or a password, import and export in bulk,
  delete. Whether a link is live and whether it is safe are tracked separately.
- **It decides with evidence.** Six ordered rules turn the evidence into one of six security states, and each verdict names
  its rule and what it rests on. Owners see the latest checks and can ask for another; visitors can report a link, and an
  operator decides.
- **It applies one decision at every door.** Redirects, chat-app previews, the password page and bio pages all ask the
  same gate.
- **It stays fast.** No check sits in the redirect path: 1,686 redirects/s with a warm cache on 3 local replicas, within
  1.1% of the release before LinkGuard ([measured](#redirects)).
- **It shows who clicks.** Clicks over time, countries, devices and sources, visible only to the link's owner.

Built on the same links: short addresses, QR codes, bio pages, and a coding-profile page for competitive programmers.

> [!IMPORTANT]
> **It runs on free plans, and LinkGuard is in observe mode.** The API sleeps after 15 minutes without traffic and takes
> about 3.5 minutes to start ([measured](docs/adr/0045-render-free-with-ghcr.md)). While it sleeps nothing is checked: a
> link that falls due is checked after the API wakes, 250 at a time every 5 minutes, so "every 6 hours" is a due time, not a
> promise. Blocked links stop visitors today; links still being checked, or that couldn't be checked, are counted rather
> than stopped until enforcement is switched on ([ADR 0038](docs/adr/0038-one-visitor-gate-and-a-cache-that-is-rechecked.md)).

## Inside

<table>
  <tr>
    <td width="50%" valign="top">
      <b>Checked again, where it really leads</b><br>
      Every link has its own due time and is due again every 6 hours, together with the page it really lands on (HEAD requests, up to 6 hops). A server that slept catches up; a new landing site gets a full check. <a href="docs/adr/0042-every-link-has-a-due-time.md">ADR 0042</a>, <a href="docs/adr/0043-follow-where-a-page-sends-visitors.md">0043</a>
    </td>
    <td width="50%" valign="top">
      <b>Rules decide, and say why</b><br>
      Policy v1 is six ordered rules in a pure function, and every verdict names the rule and the evidence. An outage never makes a link "allowed", and only a person lifts a block. <a href="docs/adr/0035-policy-v1-deterministic-rules-ai-advisory.md">ADR 0035</a>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <b>One gate for every way in</b><br>
      Redirects, cached or not, chat-app previews, the password page and bio pages all ask one <code>VisitorGate</code>. The right password doesn't open a blocked link. <a href="docs/adr/0038-one-visitor-gate-and-a-cache-that-is-rechecked.md">ADR 0038</a>
    </td>
    <td valign="top">
      <b>A job queue in PostgreSQL, not in memory</b><br>
      Scans are rows, claimed with <code>FOR UPDATE SKIP LOCKED</code> and leased, and no connection is held while one runs. A lease token, the destination's version and a row lock fence every publish: a scan can run twice, but only one result lands. <a href="docs/adr/0031-linkguard-in-the-monolith-with-a-postgres-job-queue.md">ADR 0031</a>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <b>A cache with a one-minute trust window</b><br>
      A cached redirect is trusted for 60 s, then one request refreshes it while the rest carry on. If Redis fails, redirects read PostgreSQL; if PostgreSQL fails, cached links keep their last known answer, so a recent block can wait until it's back. <a href="backend/src/main/java/com/shunyalink/cache/RedirectCache.java">Code</a>
    </td>
    <td valign="top">
      <b>Fetching people's URLs without SSRF</b><br>
      Only http(s) on ports 80 and 443, to public addresses, with every hop checked. Names are resolved only through the guard, so DNS rebinding can't slip in an internal address. <a href="docs/adr/0032-connect-only-to-the-address-the-guard-checked.md">ADR 0032</a>
    </td>
  </tr>
  <tr>
    <td valign="top">
      <b>Short codes that can't be counted</b><br>
      A keyed Feistel permutation of the row id: 7 characters, no collisions, no retries, and no hint of how many links exist or in what order they were made. <a href="docs/adr/0034-unguessable-short-codes-keyed-feistel.md">ADR 0034</a>
    </td>
    <td valign="top">
      <b>Deploys that prove themselves</b><br>
      The deploy waits for the new commit, checks health and a real redirect, and rolls itself back if any of that fails. Tests run the previous release's SQL against the new schema, so a rollback still blocks what was blocked. <a href="docs/adr/0045-render-free-with-ghcr.md">ADR 0045</a>
    </td>
  </tr>
</table>

> [!TIP]
> **If you read one page:** [ADR 0031](docs/adr/0031-linkguard-in-the-monolith-with-a-postgres-job-queue.md), on why the scan queue is a PostgreSQL
> table and how three fences keep two workers from publishing the same check twice.

## What it looks like

<p align="center">
  <img alt="The page a visitor sees instead of a blocked link: 'This link is blocked', on orange, explaining that the destination was flagged and isn't shown so nobody opens it by accident." src="docs/screenshots/blocked.jpg" width="74%">
  <img alt="A bio page on a phone, in dark mode: a name, a short bio and three links, each with its site and 'Checked 4 minutes ago'; below, a note that a link that turns dangerous disappears from the page." src="docs/screenshots/bio-mobile.jpg" width="21.5%">
</p>

<sub>What a visitor sees instead of a blocked link, and a bio page whose links each say when they were last checked. All
screenshots are from a local copy with a seeded demo account, so short addresses start with <code>127.0.0.1</code>.</sub>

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
docker compose up --build        # PostgreSQL, Redis, 3 API replicas behind nginx, the site
```

The site is on http://localhost:3000, the API on http://localhost and its docs at http://localhost/swagger-ui/index.html.
Without keys nothing calls an outside service, and each check says so: `SAFE_BROWSING_DISABLED`. The AI check is off
unless `APP_LINKGUARD_AI_MODE` is `AMBIGUOUS` or `ALL` ([ADR 0061](docs/adr/0061-ai-off-and-a-flag-only-holds-for-review.md));
then, without an AI key, checks say `AI_UNAVAILABLE`.
Emails go out through Resend with `RESEND_API_KEY`, or over Gmail SMTP with an app password in `MAIL_PASSWORD`
([ADR 0056](docs/adr/0056-email-through-an-http-api.md)); with neither, signing up works but no email arrives.

<details>
<summary><b>Tests</b></summary>
<br>

```bash
cd backend && ./mvnw verify      # 700+ tests; the integration tests start PostgreSQL 16 and Redis in Docker
cd frontend && npm ci
npm run typecheck && npm run lint && npm test       # 80+ unit tests
npx playwright install chromium && npm run test:e2e # 120+ browser tests, against a mock API
```

CI runs these on every pull request that changes their part (backend or frontend), plus `actionlint`, a dependency
review, CodeQL, the deploy scripts' own tests, and an image scan that first proves it rejects a known-vulnerable image.
A docs-only change skips the backend and frontend tests.

</details>

## Results

### Redirects

LinkGuard put a security state in every cached link and one decision on every visit. Against the release before it:

| Medians of 3 runs | Before LinkGuard (`576cfcc`) | Now (`543a631`) | Change |
|---|---:|---:|---:|
| Warm cache, requests/s | 1,704 | 1,686 | −1.1% |
| Warm cache, p95 | 53.1 ms | 53.7 ms | +1.1% |
| Cold cache, requests/s | 1,346 | 1,413 | +5.0% |
| Cold cache, p95 | 69.2 ms | 69.3 ms | +0.1% |

k6, 50 virtual users, 60 s per run, against 3 replicas behind nginx on one laptop; both builds back to back, in both
orders, and no failed request in 24 runs. [Script](loadtest/baseline/run.sh) &nbsp;·&nbsp;
[raw results and method](loadtest/results/matched-2026-12-08/README.md)

**Where it doesn't win.** Every run of both builds has one request of 2.3–3.3 s, not yet explained. A first round showed
LinkGuard 34% slower; the build that ran first was always slower, so it's reported, not used. One machine runs the load and
the servers, so these numbers compare builds, not capacity: production is one small free instance and slower.

### The web app

| Measured on 14 pages, 360 and 1280 px, light and dark | Before the redesign | After |
|---|---:|---:|
| Critical and serious accessibility issues (axe) | 10 and 22 | **0 and 0** |
| Pages that scroll sideways on a phone | 2 | **0** |
| The coding-profile page's own JavaScript | 495 KB | **55 KB** |

Every pull request now runs axe on 20 pages in both themes. PageSpeed Insights on the live home page (8 Dec 2026) scores
**100** for performance on both mobile and desktop. **Where it doesn't win:** Lighthouse on this laptop gives 58 and 60 on
mobile, and an almost empty page scores the same there, so local runs can't show speed. Only the home page has been
measured live.
[Full report](docs/ui/report.md)

## How it works

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/flow-dark.svg">
  <img alt="Three columns. When a link is made: Safe Browsing and URL-shape checks; a URL on Google's list is never created; otherwise the link and its first check are saved in one transaction. In the background: a scan queue in PostgreSQL (claim, work, publish, fenced by a lease token and the destination version) gathers evidence (Safe Browsing on the address and the page it lands on, shape signals; the AI is off), and policy v1 decides; every 6 hours the link is checked again, and a block emails its owner. When someone opens it: a Redis entry or PostgreSQL, then VisitorGate, then either a 302 to the destination or a page that says why not." src="docs/assets/flow-light.svg" width="100%">
</picture>

A link carries two things: whether it is live, and one of six [security states](docs/adr/0033-security-state-separate-from-lifecycle-status.md).
It starts with what can be known in under a second (Safe Browsing, and signals in the address such as `paypa1.com`), and
a queued check adds the page it lands on. An AI opinion can be switched on too, but it is off: it cost more false
alarms than it was worth, and even switched on, its flag only holds a link for review. Redirects never wait for any of
this: they read the state the last check wrote, from a Redis hash or, on a miss, from PostgreSQL.

**Stack:** Spring Boot 4.1 on Java 21 with virtual threads, Next.js 16 and React 19, PostgreSQL 16 with 26 Flyway
migrations, Redis 7. Production: the API on Render's free plan from a GHCR image, the site on Vercel, the database on
Supabase.

## What's guaranteed

These hold on a running API; the hosting limits above still apply.

| When | What happens |
|---|---|
| Safe Browsing lists a URL when it is shortened | it never becomes a link |
| Safe Browsing can't be asked | the link starts as *couldn't check*, never as allowed, and is retried |
| A worker dies in the middle of a check | its 2-minute lease runs out, another worker takes the job, and the late result is refused |
| A link's destination changes during a check | that check's result is thrown away |
| A link is blocked | the block applies within about a minute while PostgreSQL is up, never instantly; only an operator can lift it, and the right password doesn't open it |
| Redis is down | redirects read PostgreSQL |
| PostgreSQL is down | cached links keep redirecting with their last known answer, for up to 24 hours, so a block made just before can wait until it's back; anything else answers 503 "try again in a minute"; Render keeps the server running, since it checks liveness, not the database ([measured](docs/linkguard/failures.md)) |
| A deploy doesn't serve the new commit, isn't healthy, or can't redirect | the previous image is deployed again and checked, if one exists |

**What it doesn't do yet.** It misses most phishing. On 713 held-out labelled links, Safe Browsing and the URL-shape
rules catch 25% of real phishing with no false alarms. Asking the AI about links a rule found odd would raise that to
39% but add 1.1% false alarms, past the limit set before the test; asking it about every link catches 92% but flags 44%
of ordinary sites. So the AI is off, and when it comes back its flag will only hold a link for review, never block it
([evaluation](docs/linkguard/evaluation.md), measured with Groq). A durable click pipeline on Redis Streams is built
but switched off. No custom domains or teams.

## How it grew

| When | What changed |
|---|---|
| Mar 2026 | First version in a month: shortener and accounts on Azure |
| Apr–Jul | Bio pages, the coding-profile page, AI link titles. Caching each redirect as a Redis hash took local p95 from 90 to 35 ms (May) |
| Nov 2026 | Hardening: circuit breakers, the SSRF guard, timeouts everywhere, a self-checking deploy. A startup cache warm-up took production down for 22 minutes; it now runs after the app is up |
| Dec 2026 | LinkGuard, which turned a shortener into a platform that keeps watching its links; the move from Azure to Render, losing two keys on the way ([what that cost](docs/adr/0051-lost-keys-start-fresh.md)); a new design and an accessibility pass |

## Documentation

| Page | Read it for |
|---|---|
| [Decisions](docs/adr/README.md) | 60+ records: what was chosen, what else was considered, and why |
| [Threat model](docs/linkguard/threat-model.md) | What LinkGuard defends against, and what it doesn't |
| [Evaluation](docs/linkguard/evaluation.md) | How well the checks catch real phishing, measured on labelled links |
| [Release checks](docs/linkguard/release-checks.md) | Each release gate with the test that proves it, or the gap |
| [Load tests](loadtest/README.md) | The k6 scripts and the reproducible baseline |
| [UI report](docs/ui/report.md) | Accessibility and page weight, before and after the redesign |
| [Running on Render](docs/operations/render.md) | Deploying, settings, rolling back |
| [When LinkGuard misbehaves](docs/operations/linkguard.md) | A wrong block, checks that stop finishing, a block that doesn't apply |
| [Demo](docs/demo.md) | A 90-second walk through LinkGuard |

## Licence

[MIT](LICENSE): use, change and share the code, keeping the copyright notice.

<br>

<p align="center">
  <sub>Shunya (शून्य) is Sanskrit and Hindi for zero.<br>
  Made by <a href="https://www.linkedin.com/in/madhavthesiya/">Madhav Thesiya</a></sub>
</p>
