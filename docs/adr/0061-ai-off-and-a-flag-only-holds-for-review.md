# ADR 0061: The AI is off, and when it comes back its flag only holds a link for review

- **Status:** Accepted (9 Dec 2026). Supersedes the `ai.mode` part of [ADR 0060](0060-ask-the-ai-only-about-ambiguous-links.md)
- **Code:** `app.linkguard.ai.mode=OFF`; `PolicyV1` (`AI_FLAGGED` → REVIEW in every mode)
- **Evidence:** [evaluation.md](../linkguard/evaluation.md), [results after the rule fixes](../../eval/linkguard/results/2026-12-09-sb-ai-rules-fixed.md)
- **Plan:** PR 11 follow-up; PR 8 stays unbuilt

## Context

ADR 0060 switched the AI to links with a URL-shape signal, because that variant (C) passed the decision rule fixed
in ADR 0058 against Safe Browsing and the rules alone (B). The next day two rule fixes landed: a Japanese domain was no
longer a false alarm, and 21 brands were added from the dev split. Re-scored on the same recorded answers:

| Held-out test split | Before the fixes | After |
|---|---|---|
| B: phishing caught / ordinary sites flagged | 23.8% / 1 of 364 | 24.9% / 0 of 364 |
| C: phishing caught / ordinary sites flagged | 37.0% / 4 of 364 | 39.3% / 4 of 364 |
| C's false-alarm rise over B (limit 1.0 point) | 0.8 | **1.1** |

C didn't get worse; B lost its one false alarm, so C's own four now count in full. By the rule, C no longer passes.

Separately, while LinkGuard observes, an AI flag *blocked* a link (ADR 0035, rule 5, a transitional choice). Products
that do this for a living don't block on a model's opinion: Google reported a phishing classifier wrongly flagging
about 1 site in 10,000, and called 3% too high to use without review; Microsoft SmartScreen blocks known phishing and
only warns on suspicious pages. C's 1.1% would be about a hundred times the first figure, as blocks.

## Options

1. **Keep C** and record that it misses the limit by one link. Keeps 14 points of recall, but bends the rule the first
   time it says no, which is what fixing it in advance was meant to prevent.
2. **Undo the Japanese fix** so C passes again. Keeps a known bug to pass a test. Rejected.
3. **Turn the AI off now; when it comes back, its flag only holds a link for review.** Follows the rule, and matches
   how blocking and warning are separated elsewhere.

## Decision

Option 3.

- `app.linkguard.ai.mode=OFF`, in the properties and as the code's default. Safe Browsing and the URL-shape rules
  decide alone (24.9% caught, no false alarms on the test split).
- `PolicyV1`: `AI_FLAGGED` is REVIEW in every enforcement mode. Only Safe Browsing or an operator blocks.
- The AI comes back only through a re-test that is fixed before its answers exist: a prompt without "when in doubt,
  answer true", asked again (`-Dlinkguard.eval.provider` keeps those answers apart), judged by the same rule.

## Consequences

- The live site catches less phishing than it did yesterday; it also never blocks a link on a model's guess.
- Tests keep the AI path running (`application-test.properties` sets `AMBIGUOUS`), so it can be switched back on.
- The rule fixes' test-split numbers are a little flattering: the brands came from dev, but the Japanese bug was found
  on test. The evaluation page says so.
- The interview story is the rule held, not the number: written first, followed when it was inconvenient.
