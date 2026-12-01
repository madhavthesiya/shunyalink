# ShunyaLink

[![CI](https://github.com/madhavthesiya/shunyalink/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/madhavthesiya/shunyalink/actions/workflows/ci.yml)
[![CodeQL](https://github.com/madhavthesiya/shunyalink/actions/workflows/codeql.yml/badge.svg?branch=main)](https://github.com/madhavthesiya/shunyalink/actions/workflows/codeql.yml)

> An all-in-one Smart URL Shortener and Digital Identity Platform featuring write-behind analytics, Geo-IP tracking, Link-in-Bio profiles, and a real-time Competitive Programming dashboard.
> Engineered with distributed caching, horizontal scaling, and real-world security &amp; AI trade-offs.

- 🔗 **Live:** https://shunyalink.madhavv.me
- 📖 **API Docs:** https://sl.madhavv.me/swagger-ui/index.html
- 🟢 **Health:** https://sl.madhavv.me/actuator/health

---

## Architecture

```mermaid
graph TB
    Client([Browser / Mobile]):::client

    subgraph Edge["Edge Layer"]
        Nginx["Nginx Load Balancer<br/>Round-Robin · X-Forwarded-For"]
    end

    subgraph Cluster["Backend Cluster (×3 Replicas)"]
        SB1["Spring Boot :8080"]
        SB2["Spring Boot :8080"]
        SB3["Spring Boot :8080"]
    end

    subgraph Data["Data Layer"]
        Redis[("Redis 7<br/>Entity Hash Cache · Counters · Rate Limits · Geo")]
        PG[("PostgreSQL 16<br/>URLs · Users · Profiles · Migrations")]
    end

    subgraph Scraping["Scraping Layer"]
        Scraper["Puppeteer Scraper<br/>Headless Chrome · CodeChef"]
    end

    subgraph Frontend["Frontend"]
        Next["Next.js 15<br/>App Router · SSR"]
    end

    Client --> Nginx
    Client --> Next
    Nginx --> SB1 & SB2 & SB3
    SB1 & SB2 & SB3 --> Redis
    SB1 & SB2 & SB3 --> PG
    SB1 & SB2 & SB3 -->|"anti-bot scrape"| Scraper
    Next -->|REST API| Nginx

    classDef client fill:#6366f1,color:#fff,stroke:none
```

### Redirect Hot-Path

```mermaid
sequenceDiagram
    participant U as User
    participant N as Nginx
    participant SB as Spring Boot
    participant R as Redis
    participant PG as PostgreSQL

    U->>N: GET /abc123
    N->>SB: Proxy (round-robin)
    SB->>R: HGETALL url:entity:abc123

    alt Cache Hit (zero DB)
        R-->>SB: {longUrl, hasPassword, title, expiryTime}
        SB->>R: HINCRBY click_counts abc123 1 (async)
        SB-->>U: 302 Redirect
    else Cache Miss
        SB->>PG: SELECT * FROM urls
        PG-->>SB: row
        SB->>R: HSET url:entity:abc123 {longUrl, hasPassword, title, expiryTime}
        SB->>R: HINCRBY click_counts abc123 1 (async)
        SB-->>U: 302 Redirect
    end

    Note over R,PG: Scheduler syncs counters<br/>to PostgreSQL every 30s
```

> **Why Redis Hash instead of a simple string?** The redirect path needs more than just the long URL — it must check password protection, expiry time, and the page title (for social bot OG tags). Caching all redirect-critical fields as a Hash eliminates the database query entirely on cache hits. See [Performance Optimization](#performance-optimization) for the full story.

### Write-Behind Analytics

Clicks are **never written to the database on the redirect path.** Each redirect increments a Redis hash counter in microseconds via a bounded `ThreadPoolTaskExecutor` (10 core, 50 max threads). A background scheduler runs every 30 seconds, acquires a distributed UUID lock (ensuring only one instance syncs across the cluster), atomically renames the counter key, batch-flushes all counts to PostgreSQL, and releases the lock.

**Result:** Zero DB write pressure during peak traffic.

---

## Performance

### Production (k6 → Azure, 50 concurrent users)

| Metric | Before (v1) | After (v2 — Redis Hash) | Improvement |
|--------|-------------|------------------------|-------------|
| Total Requests | 1,437 | **4,581** | 3.2x more |
| Avg Response | 3.12s | **893 ms** | **3.5x faster** |
| Min Response | — | **76 ms** | — |
| Error Rate | 0% | 0% | Perfect |

> Latency includes cross-region internet round-trip (India → Azure Free Tier). The Redis Hash optimization reduced avg response by 3.5x even on a resource-constrained cloud instance.

### Local Cluster (k6 → 3-node Docker, 50 concurrent users)

| Metric | Before (v1) | After (v2 — Redis Hash) | Improvement |
|--------|-------------|------------------------|-------------|
| Throughput | 483 req/s | **566 req/s** | +17% |
| Avg Response | 31.27 ms | **19.5 ms** | **37% faster** |
| p95 Response | 90.47 ms | **34.9 ms** | **2.6x faster** |
| Max Response | 653 ms | **325 ms** | 2x better |
| Error Rate | 0% | 0% | Perfect |
| Redis Cache Hit Rate | 99.99% | 99.99% | Near-perfect |

> **v1:** Redis cached only the URL string — the database was still queried on every redirect for password/title/expiry checks.<br/>
> **v2:** All redirect-critical fields cached as a Redis Hash — **zero database reads** on the hot path for cache hits.

### Failover Test

One backend node killed mid-traffic — Nginx reroutes to surviving replicas with zero downtime:

![Failover Demo](docs/failover-demo.gif)

---

## Performance Optimization

### The Problem

During profiling, I discovered the redirect hot path was making a **redundant database query on every single request**, even with Redis caching enabled:

```java
// Step 1: ALWAYS hit PostgreSQL for the full entity (password, title, expiry checks)
UrlEntity entity = urlRepository.findByShortId(shortId);

// Step 2: Check Redis for the URL string (but we already have entity.getLongUrl()!)
String longUrl = urlService.getLongUrl(shortId);  // redundant
```

The Redis cache only stored the long URL string (`SET url:abc123 "https://..."`) — but the controller needed the **full entity** for password verification, social bot OG tags, and expiry checks. So PostgreSQL was hit on every redirect regardless.

### The Solution

**1. Redis Hash Entity Caching** — Cache all redirect-critical fields, not just the URL:

```
HSET url:entity:abc123
  longUrl      "https://google.com"
  hasPassword  "false"
  title        "Google"
  expiryTime   "2026-12-31T00:00:00"
```

On cache hit: **zero database reads.** On cache miss: query DB once, populate the Hash, all subsequent requests served from Redis.

**2. Eliminated Redundant Lookup** — Removed the unnecessary `getLongUrl()` call since the entity (or cached Hash) already provides the long URL.

**3. Bounded Async Thread Pool** — Replaced Spring's default `SimpleAsyncTaskExecutor` (which creates **unlimited threads**) with a bounded `ThreadPoolTaskExecutor` (10 core, 50 max, 500 queue) for analytics processing. `CallerRunsPolicy` ensures no analytics events are silently dropped.

**4. Cache Invalidation** — The entity Hash is invalidated on password changes, title updates, and link deletion to prevent stale data.

### Result

| Metric | Before | After |
|--------|--------|-------|
| p95 Latency | 90 ms | **35 ms (2.6x faster)** |
| Avg Latency | 31 ms | **19 ms (37% faster)** |
| Throughput | 483 req/s | **566 req/s (+17%)** |

Benchmarked with [k6](https://k6.io/) at 50 concurrent virtual users against the local 3-node Docker cluster.

---

## Features

| Category | Feature |
|----------|---------|
| **Core** | Base62 short codes · Custom aliases · Link expiration · Password protection · UTM builder |
| **Analytics** | Write-behind click tracking · Time-series charts · Geo-IP distribution with self-healing · Referrer source tracking · Device & browser analytics |
| **Identity** | JWT auth · Google OAuth 2.0 · Email verification · Password reset · Cloudinary profile pictures |
| **Programmer Portfolio** | **Bento-Box UI** · Aggregated stats from **LeetCode, Codeforces, CodeChef, AtCoder** · GitHub Contribution Sync · Public `/portfolio/{username}` |
| **AI Insights** | **AI Profile Roast** (Gemini/Groq) · **Auto-Categorization** of shortlinks · **AI Phishing Detection** |
| **Bio-Link** | Drag-and-Drop Link Reordering · Public `/@username` profiles · Dynamic OG tags for social sharing · Theme customization · Show/hide links toggle |
| **Data** | CSV bulk import (drag-and-drop) · CSV export · Global dashboard search (title, URL, short ID, tags) · Custom tags |
| **Infra** | 3-node cluster · Nginx LB · Lua rate limiting · Cache warmup (top 1000) · **Branded QR Generation** (with logo overlay) · **Puppeteer Scraper** (headless Chrome for anti-bot bypass) · Actuator lockdown |
| **Security** | AES-256-GCM link passwords with owner reveal · Owner-only analytics · Spoof-resistant rate limiting · SSRF-guarded link previews · Session revocation · AI-driven URL safety verification |

---

## Why These Choices

**Base62 on sequential IDs** — Random UUIDs fragment B-tree indexes on every insert. Sequential IDs give ordered inserts; Base62 gives compact, URL-safe codes.

**Lua script for rate limiting** — Two separate Redis commands (`INCR` + `EXPIRE`) have a race window. If the app crashes between them, the key lives forever, permanently blocking that IP. A Lua script executes both atomically on the server.

**Write-Behind over Write-Through** — Writing to PostgreSQL on every click would bottleneck the hot redirect path. Buffering in Redis and batch-flushing every 30s decouples read latency from write durability.

**Flyway over `ddl-auto=update`** — Hibernate's auto-update silently modifies production schemas. Flyway gives versioned, auditable migrations (13 migrations across users, auth, profiles, analytics, ordering, tags, and cloud storage).

**Partial unique index** — Idempotency for permanent URLs is enforced at the database level. Same URL → same short ID. No application-level dedup logic needed.

**Geo-IP Self-Healing** — If the external lookup returns "Unknown" and later resolves, the system retroactively shifts one count from "Unknown" to the real country.

**Encrypted, not hashed, link passwords** — A link password is a shared access code, not an account credential: the owner gives the same code to many people and must be able to look it up again, because resetting it would lock out everyone who already has it. So link passwords are *encrypted* (account passwords stay BCrypt-hashed). AES-256-GCM uses a random IV per value, so identical codes look different in the database, and an authentication tag, so tampering is detected; the link's short ID is bound in as associated data, so a ciphertext copied onto another link will not decrypt. Values carry a `v1:` version prefix for future key rotation. The trade-off is that someone holding both the database *and* the key could read the codes, so the UI generates random codes and warns against reusing personal passwords. The previous AES/ECB format is converted to GCM by an idempotent backfill at startup.

**Synchronous AI Phishing Detection** — Scammers abuse URL shorteners to hide malware links. By passing the long URL through a Gemini LLM prompt synchronously during the `/shorten` request, we intercept and block typosquatting and scam links before they are even created. We implemented a **Resilient Fallback Pattern**: if Gemini rate-limits or fails, the request automatically falls back to Groq (Llama 3), and if both fail, the system fails-open to prevent breaking the core shortening functionality.

---

## Security Model

Every item below has a regression test that reproduces the attack.

| Threat | Mitigation |
|--------|------------|
| Reading someone else's link (stats, destination, password) | Stats are owner-only and looked up by `(shortId, owner)`; other users' links return 404, same as missing ones. Custom aliases are reusable only by their creator. Responses never contain link passwords. |
| Bypassing a password-protected link | The password check runs before the social-preview path, so a spoofed bot `User-Agent` gets a generic preview, never the destination. |
| Brute-forcing link passwords | 5 attempts/min per client and 100/hour per link, checked before any comparison (constant-time); expired links return 410. |
| Link passwords exposed by a database leak | AES-256-GCM with a separate key, per-value random IV and the short ID as associated data. Reveal is owner-only, rate-limited (20/hour) and logged. |
| Rate-limit evasion via `X-Forwarded-For` | The client is the right-most *public* address our edge appended; client-supplied entries are ignored, ports stripped, IPv6 normalized. |
| SSRF through link previews | The title fetcher allows only http(s) on 80/443, rejects hosts that resolve to any internal address, and re-validates every redirect hop. |
| Account takeover via Google sign-in | Unverified Google emails are rejected; when Google proves ownership of an unverified account, its unproven password is deleted and earlier sessions are revoked. |
| Stale sessions after a password reset | Per-user "issued-before" revocation in Redis; reset also invalidates every outstanding reset link. |
| Account enumeration and email bombing | Identical responses for existing/unknown emails, constant-work login, per-IP and per-address limits on email-sending endpoints. |
| Abuse of paid or heavy endpoints | AI roasts rate-limited and cached per user for 24h; the scraper requires a shared secret, validates handles and caps concurrent browser tabs. |
| Leaking internals | Unexpected errors return a generic message (details are logged); public health shows component status only. |

Known limitations: DNS rebinding between the SSRF check and the connection is not covered, and per-IP limits are weaker for IPv6 clients who control a whole /64.

The reasoning behind these choices, including the alternatives that were rejected, is recorded as [Architecture Decision Records](docs/adr/README.md).

## Reliability & Observability

*   **Health Monitoring**: Integrated **Spring Boot Actuator** to provide real-time status of the JVM, Hibernate connection pool, and Redis connectivity.
*   **Live Frontend Heartbeat**: Implemented a dashboard-level monitoring component that polls the backend health status every 30 seconds, providing real-time "System Operational" feedback to the user.
*   **Production Readiness**: Configured custom health indicators to ensure the application only accepts traffic when all downstream services (Redis/PostgreSQL) are fully operational.
*   **Graceful Shutdown**: The platform is tuned to ensure all pending **Redis-to-PostgreSQL analytics syncs** are completed atomically before the container process exits during a deployment or scale-down event.

---

## CI/CD

Branch protection requires these checks before merging a pull request into `main`:

| Check | What it proves |
|---|---|
| **Backend · tests & coverage** | 230+ tests. Integration tests run the real app against PostgreSQL and Redis in Testcontainers; coverage may not fall below per-package floors |
| **Frontend · types, lint & build** | `tsc`, ESLint and a production build. New lint violations fail; the pre-existing ones are baselined and can only shrink |
| **Workflows · actionlint** | Workflow expressions are valid and every shell step passes shellcheck |
| **Dependencies · review** | The PR adds no runtime dependency with a known high or critical advisory |
| **Backend · image scan** | For PRs that change what the backend image is built from: the image is built and scanned with the deploy's Trivy gate, after a positive control proves the gate rejects a known-vulnerable image |
| **CodeQL** | Static security analysis of the Java, TypeScript and workflow code |

Changes to the backend or its pipeline on `main` trigger a backend deploy (Vercel deploys the frontend). While the repository variable `PRODUCTION_PAUSED` is `true`, that deploy is skipped and the run says so. The frontend's production deploys are paused the same way by `git.deploymentEnabled` in `frontend/vercel.json`; pull requests still get preview deploys. The deploy checks the new build and, when a previous commit-tagged image is available, attempts to restore it on failure:

```mermaid
flowchart LR
    T[Backend tests pass] --> B[Build image<br/>tagged with commit SHA]
    B --> S{Trivy scan:<br/>fixable CRITICAL?}
    S -- yes, outside reviewed exceptions --> X[Stop: nothing deployed]
    S -- no --> D[Deploy to App Service]
    D --> V{Smoke test:<br/>new commit serving?<br/>health UP?<br/>real link 302?}
    V -- yes --> OK[Done]
    V -- no --> R[Redeploy previous image<br/>and smoke-test it]
```

Manual rollback, without a rebuild: **Actions → Deploy backend → Run workflow**, select `main`, and set `image_tag` to a full commit SHA from its history with an existing image. To see which commit is live: `curl https://sl.madhavv.me/actuator/info`.

Supply chain: third-party actions are pinned to commit SHAs, dependency updates are reviewed manually, and GitHub secret scanning with push protection is enabled. The reasoning is in [ADR 0006](docs/adr/0006-gated-deploys-with-smoke-test-and-rollback.md), [0007](docs/adr/0007-supply-chain-controls-for-the-pipeline.md) and [0008](docs/adr/0008-ratchet-quality-gates.md).

The [monthly maintenance checklist](docs/monthly-maintenance.md) covers dependency audits, image
scans, expiring exceptions, pinned actions and GeoIP refreshes. Reviews are manual; no update bot
or scheduled maintenance job is enabled.

---

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Backend | Java 21, Spring Boot 3.3 |
| Frontend | Next.js 15, React 19, TypeScript |
| Database | PostgreSQL 16 |
| Cache | Redis 7 |
| Migrations | Flyway 10 (13 versioned migrations) |
| Auth | JWT + Google OAuth 2.0 |
| AI | Gemini 2.0 Flash + Groq (Llama 3) — categorization, roasts, phishing detection |
| Cloud Storage | Cloudinary CDN (profile pictures, auto-compression to WebP) |
| Load Balancer | Nginx (Docker, 3 upstream replicas) |
| Docs | SpringDoc OpenAPI (Swagger) |
| Build | Maven · Docker Compose |

---

## API

| Method | Endpoint | Auth | Description |
|--------|----------|------|-------------|
| `POST` | `/api/v1/url/shorten` | Optional | Shorten a URL (supports custom alias, password, tags, auto-title); anonymous links are rate-limited |
| `GET` | `/{shortId}` | — | Redirect (or OG preview for social bots) |
| `GET` | `/api/v1/url/stats/{shortId}` | ✅ | Click analytics for a link you own (supports `?range=24h\|7d\|all`) |
| `GET` | `/api/v1/url/my-links` | ✅ | Paginated user links (supports `?search=` full-text) |
| `POST` | `/api/v1/url/bulk-delete` | ✅ | Bulk delete links |
| `POST` | `/api/v1/url/bulk-import` | ✅ | CSV bulk import (drag-and-drop) |
| `GET` | `/api/v1/url/export/csv` | ✅ | CSV export of all user links |
| `PUT` | `/api/v1/url/reorder` | ✅ | Drag-and-drop link reordering |
| `PUT` | `/api/v1/url/{shortId}/bio-visibility` | ✅ | Toggle show/hide on bio profile |
| `PATCH` | `/api/v1/url/{shortId}/metadata` | ✅ | Update link title and password |
| `PATCH` | `/api/v1/url/{shortId}/tags` | ✅ | Update link tags |
| `POST` | `/api/v1/url/resolve/{shortId}` | — | Verify a link password (rate-limited) and resolve the long URL |
| `GET` | `/api/v1/url/{shortId}/reveal-password` | ✅ | Owner-only: show the link's access code to share it again (rate-limited) |
| `GET` | `/api/v1/url/qr/{shortId}` | — | QR code image (PNG) |
| `GET` | `/api/v1/url/stats/public` | — | Public system stats (links, users, clicks) |
| `POST` | `/api/v1/auth/register` | — | Register |
| `POST` | `/api/v1/auth/login` | — | Login (JWT) |
| `POST` | `/api/v1/auth/google` | — | Google OAuth |
| `GET` | `/api/v1/profile/me` | ✅ | Get authenticated user's profile |
| `POST` | `/api/v1/profile/settings` | ✅ | Update bio-link profile settings |
| `POST` | `/api/v1/profile/picture` | ✅ | Upload profile picture (Cloudinary) |
| `GET` | `/api/v1/profile/username-check` | ✅ | Check username availability |
| `GET` | `/api/v1/profile/{username}` | — | Public bio-link page |
| `GET` | `/api/v1/portfolio/{username}` | — | Public CP Portfolio stats |
| `GET` | `/api/v1/portfolio/{username}/roast` | — | AI profile roast (Gemini/Groq) |

Error codes: `400` invalid input · `401` not signed in / wrong link password · `403` email not verified · `404` not found · `409` alias taken · `410` expired · `429` rate limited

---

## Project Structure

```
backend/src/main/java/com/shunyalink/
├── analytics/
│   ├── AnalyticsScheduler.java       # Write-behind sync with distributed lock
│   ├── AnalyticsService.java         # Time-series + Geo-IP recording & self-healing
│   ├── GlobalStatsEntity.java        # Aggregate click counters
│   └── GlobalStatsRepository.java
├── auth/
│   ├── AuthController.java           # Register, Login, Google OAuth, Email verification
│   ├── AuthService.java              # Core auth logic + password reset
│   ├── CloudinaryService.java        # Profile picture upload + auto-compression
│   ├── EmailService.java             # Transactional emails (verification, reset)
│   ├── ProfileController.java        # Bio-link CRUD + profile picture upload
│   └── UserEntity.java               # JPA user model
├── cache/
│   └── CacheWarmup.java              # Top 1000 URLs preloaded on startup (String + Hash)
├── config/
│   ├── AppConfig.java                # RestTemplate + async config
│   ├── AsyncConfig.java              # Bounded thread pool for analytics (10 core, 50 max)
│   ├── RedisConfig.java              # RedisTemplate serialization
│   └── OpenApiConfig.java            # Swagger UI config
├── cp/
│   ├── CpController.java             # Multi-platform stats aggregator + roast endpoint
│   ├── LeetCodeService.java          # LeetCode GraphQL integration
│   ├── CodeforcesService.java        # Codeforces API integration
│   ├── GithubService.java            # GitHub API integration
│   ├── CodeChefService.java          # Delegates to Puppeteer scraper microservice
│   ├── AtCoderService.java           # AtCoder API + Kenkoooo integration
│   └── LlmIntegrationService.java    # Hybrid Groq/Gemini AI for roasts & categorization
├── exception/
│   └── GlobalExceptionHandler.java   # Centralized error handling (400/403/404/409/410/429)
├── rate/
│   └── RateLimiterService.java       # Atomic Lua rate limiting (fail-open)
├── scheduler/
│   └── ExpiredLinkCleanupScheduler.java  # Hourly expired link purge
├── security/
│   ├── SecurityConfig.java           # Spring Security filter chain
│   ├── JwtService.java               # JWT creation + validation
│   ├── JwtBlacklistService.java      # Token revocation via Redis
│   └── JwtAuthenticationFilter.java  # Per-request JWT filter
├── url/
│   ├── DbUrlService.java             # Core business logic + AI categorization
│   ├── Base62IdEncoder.java          # Sequential ID → Base62
│   ├── RedirectController.java       # /{shortId} redirect + Redis Hash cache + OG tags
│   ├── UrlController.java            # REST API endpoints (25+ routes)
│   ├── CsvImportService.java         # Bulk CSV import with validation
│   ├── CsvExportService.java         # CSV data export
│   ├── MetadataService.java          # Thread-safe URL title scraping
│   ├── QrController.java             # QR code generation
│   └── ReorderRequest.java           # DTO for drag-and-drop ordering
└── util/
    ├── EncryptionUtils.java          # Decrypt-only legacy AES/ECB, used by the GCM backfill
    └── InternalAddresses.java        # Shared internal/private IP classification (rate limits + SSRF guard)

frontend/
├── app/
│   ├── layout.tsx                    # Root layout + SEO/OG metadata
│   ├── page.tsx                      # Landing page
│   ├── login/ & register/            # Auth pages
│   ├── forgot-password/ & reset-password/ # Password recovery
│   ├── dashboard/                    # Link management + insights + settings
│   ├── [username]/                   # Public bio-link profiles (server-side OG tags)
│   ├── cp/[username]/                # CP portfolio page (server-side OG tags)
│   └── p/                            # Password challenge page
└── components/
    ├── header.tsx & footer.tsx        # Site chrome
    ├── shortener-form.tsx             # URL shortening form + UTM builder
    ├── user-profile-settings.tsx      # Bio-link editor + live preview + avatar upload
    ├── profile-card.tsx               # Public bio-link card (Normal + Programmer modes)
    ├── dashboard/                     # Dashboard panels (links, analytics, import modal, system status)
    ├── cp/                            # CP widgets (LeetCode, Codeforces, CodeChef, AtCoder, GitHub, Roast)
    └── home/                          # Homepage sections (hero, features, bio showcase, stats)

nginx/
└── nginx.conf                         # Load balancer for 3 backend replicas

scraper/
├── index.js                           # Express + Puppeteer headless Chrome scraper
├── package.json                       # Dependencies: express, puppeteer
└── Dockerfile                         # Node 20 + system Chromium

docker-compose.yml                     # Full stack: PG + Redis + 3×Backend + Scraper + Nginx + Frontend (11 containers)
```

---

## Production Deployment

| Component | Provider | Details |
|-----------|----------|---------|
| **Frontend** | Vercel | Next.js 16 SSR · Custom domain `shunyalink.madhavv.me` |
| **Backend** | Azure App Service | Spring Boot 3 · Java 21 · Custom domain `sl.madhavv.me` |
| **Database** | Supabase | PostgreSQL 17 · Connection pooling via Supavisor |
| **Cache** | Upstash | Serverless Redis · TLS · Write-behind analytics pipeline |
| **Scraper** | DigitalOcean App Platform | Puppeteer + Headless Chromium · Dockerized |

---

## Running Locally

**Prerequisites:** Docker & Docker Compose

```bash
# 1. Clone
git clone https://github.com/madhavthesiya/shunyalink.git
cd shunyalink

# 2. Set environment variables
cp .env.example .env
# Edit .env — fill in ALL values (see table below)

# 3. Start everything (PostgreSQL + Redis + 3×Backend + Scraper + Nginx + Frontend)
docker-compose up --build
```

### Required Environment Variables

| Variable | Description |
|----------|-------------|
| `DB_USERNAME` | PostgreSQL username |
| `DB_PASSWORD` | PostgreSQL password |
| `APP_BASE_URL` | Public backend URL (`http://localhost` for local) |
| `ALLOWED_ORIGIN` | Frontend origin for CORS (`http://localhost:3000` for local) |
| `FRONTEND_URL` | Frontend URL used in redirects and emails (defaults to `http://localhost:3000`) |
| `JWT_SECRET` | **Required.** 256-bit secret for JWT signing (`openssl rand -base64 32`) — no default, startup fails without it |
| `ENCRYPTION_SECRET` | **Required.** 32-char key for link password encryption (`openssl rand -base64 24`) — no default, startup fails without it |
| `MAIL_USERNAME` | Gmail address for transactional emails |
| `MAIL_PASSWORD` | Gmail App Password ([generate here](https://myaccount.google.com/apppasswords)) |
| `GEMINI_API_KEY` | Google Gemini API key (AI categorization + phishing detection) |
| `GROQ_API_KEY` | Groq API key (AI profile roasts) |
| `SAFE_BROWSING_API_KEY` | Optional. Google Safe Browsing API key: blocks links on Google's malware and phishing lists before the AI check. Without it the check is off |
| `CLOUDINARY_URL` | Cloudinary environment URL (profile picture uploads) |
| `LINK_PASSWORD_KEY` | **Required.** AES-256-GCM key for link passwords: base64 of 32 random bytes (`openssl rand -base64 32`). Keep it safe: losing it makes existing link passwords unreadable |
| `SCRAPER_API_KEY` | Shared secret between backend and scraper (`openssl rand -hex 32`). Optional locally; set it in production so only the backend can use the scraper |
| `GOOGLE_CLIENT_ID` | Optional. Your own Google OAuth client ID (defaults to the ShunyaLink client) |

| Service | URL |
|---------|-----|
| Frontend | `http://localhost:3000` |
| Backend (via Nginx) | `http://localhost` |
| Swagger Docs | `http://localhost/swagger-ui/index.html` |
| System Health | `http://localhost/actuator/health` |
| PostgreSQL | `localhost:5432` |
| Redis | `localhost:6379` |
| Scraper | `http://localhost:3001` |

Flyway runs all 13 migrations automatically on first startup.

---

<div align="center">

**Made by [Madhav Thesiya](https://www.linkedin.com/in/madhavthesiya/)** — If this was useful, drop a ⭐<br>
**© 2026 Madhav Thesiya. All Rights Reserved.**

</div>
