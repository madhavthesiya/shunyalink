# ADR 0041: Owners see why a link was blocked, not the evidence behind it

- **Status:** Accepted (4 Dec 2026).
- **Code:** `safety/LinkSecurityController.java`, `ScanJobRepository.securityOf`, `UrlRepository.block`, `frontend/lib/reasons.ts`,
  `frontend/components/links/check-list.tsx`.

## Context

LinkGuard stored a reason with every check, but an owner saw only "Blocked". And the most common block of an older link, the daily Safe
Browsing re-check, stored no reason at all.

An owner can also be an attacker who makes links on purpose (threat model, boundary 2). Whatever explains a block to an honest owner
explains it to them too.

## Options

| Option | For | Against |
|---|---|---|
| Only the state | Tells an attacker nothing | An honest owner can't tell a mistake from a real danger |
| **The state and fixed reasons** | Useful in one sentence; nothing to leak | An attacker learns which rule matched |
| The stored evidence | Complete | Shows thresholds and provider details, and ties the page to the stored format |

## Decision

1. **The API sends reason codes, and the page puts them into words.** A code the page doesn't know is left out. The rules are public in
   this repository anyway, so the codes reveal nothing new.
2. **A block and its reason are one SQL statement.** The daily re-check can't block a link without leaving its explanation.
3. **The state and "a check is running" are read together.** Read separately, a check that finishes in between looks finished with the old
   state, and the page, which then stops asking, would keep showing it.
4. **A new check is limited** to 5 a day per link and 20 per account, because each one costs an AI call. Asking while a check is waiting
   or running changes nothing and costs nothing. The limits live in Redis and fail open (ADR 0005); the queue still allows only one
   waiting check per link.
5. **The label says "No issues", not "Safe".** A check can only say what it didn't find.

## Consequences

- The API returns the latest 20 checks, without pages. Routine re-checks (ADR 0042) aren't in that list, so it stays short.
- A blocked link can't be unblocked by its owner. That needs a person's decision (PR 10).
- Links blocked before this change have no reason on record.
