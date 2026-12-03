# ADR 0039: The home page shows the real dashboard, in a new look

- **Status:** Accepted (3 Dec 2026). The owner chose it from three concepts. Replaces the look in ADR 0036; its token
  approach stays.
- **Code:** `frontend/components/links/`, `frontend/components/home/`, `frontend/lib/links.ts`, `frontend/app/globals.css`,
  `docs/ui/design-system.md`.

## Context

The first rebuilt home page (the "Zero" poster look) was turned down as too plain, and it sold ShunyaLink as a URL shortener.
The owner wants people to see a link management and security platform that also shortens links. They also want the product
pictures on the home page to match the app.

## Options for the product pictures

| Option | For | Against |
|---|---|---|
| Screenshots | Simple | Out of date after the next change; blurry on some screens; one theme only; unreadable on a phone |
| Drawings made for the home page | Easy to make pretty | They promise a product that doesn't look like that |
| **The app's own components, with example data** | Can't drift from the app; works in both themes, on phones and with a keyboard; visitors can try it | The components may not fetch data themselves; a little more JavaScript on the home page |

## Decision

1. `components/links/` holds the dashboard's screens. They take data in the API's own shape (`UrlStatsResponse`) and never fetch
   it. The home page passes example links. The dashboard will pass real ones (plan U5).
2. The look is "The chain": leaf green, white and one orange. Only the tokens changed, so every page changed with them.
3. The page claims only what works today. The check history, the closer investigation and owner emails join it with plan PRs 7, 8 and 9.
4. Making a short link sits near the end of the page, one click from the top, and needs no account.

## Consequences

- (+) A change to the dashboard's list changes the home page too, and the same tests cover both.
- (+) The quiet days the API leaves out are put back in one place (`everyDay`), so no chart can hide them.
- (−) Until U5, the dashboard itself still has its old layout, so the home page is ahead of it. The live site is paused until go-live,
  so visitors won't see that gap.
- (−) The chain picture adds 34 KB on phones and 88 KB on larger screens.
