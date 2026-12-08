# ADR 0054: The session lives in HttpOnly cookies, with a rotating refresh token and a CSRF header

- **Status:** Accepted (8 Dec 2026). All three steps shipped: the backend sets the cookies, the site uses only them, and
  no answer carries a token any more.
- **Code:** `backend/.../auth/SessionService.java`, `RefreshTokens.java`, `security/SessionCookies.java`,
  `JwtAuthenticationFilter.java`, `V26__auth_refresh_token.sql`; `frontend/lib/session.ts`, `lib/api.ts`, `proxy.ts`;
  tests `SessionCookiesIntegrationTest`, `SessionCookiesTest`, `frontend/lib/api.test.ts`, `e2e/session.spec.ts`
- **Plan:** PR 7b (old roadmap 6.4), owner-approved 2 Dec. The owner kept `madhavv.me` on 8 Dec, which this depends on.

## Context

Signing in returns a JWT that lives for 24 hours. The site keeps it in `localStorage` and sends it as a bearer header. Any
script that runs on the page can read `localStorage`: one cross-site scripting bug, or one compromised npm package, and
the token leaves the browser and works anywhere for a day. Signing out blacklists that one token, but a copy already sent
elsewhere can't be told apart from the original. For a product that sells link security, it's the first thing a
reviewer looks at.

The site (`shunyalink.madhavv.me`) and the API (`sl.madhavv.me`) are different hosts on one registrable domain. To a
browser they are the **same site**, so a cookie on `madhavv.me` with `SameSite=Lax` is first-party for both.

## Options

| Option | For | Against |
|---|---|---|
| Keep the bearer token in `localStorage` | Nothing to build; no CSRF exposure | Readable by any script on the page; a 24-hour token can't be recalled once copied |
| Keep the token in memory only | Not in storage | Lost on every reload, so it needs a refresh mechanism anyway, and the page's scripts still hold it |
| One long-lived HttpOnly cookie | Scripts can't read it | A stolen cookie (from a device) stays valid for its whole life; revoking means a server-side list for every request |
| **A 15-minute access token and a rotating refresh token, both HttpOnly cookies, plus a CSRF header** | Scripts can't read either; an access token is useless within 15 minutes; a copied refresh token is detected the first time both copies are used | A new table; a refresh round trip every 15 minutes; cookies bring CSRF, so a header check is needed |
| Route API calls through the site (a Vercel proxy) | Cookies are first-party even without a shared domain | The API would see Vercel's address, not the visitor's: per-IP rate limits need trusted-proxy work; another hop on every call |

## Decision

1. **Three cookies,** all `Secure; SameSite=Lax`, on `madhavv.me`:
   - `sl_access`: the JWT, 15 minutes, HttpOnly, path `/api`, so the redirect path (`/{shortId}`) never receives it and
     stays as fast for a signed-in person as for anyone;
   - `sl_refresh`: 256 random bits, 30 days, HttpOnly, path `/api/v1/auth`, so only refresh and sign-out ever see it;
   - `sl_signed_in`: `1`, readable by scripts and by the site's server. It grants nothing; it lets the site show the
     right menu, and lets the site's server send a signed-out visitor from `/dashboard` to the login page.
   The domain is worked out from `app.frontend-url` and `app.base-url` (their shared parent, at least two labels), so no
   new setting has to be copied to Render. `SESSION_COOKIE_DOMAIN` overrides it.
2. **Refresh tokens rotate, and reuse means theft.** Only a SHA-256 of each refresh token is stored. Each use marks it
   used and issues the next one in the same family. A used token presented again means two parties hold it: the whole
   family is revoked and both must sign in again. **Except within 30 seconds:** two tabs refreshing at the same moment
   both send the same token. The second gets a 409, changes nothing, and simply retries its request; cookies are shared
   between tabs, so it already holds the new ones.
3. **CSRF: a custom header.** A state-changing request that carries the session cookies must also carry
   `X-Requested-By`. A page on another origin can't add a custom header to a cross-origin request without a CORS
   preflight, and CORS only allows the site. `SameSite=Lax` already keeps the cookies off cross-site POSTs; the header
   also covers the other `*.madhavv.me` hosts, which count as the same site. A bearer header needs no such check: a
   browser never sends one by itself.
4. **An access that has run out is said so, even where strangers are welcome.** After 15 minutes the browser stops
   sending `sl_access`. Shortening is open to anyone, so the server would quietly take a logged-in person for a stranger,
   and the link they shortened on the home page would never reach their dashboard. So a request under `/api` (except
   `/api/v1/auth`) that carries `sl_signed_in` but no valid access token gets 401 with
   `WWW-Authenticate: Bearer error="invalid_token"` (RFC 6750; CORS exposes the header). The site renews and asks again.
   It renews on that header only: a wrong link password is a 401 too, and must never sign anyone out. When the session
   can't be renewed, a call anyone may make goes on as a stranger's, and a dashboard call sends the person to log in.
   Calls that find the access expired at the same moment share one renewal, since each refresh token works once.
5. **Revoking.** Sign-out blacklists the access token (header or cookie), revokes the refresh family and clears the three
   cookies. A password reset, or an unverified account taken back through Google, revokes every refresh token of the
   user as well as the existing "issued before" cutoff for access tokens.
6. **Three steps, so each deploy is safe on its own** (the plan's rollback rule, §3.6):
   1. *Backend* (this step): sign-in also sets the cookies; the filter reads a bearer header first, then the cookie; the
      JSON still carries a 24-hour `token`, marked deprecated, so pages already open keep working.
   2. *Site* (shipped with point 4): calls with `credentials: "include"` and the header, renews as point 4 says, keeps
      nothing in `localStorage` and wipes the old token; the site's server (`proxy.ts`) sends a visitor without
      `sl_signed_in` from `/dashboard` to the login page before the page is sent.
   3. *Contract* (shipped once step 2 was live): the `token` left the JSON. A bearer header is still accepted, for
      API clients and the tests, but nothing hands one out any more.

## Consequences

- (+) No script on the page can read a credential. A stolen access token lasts at most 15 minutes; a stolen refresh
  token is caught the first time the owner's browser uses its own copy.
- (+) Sign-out and password resets end sessions on every device, not only the current token.
- (+) Version skew is safe in both directions during step 1: an old page sends a bearer token and gets one back.
- (−) **The site and the API must share a registrable domain.** Moving to the free `vercel.app` and `onrender.com`
  addresses would make the cookies third-party, and browsers block those. That move would need the proxy option above.
- (−) A rollback of the backend past step 1 after step 2 is live signs everyone out until the site is rolled back too.
- (−) Every 15 minutes a signed-in page makes one extra request to renew, and the call that found out is made twice. Expired refresh tokens are deleted when the
  same user next signs in, not by a sweeper.
