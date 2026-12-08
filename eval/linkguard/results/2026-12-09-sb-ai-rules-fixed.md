# LinkGuard evaluation run, 2026-12-09: the 8 Dec answers, re-scored after the rule fixes

Rules at commit `1c8f250`. 1068 cases. Safe Browsing: answers recorded. AI: answers recorded. Recorded answers, all cases: Safe Browsing {CLEAR=975, UNSAFE=93}; AI {CLEAR=350, FLAGGED=625, NOT_ASKED=93}, answered by {groq=975}.

Flagged = BLOCKED or REVIEW; abstained = UNKNOWN, or Safe Browsing unreachable. Recall counts an abstention as not caught. Intervals are Wilson 95%. Latency adds the recorded Safe Browsing and AI times to the measured rule time. AI calls are the scans that asked the AI.

## Test split: the headline

| Variant | Adverse caught | Recall (95% CI) | False alarms | False-positive rate (95% CI) | Precision | Abstained | AI calls per scan | ≈ tokens per scan | p95 ms |
|---|---|---|---|---|---|---|---|---|---|
| B: deterministic (Safe Browsing + URL-shape rules) | 87 / 349 | 24.9% (20.7%–29.7%) | 0 / 364 | 0.0% (0.0%–1.0%) | 100.0% | 0 | 0.000 | 0 | 333 |
| A: AI on every link (ai.mode=ALL) | 320 / 349 | 91.7% (88.3%–94.2%) | 160 / 364 | 44.0% (38.9%–49.1%) | 66.7% | 0 | 0.903 | 379 | 1419 |
| C: AI on ambiguous links (ai.mode=AMBIGUOUS) | 137 / 349 | 39.3% (34.3%–44.5%) | 4 / 364 | 1.1% (0.4%–2.8%) | 97.2% | 0 | 0.105 | 44 | 780 |

## Dev split: for tuning, so not evidence

| Variant | Adverse caught | Recall (95% CI) | False alarms | False-positive rate (95% CI) | Precision | Abstained | AI calls per scan | ≈ tokens per scan | p95 ms |
|---|---|---|---|---|---|---|---|---|---|
| B: deterministic (Safe Browsing + URL-shape rules) | 40 / 151 | 26.5% (20.1%–34.0%) | 0 / 136 | 0.0% (0.0%–2.7%) | 100.0% | 0 | 0.000 | 0 | 320 |
| A: AI on every link (ai.mode=ALL) | 136 / 151 | 90.1% (84.3%–93.9%) | 61 / 136 | 44.9% (36.8%–53.2%) | 69.0% | 0 | 0.916 | 385 | 1267 |
| C: AI on ambiguous links (ai.mode=AMBIGUOUS) | 69 / 151 | 45.7% (38.0%–53.6%) | 2 / 136 | 1.5% (0.4%–5.2%) | 97.2% | 0 | 0.171 | 72 | 1073 |

## Synthetic cases: written by the rules' author, so not evidence

| Variant | Adverse caught | Recall (95% CI) | False alarms | False-positive rate (95% CI) | Precision | Abstained | AI calls per scan | ≈ tokens per scan | p95 ms |
|---|---|---|---|---|---|---|---|---|---|
| B: deterministic (Safe Browsing + URL-shape rules) | 24 / 38 | 63.2% (47.3%–76.6%) | 2 / 30 | 6.7% (1.8%–21.3%) | 92.3% | 0 | 0.000 | 0 | 396 |
| A: AI on every link (ai.mode=ALL) | 35 / 38 | 92.1% (79.2%–97.3%) | 9 / 30 | 30.0% (16.7%–47.9%) | 79.5% | 0 | 1.000 | 420 | 2823 |
| C: AI on ambiguous links (ai.mode=AMBIGUOUS) | 29 / 38 | 76.3% (60.8%–87.0%) | 6 / 30 | 20.0% (9.5%–37.3%) | 82.9% | 0 | 0.588 | 247 | 2822 |

## Against B, test split

Paired: the same cases under both variants. McNemar's exact test on the adverse cases they disagree about.

| Variant | Extra catches | Catches lost | McNemar p | Extra false alarms | False alarms removed |
|---|---|---|---|---|---|
| A | 233 | 0 | 0.000 | 160 | 0 |
| C | 50 | 0 | 0.000 | 4 | 0 |

## The value gate

A variant passes against a baseline when, on the test split, its recall is at least 5.0% points higher, McNemar's p is below 0.05, and its false-positive rate is at most 1.0% points higher. Neither AI variant passes. Decision: `ai.mode=OFF`; the AI leaves the scan path and the claims, and the agent (PR 8) isn't built.

## By source (test and dev)

| Source | n | B flagged | A flagged | C flagged |
|---|---|---|---|---|
| phishing-database (adverse) | 250 | 12 (4.8%) | 209 (83.6%) | 37 (14.8%) |
| phishunt (adverse) | 250 | 115 (46.0%) | 247 (98.8%) | 169 (67.6%) |
| tranco-long-tail (benign) | 250 | 0 (0.0%) | 131 (52.4%) | 2 (0.8%) |
| tranco-top-10k (benign) | 250 | 0 (0.0%) | 90 (36.0%) | 4 (1.6%) |

## Adverse cases by where they're hosted (test and dev)

| Hosting | n | B caught | A caught | C caught |
|---|---|---|---|---|
| hosting-platform | 205 | 52 (25.4%) | 177 (86.3%) | 96 (46.8%) |
| ip-address | 4 | 4 (100.0%) | 4 (100.0%) | 4 (100.0%) |
| own-domain | 291 | 71 (24.4%) | 275 (94.5%) | 106 (36.4%) |

## Which rule decided (test and dev)

| Variant | Rule | Adverse | Benign |
|---|---|---|---|
| B | NO_ADVERSE_EVIDENCE | 373 | 500 |
| B | SAFE_BROWSING_MATCH | 93 | 0 |
| B | STRONG_SIGNAL | 25 | 0 |
| B | WEAK_SIGNALS_COMBINED | 9 | 0 |
| A | AI_FLAGGED | 362 | 221 |
| A | NO_ADVERSE_EVIDENCE | 44 | 279 |
| A | SAFE_BROWSING_MATCH | 93 | 0 |
| A | STRONG_SIGNAL | 1 | 0 |
| C | AI_FLAGGED | 112 | 6 |
| C | NO_ADVERSE_EVIDENCE | 294 | 494 |
| C | SAFE_BROWSING_MATCH | 93 | 0 |
| C | STRONG_SIGNAL | 1 | 0 |

## Adverse cases C still misses, by the URL-shape signals they had (test and dev)

What a smarter step (the PR 8 agent) would have to work from.

| Signals | n |
|---|---|
| BRAND_IN_UNRELATED_DOMAIN | 2 |
| CREDENTIAL_WORDS | 1 |
| none | 291 |

## Synthetic cases each variant got wrong

Our own invented URLs, so they can be listed.

- B: `syn-a-16` missed (NO_ADVERSE_EVIDENCE), `syn-a-17` missed (NO_ADVERSE_EVIDENCE), `syn-a-18` missed (NO_ADVERSE_EVIDENCE), `syn-a-19` missed (NO_ADVERSE_EVIDENCE), `syn-a-20` missed (NO_ADVERSE_EVIDENCE), `syn-a-21` missed (NO_ADVERSE_EVIDENCE), `syn-a-28` missed (NO_ADVERSE_EVIDENCE), `syn-a-29` missed (NO_ADVERSE_EVIDENCE), `syn-a-30` missed (NO_ADVERSE_EVIDENCE), `syn-a-31` missed (NO_ADVERSE_EVIDENCE), `syn-a-35` missed (NO_ADVERSE_EVIDENCE), `syn-a-36` missed (NO_ADVERSE_EVIDENCE), `syn-a-37` missed (NO_ADVERSE_EVIDENCE), `syn-a-38` missed (NO_ADVERSE_EVIDENCE), `syn-b-17` false alarm (WEAK_SIGNALS_COMBINED), `syn-b-18` false alarm (STRONG_SIGNAL)
- A: `syn-a-36` missed (NO_ADVERSE_EVIDENCE), `syn-a-37` missed (NO_ADVERSE_EVIDENCE), `syn-a-38` missed (NO_ADVERSE_EVIDENCE), `syn-b-05` false alarm (AI_FLAGGED), `syn-b-09` false alarm (AI_FLAGGED), `syn-b-11` false alarm (AI_FLAGGED), `syn-b-14` false alarm (AI_FLAGGED), `syn-b-15` false alarm (AI_FLAGGED), `syn-b-17` false alarm (WEAK_SIGNALS_COMBINED), `syn-b-18` false alarm (STRONG_SIGNAL), `syn-b-27` false alarm (AI_FLAGGED), `syn-b-28` false alarm (AI_FLAGGED)
- C: `syn-a-19` missed (NO_ADVERSE_EVIDENCE), `syn-a-20` missed (NO_ADVERSE_EVIDENCE), `syn-a-28` missed (NO_ADVERSE_EVIDENCE), `syn-a-29` missed (NO_ADVERSE_EVIDENCE), `syn-a-30` missed (NO_ADVERSE_EVIDENCE), `syn-a-31` missed (NO_ADVERSE_EVIDENCE), `syn-a-36` missed (NO_ADVERSE_EVIDENCE), `syn-a-37` missed (NO_ADVERSE_EVIDENCE), `syn-a-38` missed (NO_ADVERSE_EVIDENCE), `syn-b-09` false alarm (AI_FLAGGED), `syn-b-11` false alarm (AI_FLAGGED), `syn-b-14` false alarm (AI_FLAGGED), `syn-b-15` false alarm (AI_FLAGGED), `syn-b-17` false alarm (WEAK_SIGNALS_COMBINED), `syn-b-18` false alarm (STRONG_SIGNAL)
