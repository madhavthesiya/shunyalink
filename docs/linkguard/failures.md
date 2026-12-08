# What happens when something fails, and how long things take

Release checks 8 and 9 (plan PR 12). Every row names the test that proves it. Times were measured on one laptop with
PostgreSQL and Redis in Docker (Testcontainers), on 8 Dec 2026. They show the work each step does. They are not
production latencies: in production the database is in Sydney and the server in Singapore, so every query also crosses
that distance.

## A page that turns bad (check 8)

From the moment Google lists the page, until visitors are stopped and the owner is emailed:

| Stage | What makes it wait | Worst case in production | Measured work (three runs, ms after Google lists the page) |
|---|---|---|---|
| Found | each link is re-checked every 6 h (±10%), and the re-check looks for due links every 5 min | about 6 h 40 min | 20–22 ms, the block included |
| Blocked, and visitors stopped | nothing: the same run blocks it and drops the cached redirect | the same moment; at most 60 s more if dropping the cache failed (ADR 0038) | 58–65 ms |
| Owner emailed | owners' emails go out every minute | about 1 min more, plus Gmail | 88–117 ms |

So the slow part is the schedule, by design: one free Safe Browsing request covers 250 links, and every link gets the
same interval. Once a page is found, visitors are stopped at once and its owner is told within about a minute. A
person can also press "Check it now", or report the link, to have it checked at once.

**Test:** `LinkSafetyRecheckIntegrationTest.aPageThatTurnsBad_timed_fromGoogleListingIt_toVisitorsStopped_andItsOwnerEmailed`.
It prints the times (`LINK-TURNS-BAD`).

## PostgreSQL down (check 9)

The worst way for it to fail is a database that stops answering, rather than one that refuses connections. The test
pauses the container, so every query waits until the driver gives up (2 s to connect, 5 s to read).

| | Before PR 12 | Now | Measured while it was down |
|---|---|---|---|
| A link people use (cached) | worked, but one visitor per link waited up to 5 s every 5 s, for as long as the outage lasted | works; the first visit waits once, then no visit asks the database for 15 s | first visit 5,256 ms; the next 7: 11–56 ms |
| A blocked link (cached) | stayed blocked | stays blocked | 9 ms |
| A link that isn't cached, shortening, anything else | 500 "An unexpected error occurred", and a stack trace in the log per request | 503 "ShunyaLink's database isn't answering. Try again in a minute.", with `Retry-After: 30` and one log line | 2,112 ms (link), 2,559 ms (shorten) |
| `/actuator/health` | 503 | 503, so the uptime monitor emails the owner | 2,488 ms |
| What Render checks | `/actuator/health`. Render stops routing to a server that fails it for 15 s, and restarts it after 60 s. The restart can't finish without the database, so the cached redirects would go down too | `/actuator/health/liveness`: "this process works", without the database | 21 ms, 200 |
| When it comes back | worked | works without a restart, within seconds | |

A block made in the minute before the outage may not reach a cached link until the database is back: the last known
answer is all the server has. That trade is written down in ADR 0038.

**Test:** `DatabaseOutageIntegrationTest` (prints `DATABASE-OUTAGE`). Three mutations, each caught by its own assertion:
no back-off, no 503, no liveness probe.

## The other failures (check 9), already covered

| Failure | What happens | Test |
|---|---|---|
| Redis hangs | redirects read PostgreSQL and stay fast; clicks are written off the request thread | `RedisOutageIntegrationTest`, `RateLimiterOutageIntegrationTest` |
| Redis down at startup | the server starts anyway | `StartupWithoutRedisIntegrationTest` |
| Safe Browsing can't be asked | nothing is decided; the links are due again in 15 minutes; never "allowed" | `LinkSafetyRecheckIntegrationTest`, `SafeBrowsingClientTest` |
| The AI is down | recorded; the other checks decide | `LinkScanPipelineTest` |
| A worker dies mid-check | its lease runs out and another takes the job | `ScanQueueIntegrationTest` |
| Gmail fails | the email is tried again, for a day | `LinkSafetyRecheckIntegrationTest` |
