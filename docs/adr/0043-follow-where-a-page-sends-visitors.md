# ADR 0043: Follow where a link's page sends its visitors, without opening it

- **Status:** Accepted (5 Dec 2026). Extends ADR 0042.
- **Code:** `url/SafeUrlFetcher.landing`, `safety/scan/LinkScanPipeline.java`, `safety/LinkSafetyRecheck.java`,
  `V23__link_landing_site.sql`.

## Context

ADR 0042 asks Google about a link's address every 6 hours. But the address can stay the same while its page starts redirecting
visitors somewhere else: a clean blog post that later sends everyone to a phishing page. Google only sees the clean address, so
nothing changes. This is the cheapest way to do a bait and switch (threat T1).

## Options

| Option | For | Against |
|---|---|---|
| Open the page with GET and follow its redirects | Sees what a browser sees, apart from scripts | Opening a page can confirm a sign-up, unsubscribe someone or use up a one-time link; downloads a body we don't need |
| **Ask with HEAD and follow `Location` headers** | Never opens the page; no body to download | Misses redirects done by scripts or `<meta refresh>`; a few servers answer HEAD differently |
| Load the page in a headless browser | Sees script redirects too | A browser per link on a free server; a large attack surface for pages we already distrust |

For what a change means:

| Option | For | Against |
|---|---|---|
| A new site blocks the link | Fast | Plenty of good pages redirect: a moved blog, a login wall, a country site |
| **A new site gets the link a full check** | The same rules decide as for a new link; the reason is shown to the owner | A full check costs an AI call; one per change, not one per look |

## Decision

1. **HEAD only, through the SSRF guard on every hop.** At most 6 redirects. The whole chain has one 10-second limit, because socket
   timeouts restart with every byte and a server that drips its answer could hold a thread forever. No answer means "unknown", never
   "changed".
2. **The evidence is about both addresses.** Google is asked about the link and where it leads. Address signals of both are merged by
   code, so one fact counts once. The AI judges the page visitors end up on.
3. **A change of site gets one full check and is never a block by itself.** Each re-check stores the site (registrable domain) the page
   led to. A different site next time enqueues a full check. The reason "It sends visitors on to another site" is shown to the owner.
4. **The starting point.** A new link starts from its own site, so a page that starts redirecting within hours is noticed. A link from
   before LinkGuard starts from wherever it leads today: it has led there for months, and its owner can't appeal yet (PR 10).
5. **Our own short links answer HEAD, and a HEAD is not a click.** Link checkers, ours included, used to get 401 and call every short
   link broken.

## Consequences

- Google is asked about up to two addresses per link, so one free request now covers 250 links instead of 500.
- Redirects done by scripts or `<meta refresh>` are not seen. Neither is a server that shows bots a different answer (cloaking).
- A server that refuses HEAD is treated as the landing page itself.
- Each re-check makes up to 7 HEAD requests per link, 8 links at a time.
