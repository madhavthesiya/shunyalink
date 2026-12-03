# ADR 0040: Undo a delete by waiting, and let a library keep the dashboard's data fresh

- **Status:** Accepted (3 Dec 2026).
- **Code:** `frontend/hooks/use-links.ts`, `frontend/app/dashboard/(app)/`, `frontend/e2e/dashboard.spec.ts`.

## Context

The dashboard was one 666-line component. It asked for the whole page of links, the profile and the bio links on every key typed into
the search box, polled every 5 seconds even in a hidden tab, and asked "Are you sure?" before each delete.

People click through "Are you sure?" without reading it. An undo helps the person who has just made a mistake. But the backend deletes
a link for good.

## Options

| Option | For | Against |
|---|---|---|
| "Are you sure?" | Simple | People click through it |
| Soft delete on the server | Survives a crash; allows a trash folder | Every query that reads links must skip deleted ones, including the redirect. Forget it once and a deleted link works again |
| **Wait in the browser, then delete** | No backend change | A deleted link still works for a few seconds |

## Decision

1. **A delete waits 6 seconds in the browser.** The link leaves the screen at once, with an Undo button. Only then is the request sent.
   If the page closes earlier, it is sent at that moment with `keepalive`, which lets it outlive the page.
2. **TanStack Query holds the server's data** (announced in ADR 0037). It cancels outdated searches, stops polling in a hidden tab, and
   shares one copy between screens. The list refreshes every 30 seconds, or every 5 while a link is being checked.

## Consequences

- A deleted link still redirects for up to 6 seconds.
- If the browser crashes in those 6 seconds, the link stays. That is the safer mistake.
- The dashboard loads one more library. Public pages don't.
