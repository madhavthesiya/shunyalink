# When LinkGuard misbehaves (operator steps)

Three things can go wrong: a link is blocked that shouldn't be, checks stop finishing, or a block doesn't seem to apply.
Every query here only reads. Run them in Supabase's **SQL editor**. Nothing on this page edits LinkGuard's tables by
hand: the fixes go through the same paths the app uses, so the audit trail stays whole.

## A link is blocked, or held, and shouldn't be

That is a false positive. Decide it in **Review** with a reason, for example "False positive: the college's own login
page". Steps and the API are in [review.md](review.md).

- An **allow** is remembered for that destination: a later check that only has doubts (it would hold the link for
  review) leaves it allowed. A Safe Browsing listing still blocks it, and a new destination is judged afresh.
- If the AI alone flagged it, the verdict says `AI_FLAGGED` and the link is held for review, never blocked (ADR 0061).
  The AI check is off in production, so new verdicts won't say this unless it is switched back on. A link blocked
  with `AI_FLAGGED` before 9 Dec 2026 was blocked under the old rule: decide it in Review.

## Checks stop finishing

**What normally happens:**
- The worker looks for due jobs every 5 seconds. A claimed job has a 2-minute lease.
- A worker that dies loses its job when the lease ends, and another claim picks it up.
- A failed attempt is retried after 30 seconds, then with longer gaps up to 10 minutes. There are three attempts.
- After the last one the job fails. A verdict that is still valid stays; an expired one becomes `UNKNOWN`, never allowed.
- Every link is due for another check 6 hours after its last one. The re-check looks for due links every 5 minutes, 250
  at a time.

So a link that says "being checked" for a few minutes is normal. Act when one stays that way for more than about 15
minutes.

**Look:**

```sql
-- Jobs not finished yet. A QUEUED job long past its run_after means nothing is claiming jobs.
SELECT state, count(*), min(run_after) AS oldest_due, max(attempts) AS most_attempts
FROM link_scan_job WHERE state IN ('QUEUED', 'RUNNING') GROUP BY state;

-- Why jobs failed in the last day (a short code: an exception type or a stage, never a URL)
SELECT failure_code, count(*) FROM link_scan_job
WHERE state = 'FAILED' AND finished_at > now() - interval '1 day' GROUP BY failure_code ORDER BY 2 DESC;

-- Links whose 6-hourly check is more than an hour late
SELECT count(*) FROM urls WHERE next_scan_at < now() - interval '1 hour';
```

**Then, in Render's logs:**

| The log says | What it means | Do this |
|---|---|---|
| `LinkGuard: claiming scan jobs failed` | the worker can't reach the database | check Supabase is up and not paused; the worker retries on its own |
| `Safe Browsing unavailable` or `Re-check stopped: Safe Browsing couldn't be asked` | Google didn't answer; jobs retry, and re-checks come back in 15 minutes | wait; if it lasts hours, check `SAFE_BROWSING_API_KEY` and its quota in Google Cloud |
| `Phishing check unavailable` | neither AI answered (only while the AI check is switched on) | nothing: the AI is advisory, and the other evidence decides |
| `scan job … could not be completed` | one job failed; it is retried | look at `failure_code` above if it repeats |
| nothing from LinkGuard at all, and jobs are due | the instance is asleep or stuck | check `/actuator/health`; restart the service in Render if it doesn't answer |

**For one link:** its owner can press **Check it now** in the link's panel (5 a day per link, 20 per account). An
operator can decide it in Review instead.

## A block doesn't seem to apply

A redirect reads a cached copy of the link from Redis. A block drops that copy at once, but if the drop fails, the copy
is trusted for at most 60 seconds before the database is asked again (ADR 0038). So:

- **Wait a minute** and open the link again, in a private window so the browser's own cache isn't involved.
- **Still redirecting?** Check the database says what you expect:

  ```sql
  SELECT short_id, status, security_state, security_version FROM urls WHERE short_id = 'AbC1234';
  ```

  A blocked link shows `FLAGGED` and `BLOCKED`. If it doesn't, the block never happened: block it in Review.
- **The database says blocked, and the link still redirects after a minute:** PostgreSQL is probably unreachable. While
  it is, cached links keep their last known answer (the README's guarantees table says so). It ends when the database
  is back. To drop one link's copy by hand, delete the key `url:entity:<shortId>` in the Upstash console; the next visit
  reads the database.

Never describe a block as instant: it applies within about a minute while PostgreSQL is up.
