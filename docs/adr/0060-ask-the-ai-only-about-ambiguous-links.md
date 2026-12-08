# ADR 0060: The AI is asked only about links with a URL-shape signal

- **Status:** Accepted (9 Dec 2026); its `ai.mode` superseded by [ADR 0061](0061-ai-off-and-a-flag-only-holds-for-review.md) the same day
- **Code:** `app.linkguard.ai.mode=AMBIGUOUS` (`application.properties`, and the default in `LinkScanPipeline`)
- **Evidence:** [evaluation.md](../linkguard/evaluation.md), [results](../../eval/linkguard/results/2026-12-08-sb-ai.md)
- **Follows:** [ADR 0058](0058-evaluate-on-uncommitted-feeds-against-a-fixed-gate.md) (the decision rule, fixed in advance)
- **Plan:** PR 11, step 3; it settles the input to PR 8

## Context

Since 3.4c the scan job asked the AI about every link (`ALL`), "during the transition", until an evaluation said
otherwise. While LinkGuard observes (ADR 0035, rule 5), an AI flag alone blocks a link. The evaluation has now run on
1,068 labelled links with Safe Browsing and the AI. Gemini was overloaded on the night (HTTP 503 "high demand"), so
every AI answer came from Groq (`openai/gpt-oss-20b`), the production fallback.

On the held-out test split (349 phishing links, 364 ordinary sites):

| Variant | Phishing caught | Ordinary sites flagged |
|---|---|---|
| B: Safe Browsing + URL-shape rules | 83 (23.8%) | 1 (0.3%) |
| A: B + the AI on every link (`ALL`) | 320 (91.7%) | 160 (44.0%) |
| C: B + the AI on links with a shape signal (`AMBIGUOUS`) | 129 (37.0%) | 4 (1.1%) |

## Options

1. **Keep `ALL`.** Catches the most phishing. But it flags 44% of ordinary sites, and in observe mode each of those
   flags is a block: nearly every second link a new user shortens would show visitors a warning. It fails the rule's
   false-positive limit by 43 points.
2. **`AMBIGUOUS`.** +13.2 points of recall over B (46 extra catches, none lost, McNemar p < 0.001), +0.8 points of
   false positives (3 extra), and the AI is asked on 9% of scans instead of 90%. It passes all three conditions.
3. **`OFF`.** No AI cost or dependency, but it gives up the 46 catches C makes.

## Decision

Option 2, as the rule fixed in ADR 0058 prescribes: C passes against B and A doesn't. `AMBIGUOUS` is the shipped
setting and the code's default.

## Consequences

- Most phishing still gets through: C misses 63% of held-out phishing links. Almost all of those links have no shape
  signal (316 of the 318 misses across test and dev), so the AI is never asked about them. Re-checks (Safe Browsing
  every 6 hours) are what catches them later. An agent (PR 8) would have to work from almost nothing on those links.
- The measurement is Groq's. Gemini is asked first in production and may answer differently; a Gemini run is a
  follow-up, reported beside this one, not instead of it.
- The 4 false alarms C makes are blocks while LinkGuard observes. An operator can lift a block from Review.
- Links that `ALL` blocked before this change stay blocked: re-checks skip blocked links. They need an operator's look.
- The prompt tells the model "when in doubt, answer true". That is the likely cause of A's false alarms, and a reason
  not to read A's recall as the model's skill.
