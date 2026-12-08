# ADR 0055: During a database outage, Render checks liveness, cached links stop asking, and the rest answers 503

- **Status:** Accepted (8 Dec 2026)
- **Code:** `RedirectController` (`DATABASE_RETRY`), `GlobalExceptionHandler.handleDatabaseDown`, `application.properties`
  (`management.endpoint.health.probes.enabled`), `SecurityConfig`, `render.yaml` (`healthCheckPath`); test
  `DatabaseOutageIntegrationTest`; measurements in [failures.md](../linkguard/failures.md)
- **Plan:** PR 12, release check 9

## Context

The README promised that while PostgreSQL is down, cached links keep redirecting with their last known answer. A test
that pauses the database (so every query hangs until the driver's 5 s timeout) found three ways that promise broke:

1. **Render would restart the server.** Render checked `/actuator/health`, which includes the database. A server that
   fails its check for 15 s stops getting traffic, and after 60 s Render restarts it. Starting needs the database
   (Flyway), so the restart fails, and the cached links go down along with everything else.
2. **Visitors kept waiting.** A cached link older than a minute claims a 5 s slot to ask the database again. The
   driver's timeout is also 5 s, so during an outage one visitor per link waited up to 5 s, every 5 s, for as long as
   it lasted.
3. **Everything else answered 500**, "An unexpected error occurred", with a stack trace in the log for every request.

## Options

| Question | Options | Chosen |
|---|---|---|
| What Render checks | full health (database included); liveness only; a custom endpoint | **liveness**: Spring Boot's own probe, "this process works" |
| How cached links behave | as before; a per-link longer claim; one back-off for the whole server | **one back-off**: after a failed read, no cached link asks for 15 s |
| What an outage answers | 500; 503 with `Retry-After` | **503** with `Retry-After: 30` and one warning line |

## Decision

1. Render's health check is `/actuator/health/liveness`. `/actuator/health` still includes the database: the uptime
   monitor checks it and emails the owner, and the deploy's smoke test still needs a working database.
2. After a database read fails, a cached link is served from its last known answer without asking again for 15 s. A
   link that isn't cached still asks, since it has nothing else to answer with.
3. Database failures (`DataAccessResourceFailureException`, `CannotCreateTransactionException`, query timeouts)
   answer 503, "ShunyaLink's database isn't answering. Try again in a minute.", with `Retry-After: 30`.

## Consequences

- (+) Measured while the database was down: the first visit to a cached link waits once (about 5 s), and the next ones
  take 11–56 ms. A blocked link stays blocked. Anything else answers 503 in about 2 s.
- (−) **A server whose database is gone for good keeps running.** Render won't restart it. The uptime monitor's email
  is what tells the owner. A restart wouldn't fix a database outage anyway.
- (−) During those 15 s, a block made a moment before can't reach a cached link. It couldn't anyway: the block itself
  needs the database. ADR 0038 already accepts this for the minute a cached entry is trusted.
- (−) The `render.yaml` change takes effect only if the Blueprint syncs. Otherwise the owner sets the health check
  path in Render's dashboard (Settings → Health Checks).
