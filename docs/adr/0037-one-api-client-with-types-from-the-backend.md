# ADR 0037: One way to call the backend, with types generated from it

- **Status:** Accepted (3 Dec 2026; plan U3).
- **Code:** `frontend/lib/api.ts`, `lib/session.ts`, `lib/api-types.ts` (generated from `frontend/openapi.json`),
  `ApplicationContextWiringTest.theApiDescription_isTheOneTheFrontendsTypesComeFrom`.

## Context

Pages called the backend with 38 separate `fetch` calls, each with its own address, login header and error handling, and
read or wrote the stored login in 46 places. The results differed:
- some pages noticed an expired login and some didn't;
- a proxy's HTML error page could become a JSON parsing error on screen;
- logging out left the last person's profile name in the browser, for whoever used it next.

Response types were written by hand, so nothing failed when the backend changed.

## Options

| Option | For | Against |
|---|---|---|
| Axios, or a generated client | Ready-made | A dependency, or thousands of generated lines, for about 30 simple calls |
| Convert all 38 calls now | Consistent at once | U4–U8 rebuild those pages, so most of the work would be thrown away |
| **One 60-line `api()` function, types from the backend's own API description, and a lint rule** | Small enough to read; new code can't bypass it | The old calls stay until their pages are rebuilt |

## Decision

1. `api()` adds the address and JSON, and turns every failure into an `ApiError` with a message fit to show.
2. **A 401 ends the session only if this call sent the login.** A wrong link password, or a wrong login password, also
   answers 401, and must not log anyone out.
3. `lib/session.ts` is the only code that touches the stored login. Moving it into a cookie (plan PR 7b) changes that file.
   Starting a session first clears everything the last one left.
4. **Types come from the backend.** A backend test fails when `openapi.json` is out of date, and CI fails when the types
   don't match it. Every response field stays optional, because an older backend may not send it.
5. A lint rule blocks `fetch` and `localStorage` in pages and components. The old uses (58, in 15 files) are listed in
   `eslint-suppressions.json`. ESLint fails if a file gains one.
6. **TanStack Query waits for U5.** It belongs with the dashboard's data, which U5 rebuilds; adding it now would leave it
   unused.

## Consequences

- (+) Logging in, signing up and unlocking a link share one tested path: 143 lines became 26.
- (+) An API change that would break a page fails a test in the backend's own pull request.
- (−) Two styles exist until U8. The count of old calls only goes down.
