# ADR 0058: LinkGuard is evaluated on feed data that stays out of git, against a decision rule fixed in advance

- **Status:** Accepted (8 Dec 2026)
- **Code:** `eval/linkguard/`, `LinkGuardEvaluation` (prepare, collect, score), `LinkGuardEvaluationStatisticsTest`
- **Results:** [docs/linkguard/evaluation.md](../linkguard/evaluation.md)
- **Plan:** PR 11

## Context

Release check 5 says the AI must be justified by an evaluation or removed. That needs labelled links: phishing links from
public feeds, ordinary links from a popular-sites ranking. The plan assumed URLhaus was CC0. It isn't: abuse.ch names only
Feodo Tracker, SSL Blacklist and YARAify as CC0, URLhaus needs an account, and copies need consent. OpenPhish's terms
forbid passing the data on at all. phishunt.io is CC0 but calls a listing "suspicion, not verdict". Phishing.Database is
MIT. Tranco states no licence of its own and is built from CC BY, CC BY-SA and CC BY-NC sources.

Separately, an evaluation run by the person who built the system can be bent without anyone meaning to: run it, dislike
the number, adjust the threshold, run again.

## Options

1. **Commit a sample of feed URLs.** Exactly reproducible. But it needs a licence that allows it for each source, and it
   puts hundreds of live phishing links in a public repo, which can get the repo flagged.
2. **Use only cases we write.** No licence question. But the rules' author writes cases the rules were built for: on
   this project they overstated the rules' recall about twelvefold (63% against 5%).
3. **Keep feed data local; commit the recipe and the proof.** A runner downloads the lists and samples with a fixed seed.
   A committed manifest records each file's licence and SHA-256. Committed results hold counts only.

## Decision

Option 3. Only our own cases and the manifest are committed. Feed lists, sampled cases and recorded answers stay in a
git-ignored `data/` folder. A per-source table in the evaluation names every source and licence, and only phishunt
(CC0) and Phishing.Database (MIT) are used for adverse links.

The decision rule is fixed and written down before any AI answer is recorded: a 5-point recall gain, McNemar p < 0.05,
and at most 1 point more false positives, on the test split. A later change is dated and reported under both rules. The
split is by registrable domain, so one site is never on both sides, and anything tuned is tuned on dev.

Safe Browsing and the AI are asked once per link, and scoring replays the recorded answers through the real pipeline in
each mode. The expensive part runs once, scoring is free to repeat, and A and C see identical AI answers.

## Consequences

- Anyone can rerun the method, but the feeds change daily, so another day's run measures a different sample. The hashes
  show which files a reported result came from, not how to get them back.
- No result can be traced to a feed URL in public. The per-case file that can trace them stays on the owner's laptop.
- Phishing links are only strings: the runner gives the pipeline a fetcher that never fetches.
- The first, keyless run already paid for itself: it showed the rules are a precise filter with 5% recall, and found a
  false alarm on ordinary Japanese domains (`MIXED_SCRIPT_HOST`).
