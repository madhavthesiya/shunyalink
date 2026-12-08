# Load tests

[k6](https://k6.io/) scripts for the redirect hot path. Both default to the local stack
(`docker-compose up`, Nginx on `http://localhost`) and only hit another host when you
pass `BASE_URL` explicitly.

| Script | What it measures |
|---|---|
| `redirect-smoke.js` | One short link under a 20 → 50 VU ramp, with p95 and error-rate thresholds |
| `redirect-top20.js` | Redirects spread across the 20 most-clicked links |
| `redirect-baseline.js` | The reproducible baseline (below): 50 VUs, no think time, a warm hot set or a cold wide set |

## Reproducible baseline

```bash
bash loadtest/baseline/run.sh [label]   # label defaults to the current short commit
```

This starts its own copy of the cluster (`loadtest/baseline/compose.yml`: PostgreSQL, Redis, 3 backend replicas and
nginx). It uses no published ports and no fixed names, so it doesn't collide with your own `docker compose up`, and it
generates throwaway secrets for each run. It then:
- seeds `lt1`…`lt2000`;
- runs k6 **inside the cluster's network**;
- warm: 3 runs over 20 cached links; cold: 3 runs over 2,000 links after a Redis flush;
- writes the k6 summaries, an environment manifest and `results.md` to `loadtest/results/baseline-<label>/`.

No third-party API is called: the AI and Safe Browsing settings are empty, and no coding profile is opened.

Results so far: [the baseline at `576cfcc`](results/baseline-576cfcc/README.md) (2 Dec) and
[before and after LinkGuard](results/matched-2026-12-08/README.md) (8 Dec), which also shows why only builds run back to
back, in both orders, can be compared.

These numbers compare **builds on the same machine**. They are not a production capacity claim: one host runs every
container and k6 too.

```bash
# Local cluster
k6 run -e SHORT_ID=<an-existing-short-id> loadtest/redirect-smoke.js
k6 run loadtest/redirect-top20.js

# Another environment (be deliberate: this is real traffic)
k6 run -e BASE_URL=https://sl.madhavv.me -e SHORT_ID=ce loadtest/redirect-smoke.js
```

`redirect-top20.js` uses short IDs from the original benchmark database; edit `SHORT_IDS`
to match links that exist in yours. Requests use `redirects: 0`, so the numbers are the
redirect latency only, not the destination site's.
