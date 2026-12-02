# Redirect baseline at `576cfcc` (LinkGuard's rollback target)

Measured on 2 Dec 2026 with `bash loadtest/baseline/run.sh 576cfcc`, from `2047e65`. That commit's backend tree is
identical to `576cfcc` (see `manifest.txt`). The raw k6 summaries are `warm-*.json` and `cold-*.json`, and the table is
`results.md`.

**What these numbers are:**
- the local cluster (3 backend replicas behind nginx, PostgreSQL 16, Redis 7), with every container and k6 on one
  machine (Docker VM: 18 CPUs, 8 GB);
- 50 virtual users with no think time, which is close to saturating this cluster;
- **a reference for comparing builds on the same machine.** It is not production capacity: production is one instance
  on a much smaller host, with the database in another region.

| | Requests/s (3 runs) | p50 ms | p95 ms | p99 ms | Failed |
|---|---|---|---|---|---|
| Warm: 20 links, all cached | 1,074 / 1,127 / 1,242 | 31–36 | 79–103 | 124–169 | 0 of 214,744 |
| Cold: 2,000 links, Redis flushed first | 855 / 961 / 990 | 36–44 | 110–137 | 214–267 | 0 of 172,335 |

**Reading it:**
- Cache misses cost about 15–20% throughput and add about 20–30 ms at p95. Expected: each first visit to a link reads
  PostgreSQL.
- **Run-to-run spread is about ±8%.** A later build must differ by more than that before we call it a change. The plan's
  guardrail (at most 10% p95 or throughput regression on warm redirects, PR 12) is measured against these medians:
  1,127 requests/s and 93.5 ms p95.

**Method notes:**
- **The first attempt used a 15 s warm-up and was discarded.** Its first warm run reached only 414 requests/s, against
  1,128 two minutes later: the JIT hadn't finished compiling. The warm-up is now 60 s.
- **Open question:** a maximum of about 2.2 s appears in 5 of the 6 runs. That is a periodic stall, not load-dependent
  latency. Candidates are the legacy click sync (every 30 s) and a GC pause. It's investigated in PR 12 and isn't
  hidden here.
