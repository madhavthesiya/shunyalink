# LinkGuard evaluation

Does the AI earn its place in a scan, and if so in which mode? Is an agent (plan PR 8) worth building? This page answers
with measurements on labelled links, not impressions. It closes release check 10 and the evidence half of check 5.

**Status, 8 Dec 2026.** The harness, the data and the decision rule are done. The rules-only baseline is measured (below).
The Safe Browsing and AI answers wait for one run with the owner's keys ([how](../../eval/linkguard/README.md)). Until
then, nothing here is a claim about the AI.

## What is compared

Every variant is the real `LinkScanPipeline` and `PolicyV1`. Only `app.linkguard.ai.mode` changes:

| Variant | What it is | `ai.mode` |
|---|---|---|
| A | The AI's one-shot check on every link that Safe Browsing didn't match (production today) | `ALL` |
| B | Deterministic only: Safe Browsing and the URL-shape rules | `OFF` |
| C | B, plus the AI only on links with at least one shape signal | `AMBIGUOUS` |
| D | A bounded agent (plan PR 8) | not built: this evaluation decides whether it should be |

Safe Browsing and the AI are asked once per link, and their answers and timings are recorded. Scoring then replays the
recorded answers through the pipeline in each mode. A and C therefore see the same AI answers and differ only in which
links ask. No link is ever fetched: the pipeline gets a fetcher that finds no landing page.

## The data

| Source | Label | Cases | Licence | Committed? |
|---|---|---|---|---|
| [Tranco](https://tranco-list.eu/) list `648YX`, ranks 1–10,000 | benign | 250 | none stated; built from CC BY, CC BY-SA and CC BY-NC sources | no, cited |
| Tranco, ranks 10,001–1,000,000 | benign | 250 | as above | no, cited |
| [phishunt.io](https://phishunt.io/) feed, 8 Dec | adverse | 250 | CC0 1.0 | no |
| [Phishing.Database](https://github.com/Phishing-Database/Phishing.Database) `phishing-links-ACTIVE.txt` | adverse | 250 | MIT | no |
| [Our own cases](../../eval/linkguard/cases/synthetic.jsonl) | 38 adverse, 30 benign | 68 | ours | yes |

- **Why feed URLs aren't in git.** OpenPhish's terms forbid passing the data on, and URLhaus is not CC0: abuse.ch names
  only three other datasets as CC0, and copies need consent. phishunt's terms call a listing "suspicion, not verdict".
  And a public repo full of live phishing links can be flagged. So `prepare` downloads the lists and samples the cases
  locally, and [`manifest.json`](../../eval/linkguard/manifest.json) records the seed, the sampling rule and each
  file's SHA-256. The feeds change daily, so the hashes prove which files a result came from; a rebuild on another day
  measures a new sample. [ADR 0058](../adr/0058-evaluate-on-uncommitted-feeds-against-a-fixed-gate.md).
- **Sampling.** One URL per registrable domain, so one campaign can't fill the set; http(s) only.
- **Split.** By registrable domain: about 30% dev, 70% test, from a hash of the domain, so no site sits on both sides.
  The test split is the headline. Anything tuned from these results is tuned on dev and checked once on test.
- **Time.** The rules last changed on 5 Dec. The phishunt feed was collected on 8 Dec, so it is newer than the rules.
  Phishing.Database is a historical list, so the rules' author may have seen patterns like these. Each source is also
  reported on its own.
- **Our own cases** are written by the person who wrote the rules. They show what the rules were built for, not how well
  they work, and are never part of the headline.

## How it's scored

Flagged means BLOCKED or REVIEW. Abstained means UNKNOWN, or Safe Browsing couldn't be asked. Recall counts an abstention
as not caught. Every rate comes with its raw counts and a Wilson 95% interval. A against B and C against B are paired
(the same links), so the difference in catches is tested with McNemar's exact test. Latency adds the recorded Safe
Browsing and AI times to the measured rule time. Tokens are estimated: about 420 per AI call (the prompt's length ÷ 4,
plus the link and a one-line reply; thinking tokens aren't counted). The AI runs on free tiers, so the money cost is ₹0;
the token count is what a paid tier would charge for.

## The decision rule, fixed before any AI answer was recorded

A variant **passes** against a baseline when, on the test split:

1. its recall is at least **5 points** higher,
2. McNemar's exact test on the adverse links the two disagree about gives **p < 0.05**, and
3. its false-positive rate is at most **1 point** higher.

Then:

- If neither A nor C passes against B: `ai.mode=OFF`. The AI leaves the scan path and the claims, and the agent (PR 8)
  isn't built.
- If one passes, that mode is used. If both pass, C is used (fewer calls), unless A also passes against C.
- If an AI mode passes, the misses it still has decide whether D is worth building (see the misses table below).

Fixed on 8 Dec 2026, before `collect` ran with keys. Any later change to this rule is written here with the date, and
results are reported under both versions.

## Results so far: the URL-shape rules alone (8 Dec)

Without keys, B is the URL-shape rules only: no Safe Browsing. Full numbers:
[`results/2026-12-08-no-sb-no-ai.md`](../../eval/linkguard/results/2026-12-08-no-sb-no-ai.md).

| Cases | Adverse caught | Recall (95% CI) | False alarms | False-positive rate (95% CI) |
|---|---|---|---|---|
| Test split | 19 of 349 | 5.4% (3.5–8.3%) | 1 of 364 | 0.3% (0.0–1.5%) |
| Dev split | 11 of 151 | 7.3% (4.1–12.6%) | 0 of 136 | 0.0% (0.0–2.7%) |
| Our own cases | 24 of 38 | 63.2% (47.3–76.6%) | 2 of 30 | 6.7% (1.8–21.3%) |

What this says:

1. **Our own cases overstated the rules about twelvefold.** On real phishing the rules catch 1 in 20, not 2 in 3. 380 of
   the 470 missed links (test and dev) had no shape signal at all. They sit on their own unremarkable domains, or on
   hosting platforms (`*.vercel.app`, `*.pages.dev`, `*.square.site`, `*.gitbook.io`, `*.blogspot.com`: 205 of 500), or
   imitate brands the list doesn't have. The list is built around India (banks, UPI apps); the feeds are full of crypto
   wallets, telcos and banks elsewhere.
2. **A brand's name on an unrelated domain is weak on purpose, and so it lets 60 links through**
   (`amazon-order-service.us`). Weak on purpose: fan sites and a brand's own side domains look the same. Whether a
   combination (brand name with a new or cheap domain) should be strong is a question for the dev split.
3. **The rules are precise.** 1 false alarm in 364: a Japanese domain whose name mixes katakana and kanji, which
   `MIXED_SCRIPT_HOST` takes for a homograph attack. Japanese mixes scripts normally, so this is a bug. It goes in a
   follow-up, developed on the dev split, and isn't fixed here, because it was found on test.
4. **phishunt (recent) 10% vs Phishing.Database (historical) 2%.** The recent feed has more brand-lookalike domains.
5. Our own cases also found two false alarms by design: `apple.stackexchange.com` (a brand name as a legitimate
   subdomain) and a deep email-verification hostname with "accounts" and "verify" in it.

So the rules are a cheap, precise first filter, not a detector. Recall has to come from Safe Browsing, the AI, or both.
That is what the keyed run measures.

## Known biases

- **Feeds overlap Google's lists.** Phishing feeds are often built from the same reports that feed Safe Browsing, so B
  will look strong on feed data. A link shortened before anyone reports it is the case LinkGuard exists for, and is
  exactly the one a feed under-represents. Re-checks (plan PR 9) are the answer to that, not this evaluation.
- **Links are judged as strings.** Production also follows a link once and checks the landing site. Shortened and
  redirecting links are under-measured here.
- **Benign links are home pages** (`https://<domain>/`). Real shared links have paths, so the false-positive rate of
  path signals (credential words) is understated. Our own hard benign cases partly cover it.
- **Labels are imperfect.** A feed listing is a suspicion. Tranco's long tail contains some bad domains.
- **One AI answer per link.** Models aren't deterministic; a rerun would change a few answers. Which provider answered
  each one (Gemini first, then Groq) is recorded and reported.

## Next

1. The owner runs `collect` with the keys ([eval README](../../eval/linkguard/README.md)), then `score`.
2. This page gets the A/B/C tables and the decision. The rule above sets `ai.mode`, which ships in its own PR.
3. Release checks 5 and 10 are updated with the result.
