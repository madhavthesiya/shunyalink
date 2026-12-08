# ADR 0057: CodeChef stats come from its profile page over plain HTTP, built to survive a block

- **Status:** Accepted (8 Dec 2026). Replaces the headless-browser scraper described in ADR 0021 and ADR 0023.
- **Code:** `CodeChefService`, `Upstreams` (`codechef`, `Spec.followRedirects`), `RedisConfig` (`codechef-stats`,
  `codechef-last-known`), `frontend/lib/cp.ts` (`asOf`); tests `CodeChefServiceTest`, `UpstreamTest`,
  `PlatformFailuresAreNotCachedTest`, `lib/cp.test.ts`
- **Plan:** the deferred CodeChef item (owner option a)

## Context

CodeChef has no public API. When the coding profile was built (mid-2026), the only way that worked was a separate
Node service driving headless Chromium (Puppeteer) to open the profile page. Since the move to Render's 0.1-CPU free
plan, Chromium can't start in time (spike, Dec 2: 30 s to launch, then a 15 s navigation timeout), so the CodeChef
widget has shown "N/A" for everyone.

What CodeChef answers today (8 Dec 2026):
- `GET https://www.codechef.com/users/<handle>` returns the full profile as server-rendered HTML (about 280 KB):
  rating, stars, highest rating, global rank and problems solved are all in the markup.
- It answers the same from a home connection and from an AWS datacenter (a one-off GitHub Actions probe; 24 requests,
  all answered, no challenge page), with a browser user agent, an honest `ShunyaLink/1.0` one, or none.
- An unknown handle gets `302` to the home page. Handles ignore case, and old ones contain dots (`gennady.korotkevich`).
- `robots.txt` doesn't disallow `/users/`.
- The site is behind Cloudflare. The owner remembers plain requests being blocked when the feature was first built.

## Options

| Question | Options | Chosen |
|---|---|---|
| How to read the stats | keep the headless browser (needs a paid instance); a third-party CodeChef API (another service that scrapes, and can vanish); fetch the page and parse the HTML | **fetch and parse**: one GET, jsoup (already a dependency), no extra service |
| How to tell "no such user" | follow the redirect and look for a profile on the home page; don't follow it | **don't follow it**: the 302 itself is the answer. Following it would make "no profile" and "the layout changed" look the same |
| What to do about a block | nothing (failures aren't cached, so every view asks again); back off; also keep the last numbers | **back off and keep the last numbers**, so a block neither gets worse from our retries nor empties the widget |

## Decision

1. `CodeChefService` GETs the profile page through a `codechef` `Upstream` (10 s read timeout, the page's size, and a
   client that does not follow redirects) and reads it with jsoup. It says who it is:
   `User-Agent: ShunyaLink/1.0 (+<site>)`.
2. A `302` is "no such profile", cached like data. A `200` without a rating or a solved count isn't a profile (a
   challenge page or a redesign), so it counts as a refusal, not as an empty profile.
3. Fewer requests: CodeChef stats are cached for 6 hours (they change after a contest), not 1 hour.
4. After a refusal (`403`, `429`, or a page that isn't a profile), no request goes to CodeChef for 30 minutes, or as
   long as `Retry-After` asks, up to 6 hours. One warning goes to the log.
5. The last stats read for each handle are kept for 30 days. While CodeChef can't be asked, the portfolio shows them
   with `asOf`, and the page labels them ("7 stars, as of 5 Dec"). They are never cached as fresh
   (`@Cacheable(unless = "#result.containsKey('asOf')")`).
6. Handles may contain letters, digits, `_`, `.` and `-`, and must start with a letter or digit, so a handle can't be
   a dot-segment that changes the path.
7. The scraper service is deleted: `scraper/`, its compose service and its settings.

## Consequences

- CodeChef works on the free plan again. There is one fewer service to run, secure (it had its own shared secret) and
  keep up to date (Puppeteer and Chromium).
- The parser depends on CodeChef's markup (`.rating-number`, `.rating-star`, `h3` "Total Problems Solved"). A redesign
  shows up as a logged warning and the last known numbers, not as silently empty stats; the fix is updating the
  selectors, and the test fixture shows exactly what is read.
- A block from Render's addresses is possible at any time. Then visitors see last week's numbers, dated, and the server
  asks at most once per back-off. If a block lasts, the options are the old ones: a paid instance with a browser, or
  showing CodeChef as unavailable.
- Each profile is fetched at most 4 times a day, about 280 KB each. That's polite, and small next to Codeforces' replies.
- The page also embeds the full rating history (`all_rating`). It isn't used yet; it could give CodeChef a line on the
  rating chart later.
- `render.yaml` still lists `SCRAPER_API_KEY`. It is removed in a later PR, because the Blueprint applies `render.yaml`
  on push, before the new image is live.
