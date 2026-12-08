# Redirects before and after LinkGuard (8 Dec 2026)

**Question:** what does LinkGuard cost a redirect? It added a security state to every cached link, a check that a cached
entry is less than 60 s old, and one decision (`VisitorGate`) on every visit.

**Builds:** `576cfcc`, the last release before LinkGuard and its rollback target, and `543a631`, `main` after the dashboard
work (PR #112). Same harness for both: `loadtest/baseline/run.sh` from `543a631`, copied into a worktree of `576cfcc` (the
harness was written after that commit).

**Method:** as in [the baseline](../baseline-576cfcc/README.md): 3 backend replicas behind nginx, PostgreSQL and Redis on one
laptop (Docker VM with 18 CPUs and 8 GB), k6 in the same network, 50 virtual users without think time, 60 s per run. Warm: 20
links that stay cached, after an unrecorded 60 s warm-up. Cold: 2,000 links after a Redis flush. Every link is plain (no
password, no expiry); on `543a631` they are `LEGACY` links, which the gate lets through, as it does `ALLOWED` ones.

Two rounds, in opposite orders: round 1 ran `543a631` then `576cfcc`; round 2 ran `576cfcc` then `543a631`.

## Result

Round 2, medians of 3 runs:

| | 576cfcc | 543a631 | Change |
|---|---:|---:|---:|
| Warm, requests/s | 1,704 | 1,686 | −1.1% |
| Warm, p95 | 53.1 ms | 53.7 ms | +1.1% |
| Cold, requests/s | 1,346 | 1,413 | +5.0% |
| Cold, p95 | 69.2 ms | 69.3 ms | +0.1% |

No measurable cost: every difference is smaller than the spread between runs of the same build, and inside the plan's
guardrail (at most 10% worse on warm redirects). No request failed in any run.

| Run | 576cfcc req/s | p95 ms | 543a631 req/s | p95 ms |
|---|---:|---:|---:|---:|
| warm-1 | 1,704 | 54.8 | 1,669 | 54.2 |
| warm-2 | 1,701 | 53.1 | 1,686 | 53.7 |
| warm-3 | 1,889 | 45.4 | 1,746 | 50.6 |
| cold-1 | 1,346 | 69.2 | 1,349 | 70.9 |
| cold-2 | 1,468 | 66.6 | 1,413 | 69.3 |
| cold-3 | 1,345 | 70.7 | 1,417 | 66.2 |

## Round 1, and why it isn't the result

| | 576cfcc | 543a631 |
|---|---:|---:|
| Warm, requests/s (median) | 1,458 | 957 |
| Warm, p95 (median) | 66.5 ms | 100.1 ms |
| Cold, requests/s (median) | 1,360 | 954 |
| Cold, p95 (median) | 69.4 ms | 106.6 ms |

Taken alone, round 1 says LinkGuard costs a third of the throughput. It doesn't hold up:

- `543a631` ran first, starting a few minutes after the other applications on the laptop were closed, and got faster through its
  own runs: warm 644, 957, then 1,207 requests/s; cold 952, 954, then 1,376. A cost in the code would be there in every run.
- Run second, in round 2, the same build matched `576cfcc`.
- `576cfcc` itself scored 1,458 (round 1) and 1,704 (round 2) on warm runs the same morning, and 1,127 on 2 Dec. The machine's
  state moves these numbers by up to half; only runs made back to back, in both orders, can be compared.

What slowed the first ten minutes is not known. It is recorded rather than dropped.

## What else was seen

- **A slow request of 2.3–3.3 s in every run, in both builds** (the `max` column of each `results.md`), as on 2 Dec. It isn't
  LinkGuard's, and it isn't explained yet.
- **A replica failed to start in round 2.** Three replicas starting on an empty database raced to create Flyway's history
  table; one lost and exited. It was started again by hand 13 minutes later, before the warm-up, and the harness now restarts
  a replica that exits (`restart: on-failure`). Production runs one instance, so it can't meet this race.
- **The machine wasn't empty.** An idle IDE's Java language server stayed open throughout, and during round 2's `576cfcc`
  runs a few files were read and two were written. CPU load before the runs was 0%.

## Files

`round1-543a631/`, `round1-576cfcc/`, `round2-576cfcc/`, `round2-543a631/`: each has the k6 summary and log of every run, the
environment (`manifest.txt`) and its table (`results.md`). In the `576cfcc` manifests, "backend tree differs from 576cfcc: no"
is the check that the right build ran.
