# LinkGuard baseline: what exists before it is built

**Commit:** `1d6dc30` (backend code unchanged since `576cfcc`, the rollback target). **Written:** 2 Dec 2026.

LinkGuard adds continuous protection to links. Before changing anything, this file records every path that creates a
link or can lead someone to a destination, every outbound call the backend makes, and the limits all of it runs
within. Every later LinkGuard PR is checked against this list: if a path here doesn't honour a link's security state,
that's a bug.

## 1. Paths that create or change a link

| Path | Code | Safety today |
|---|---|---|
| Shorten (anonymous or signed in) | `POST /api/v1/url/shorten` → `DbUrlService.shortenUrl` | Safe Browsing **before** the insert (`LinkSafetyCheck.isKnownUnsafe`); the AI review runs **after** commit (`reviewAfterCommit` → `LinkSafetyReview`). *Since PR 4:* a scan job inserted in the link's transaction (`queueFirstCheck`), run by the worker (`AiPhishingStage`) |
| Custom alias | the same endpoint, `customAlias` | the same checks |
| Duplicate anonymous link | `DbUrlService.createLink`: the existing link is reused, and concurrent duplicates resolve to the winner (`winnerOfARace`, ADR 0025) | the existing link keeps its earlier verdict |
| CSV import | `POST /api/v1/url/bulk-import` → `CsvImportService.importCsv` → `shortenUrl` for each row | the same checks per row; 5 imports per hour per IP |
| Edit title or password | `PATCH /api/v1/url/{shortId}/metadata` (`UpdateMetadataRequest`: `title`, `password`) | **The destination can't be edited today.** `destination_version` stays 1 until that feature exists |
| Tags, bio visibility, reorder | `PATCH …/tags`, `PUT …/bio-visibility`, `PUT /reorder` | don't touch the destination |
| Delete | `DELETE /{shortId}`, `POST /bulk-delete` (at most 200) | the cache entry is evicted |
| Expiry | `ExpiredLinkCleanupScheduler` (hourly) | an expired link answers 410 |

## 2. Paths that can lead someone to a destination

A link's destination can be revealed by any of these, so LinkGuard's states must be honoured on **all** of them (plan
PR 6, parity suite).

| Path | Code | What it reveals | A blocked (`FLAGGED`) link today |
|---|---|---|---|
| Redirect | `GET /{shortId}`, `RedirectController.redirect` | a `302` to the destination | `302` to the frontend warning page `/blocked/{id}` |
| Cached redirect | `RedirectController`, Redis `url:entity:{id}` with `status` | the same, without a database read | entries without `status` (written before 3.4c) reload from the database |
| Link-preview bots | `RedirectController.socialPreview` | an HTML page whose OG tags name the destination | a preview of the warning page instead |
| Password unlock | `POST /api/v1/url/resolve/{shortId}` | the destination as JSON | `403`, even with the right password |
| Owner's dashboard and stats | `GET /my-links`, `/stats/{shortId}`, `/stats/{shortId}/export`, `/export/csv` | the destination, **to its owner only** | shown with a "Blocked" badge |
| Reveal password | `GET /{shortId}/reveal-password` | the link's password, to its owner (20 per hour) | owner only |
| Public bio profile | `GET /api/v1/profile/{username}` | `PublicBioLink` allowlist: short ID, title, category. **No destination** (ADR 0029) | filtered out |
| QR code | `GET /api/v1/url/qr/{shortId}` | encodes the **short** URL, so it goes through the redirect | covered by the redirect |
| Email | none today | — | owner notifications arrive with plan PR 9 |

## 3. Every outbound call

Every upstream goes through `Upstreams` with its own read timeout and circuit breaker (ADR 0023), except where noted.

| Purpose | Upstream / client | Timeout | What leaves the process |
|---|---|---|---|
| Known-bad check | Google Safe Browsing (`SafeBrowsingClient`), on create and in the daily re-check (500 URLs per request) | 2 s | **the full URL** |
| AI phishing review | Gemini, then Groq (`LlmIntegrationService.isPhishing`) | 3 s each | **the full URL, query string included** (plan gap 5) |
| Title and category | `MetadataService`: fetches the destination page (`SafeUrlFetcher`, Jsoup), then sends its title and description to the AI (`processMetadata`) | 8 s fetch, 3 s AI | an outbound request **to the user's URL**, and **attacker-controlled page text** in a prompt |
| Profile "roast" | `LlmIntegrationService.roastProfile` | 3 s | public competitive-programming stats |
| Portfolio stats | GitHub, LeetCode, Codeforces, AtCoder, Kenkoooo, and the CodeChef scraper | 3–15 s | public usernames |
| Profile picture | Cloudinary (`CloudinaryService`) | client default | the uploaded image |
| Email | Gmail SMTP (`EmailService`) | — | verification and reset emails |
| Google sign-in | Google token verification (`GoogleAuthConfig`) | client default | the ID token |

**Outbound fetch of user URLs** (`SafeUrlFetcher`): every hop is checked against internal address ranges (ADR 0003),
with size, time and content-type limits. **But the connection re-resolves DNS after the check**, so a hostname that
answers "public" at check time and "internal" at connect time gets through (DNS rebinding; plan gap 4, fixed in PR 1).

## 4. Background work

| Job | Schedule | Notes |
|---|---|---|
| AI review after creation | per new link, in-memory pool (`taskExecutor`, 4 threads) | **Lost on restart** (plan gap 1) |
| Daily Safe Browsing re-check | `03:30 UTC` (`LinkSafetyRecheck`) | keyset pages of active links; flags matches |
| Legacy click sync | every 30 s (`AnalyticsScheduler`) | the analytics pipeline's flags are off |
| Expired-link cleanup | hourly | runs on **every** replica (old roadmap 5.4) |

## 5. Limits everything shares

| Limit | Value | Why it matters for LinkGuard |
|---|---|---|
| Database pool | **2 connections** (Hikari), connect timeout 2 s, socket timeout 5 s | Scan workers must not hold a connection while they wait on a provider (plan §3.4) |
| Database location | Supabase, Sydney; the app was in Central India (120–150 ms per round trip) | Every short transaction costs a round trip |
| Redis | 1 s command timeout, 2 s connect; behind the `RedisGuard` circuit breaker (ADR 0005) | A missing key must mean "read the database", never "allowed" |
| Rate limits (per IP unless noted) | shorten 10/min; import 5/h; password resolve 5/min per link per IP and 100/h per link; reveal 20/h per user; login 10/min; register 5/min; portfolio 30/min; roast 5/h | Re-check requests will need their own quotas (plan PR 7) |
| Hosting target | Render free: 512 MB, 0.1 CPU (planned; see the spike in the implementation plan) | Workers share a tenth of a CPU with redirects |

## 6. The six gaps LinkGuard closes

1. The AI review queue lives in memory and is lost on restart.
2. `status` mixes lifecycle and security.
3. A cached `ACTIVE` entry can outlive a block for up to 24 h if both evictions are lost: there's no version fence.
4. DNS rebinding is open on outbound fetches. **Closed by PR 1** (ADR 0032).
5. The full URL, including any secret in its query string, goes to AI providers.
6. There was no deploy pause switch. **Closed by PR #56** (`PRODUCTION_PAUSED`) and PR #58 (Vercel).
