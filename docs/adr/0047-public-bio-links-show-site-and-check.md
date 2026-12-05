# ADR 0047: A public bio link shows the site it goes to, and when it was last checked

- **Status:** Accepted (6 Dec 2026). Amends [ADR 0029](0029-public-responses-are-allowlists.md).
- **Code:** `url/PublicBioLink.java` (moved from `auth/`), `DbUrlService.getPublicBioLinks`, `UrlStatsResponse.lastCheckedAt`;
  `frontend/components/bio/bio-page.tsx`, `frontend/lib/links.ts` (`siteOf`, `checkedAgo`, `asPublic`),
  `frontend/lib/colour.ts` (`contrast`, `markOn`).
- **Design:** the owner chose concept A, "Your chain", on 6 Dec: the links hang on a chain drawn from the logo's rings.

## Context

A visitor to a bio page saw a list of titles. Each one pointed to a short link, so nothing said where it went before the
click. ShunyaLink checks every link, at creation and again every six hours, and drops a link from the page if it turns
dangerous. The page showed none of that, though it's the product's main promise.

ADR 0029 made the public links an allowlist of `shortId`, `title` and `category`. The full destination had bypassed
the password: anyone could read a protected link's address from the public API. Any new field needs a decision.

## Options

| Option | For | Against |
|---|---|---|
| Keep titles only | Nothing new is public | Visitors can't tell where a link goes; the safety checks stay invisible |
| The full destination of links with no password | Says the most | Paths carry private things: document IDs, unlisted pages, tokens in query strings |
| **The site only (the host), never for a password link; and when the last check found it fine** | Says where a link goes, and that it was checked | A host is newly public: a link to an unlisted site now names that site |

## Decision

1. **`PublicBioLink` gains `site` and `checkedAt`.** It stays an allowlist, and `PublicBioLink.of` decides every field
   in one place. It moved to the `url` package, beside the link entity it reads.
2. **`site` is the host only:** lower case, without `www.`. It is null for a password link (the password protects the
   whole destination, the host included), and null if the address can't be read.
3. **`checkedAt` is the last check's time, only if that check found the link fine** (`ALLOWED`). While a link is being
   checked, in review, delayed, or never checked (`LEGACY`), the page claims nothing.
4. **The owner's link list gains `lastCheckedAt`** whatever the check found, so the editor's preview shows exactly what
   visitors will see. The preview derives `site` and `checkedAt` by the same rules (`asPublic` in `lib/links.ts`).
5. **The chain is drawn in the owner's colour only where it stands out from the page.** That means 3:1, what WCAG
   asks of graphics, measured in each theme. Otherwise it takes the text colour: a pale yellow vanishes on white, and
   a dark green vanishes in the dark theme.

## Why the host may be public

Whoever clicks a link with no password sees its host in the address bar a moment later. Showing it before the click
moves that moment earlier, so a visitor can decide whether to go. The private parts of an address live in the path and
the query, and those stay behind the short link. A password still hides everything, the host included.

## Evidence

- `DbUrlServiceTest`: a public link shows only its site, never the path, and nothing for a password link. It gives a
  check time only if that check found it fine. The owner sees the last check whatever it found.
- `PublicProfileIntegrationTest`, against a real database:
  - a password link's destination, host included, is nowhere in the response;
  - a link with no password shows `open.example`, and neither `salary-notes` nor `id=42` from its path.
- Front end: `siteOf`, `asPublic`, `checkedAgo` and `markOn` are unit-tested. Browser tests cover the site, the check
  time, "Needs a password", no check time for a link not yet found fine, and the coding-profile card. Axe passes in
  both themes for a dark and a pale colour, and no phone scrolls sideways.
- Mutation checks: the backend tests caught 4 of 4 (path kept; `www.` kept; site shown for a password link; check time
  shown for a pending link).

## Consequences

- (+) Visitors see where each link goes, and that it was checked and when. The bio page now shows what ShunyaLink does.
- (+) What a public link shows is decided in one function on the server and mirrored in one on the client, each with
  tests on the same examples.
- (−) A link to an unlisted site reveals its host. A password hides it, and the preview shows the owner what visitors
  will read.
- (−) Two copies of the host rule, Java and TypeScript. If they drift, only the preview is wrong: visitors always get
  the server's.
- "Checked 2 hours ago" is computed when the page is rendered. The page isn't cached, so it is as fresh as the visit.
