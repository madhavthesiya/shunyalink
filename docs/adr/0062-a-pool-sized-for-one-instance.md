# ADR 0062: A database pool sized for one instance, and logs that say what they saw

- **Status:** Accepted (12 Dec 2026). Replaces the pool size that ADRs 0021, 0031 and 0038 were written against (2).
- **Code:** `spring.datasource.hikari.maximum-pool-size=${DB_POOL_SIZE:4}`; `GlobalExceptionHandler.handleDatabaseDown`,
  `rootMessage`; test `GlobalExceptionHandlerTest`
- **Evidence:** production logs of 12 Dec 2026, about 90 s after a restart

## Context

The pool had 2 connections. The comment beside it gave the reason: 3 replicas on Azure, whose database allowed 10
connections. Neither is true any more. Production is one Render instance, and the database is Supabase, reached through
its session pooler, which on the free plan allows 15 clients.

On 12 Dec, 90 s after a restart, three requests in one second got 503 "ShunyaLink's database isn't answering":

```
HikariPool-1 - Connection is not available, request timed out after 2000ms (total=2, active=2, idle=0, waiting=2)
Database unavailable: CannotCreateTransactionException
```

The database was answering: Flyway, the link re-check (71 links) and the health check all read it within the same
minutes. Two connections were simply not enough for what runs after a start, every query crossing to Sydney: the
re-check, the scan workers (2), the cache warm-up, and a dashboard's first requests. The log line then called it an
outage.

## Options

| Question | Options | Chosen |
|---|---|---|
| How many connections | keep 2; 4; 10 | **4**, changeable with `DB_POOL_SIZE`. A deploy runs the old and the new instance together for a moment: 8 of Supabase's 15. 10 would leave no room for that overlap or for the SQL editor |
| Tell "busy" from "down" in the response | a second message ("busy, retry in a few seconds"); keep one message | **keep one.** Both look the same to the server: every connection in use, none returned within 2 s. A database that stops answering holds its connections exactly like a busy one, which is why `DatabaseOutageIntegrationTest`'s uncached link takes this path. A second message would be a guess |
| What to log | the class name (before); the innermost message; Hikari's own message, else the class | **Hikari's own message, else the class.** Hikari's says how many connections were busy and how many requests waited. A driver's message can quote the values in a query (ADR 0019), so it is never logged |

## Decision

1. The pool has `DB_POOL_SIZE` connections, 4 by default, fixed size (`minimum-idle` equal to the maximum). The
   ignored `idle-timeout` is removed, and with it the "has no effect" warning at startup.
2. A failed database call is logged as "No database answer in time", with the pool's counts when the pool timed out.
   The response is unchanged: 503, `Retry-After: 30`, the same text.

## Consequences

- After a restart, the background jobs and the first visitors share 4 connections instead of 2.
- The locally run cluster (3 replicas) holds 12 connections; local PostgreSQL allows 100.
- The earlier ADRs still say "a 2-connection pool". They are left as written: that was the limit their designs had to
  meet, and the designs still hold with a larger pool. `ScanQueueIntegrationTest` keeps its own 2-connection pools on
  purpose, as the tightest case.
- If Supabase's limit changes, `DB_POOL_SIZE` changes it without a build.
