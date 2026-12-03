# ADR 0042: Every link has a due time, and a block carries its own notice

- **Status:** Accepted (4 Dec 2026). Replaces the daily sweep of ADR 0030.
- **Code:** `safety/LinkSafetyRecheck.java`, `safety/BlockedLinkNotice.java`, `V22__link_monitoring.sql`.

## Context

A page can turn dangerous long after its link was made. Until now one job at 03:30 UTC asked Google Safe Browsing about every link. That
left up to a day between a listing and a block. A server that sleeps when nobody visits (a free Render instance) would also miss the job.
Owners weren't told at all, and a link whose first check never finished was never tried again.

## Options

| Option | For | Against |
|---|---|---|
| Keep the nightly job | Simple | Missed while the server sleeps; up to a day late |
| A due time per link, with tiers (new, popular, quiet) | Fewer checks | Nothing to save: 500 links cost one free request |
| **A due time per link, every 6 hours for all** | Catches up after any outage; one number to explain | A few small writes per link each day |

For the emails:

| Option | For | Against |
|---|---|---|
| Send the email when the block happens | Immediate | A crash or a mail outage loses it; a connection would be held while sending |
| An outbox table | General | A table and its cleanup, for one kind of message |
| **A due time on the blocked link** | Written by the same statement as the block; the same idea as the re-check | Only fits this message |

## Decision

1. **Claiming a link moves its due time 15 minutes ahead** (`FOR UPDATE SKIP LOCKED`). That one write keeps other replicas away, and is
   also the retry after an outage or a crash.
2. **No answer from Google decides nothing.** The links are due again in 15 minutes.
3. **A link whose full check never finished gets another one**, once Google answers again. A link from before LinkGuard isn't judged anew
   by the AI: a mistake would block a link that has worked for months, with no way to appeal yet.
4. **The block and its notice are one statement.** One email covers all of an owner's newly blocked links. It names them by short address
   only, never by destination or title. An owner gets at most 5 a day, and can switch them off.
5. **At least once.** If the server dies between sending and marking, the email is sent twice. That beats never.

## Consequences

- A listed page is blocked about 6 hours after Google lists it at the latest, if the server is awake. A sleeping server checks when it wakes.
- The owner sees when a link was last looked up. Routine looks add no rows to its history.
- Where a link's page redirects isn't followed yet. That is the next step for detecting change.
- An email that can't be delivered is dropped after a day.
