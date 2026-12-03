# ADR 0035: Policy v1: deterministic first-match rules decide, and the AI is advisory

- **Status:** Accepted (3 Dec 2026; LinkGuard plan PR 5).
- **Code:** `safety/scan/UrlShapeSignals`, `UrlSignal`, `PolicyV1`, `LinkScanPipeline` (the scan stage, replacing PR
  4's `AiPhishingStage`), and `safety/LinkSafetyCheck.assess` (the creation-time half).
- **Tests:** `UrlShapeSignalsTest` (32: phishing shapes, and the legitimate URLs that must stay quiet), `PolicyV1Test`
  (a table of every rule, conflicts and missing evidence), `LinkScanPipelineTest`, `LinkSafetyCheckTest`, and
  `LinkSafetyIntegrationTest.aBrandLookalike_isHeldForReviewAtCreation…` (red on the old code: `PENDING`).

## Context

Until now a link's verdict came from two sources:
- Safe Browsing, *before* creation, which refuses listed URLs;
- one AI call per link *after* it, which blocks if the model says "phishing".

Three problems follow from that:
- **Nothing explains a verdict.** A blocked link carries no rule and no evidence, so it can't be reviewed or appealed,
  and an owner can't be told why (threat T10).
- **The model decides alone.** That contradicts ADR 0033, under which a model alone never blocks. It is also the
  costliest and least reliable source: providers retire models, and outages happened.
- **Obvious shapes wait for the AI.** A brand lookalike like `paypa1-secure.com`, a raw IP address or the `@` trick
  are recognisable from the string, in microseconds.

## Options

| Option | For | Against |
|---|---|---|
| Keep the AI as the decider | Already there | Unexplainable verdicts; outages decide; cost per link |
| A scoring model (weighted signals summed against a threshold) | Flexible | Opaque: "0.73 > 0.7" doesn't tell an owner what to fix. The weights are guesses without labelled data, and we have none yet (the evaluation is PR 11) |
| A third-party URL-reputation API on top of Safe Browsing | More coverage | Another quota and key, and still no explanation for *our* decision |
| **Ordered, first-match rules over named evidence** | Every verdict names its rule and cites evidence IDs. Each rule is one line in a table test. Deterministic: same input, same answer | Hand-written rules miss what they don't describe. So the AI stays in, as advisory evidence |

## Decision

1. **The evidence:**
   - Safe Browsing (`MATCH`, `NO_MATCH`, `UNAVAILABLE` or `DISABLED`);
   - URL-shape signals, each `STRONG` or `WEAK`;
   - the AI's opinion (`FLAGGED`, `CLEAR`, `UNAVAILABLE` or `NOT_ASKED`).
2. **The shape signals.** They're computed from the string alone, with lenient parsing (a URL we can't parse
   produces no signal, never a false alarm), and registrable domains come from the public suffix list (Guava):
   - **Strong:**
     - `BRAND_LOOKALIKE`: a homoglyph, or a one-edit typo, of a curated brand on a domain the brand doesn't own.
       Typo matching applies only to names of 6 letters or more, so `apply` doesn't match `apple`;
     - `BRAND_IN_SUBDOMAIN`;
     - `MIXED_SCRIPT_HOST`;
     - `USERINFO_IN_URL`;
     - `IP_LITERAL_HOST`, including the integer and hex forms.
   - **Weak:**
     - `CREDENTIAL_WORDS`;
     - `DEEP_SUBDOMAINS`;
     - `SHORTENER_DESTINATION`;
     - `PUNYCODE_HOST`, since a single-script IDN is legitimate;
     - `BRAND_IN_UNRELATED_DOMAIN`.
   - A brand's own domains are exempt from both the brand checks and the credential-word check.
3. **The rules, first match wins:**

   | Rule | Verdict |
   |---|---|
   | `SAFE_BROWSING_MATCH` | BLOCKED |
   | `AI_FLAGGED` | the setting `app.linkguard.policy.ai-flag-outcome` |
   | `STRONG_SIGNAL` | REVIEW |
   | `REPUTATION_UNAVAILABLE` | UNKNOWN |
   | `WEAK_SIGNALS_COMBINED` (two or more) | REVIEW |
   | `NO_ADVERSE_EVIDENCE` | ALLOWED for 24 h |

4. **The AI is advisory.** An unavailable AI is recorded (`AI_UNAVAILABLE`) but doesn't stop a verdict the other
   evidence supports.
   - This reverses PR 4's "AI outage → retry → UNKNOWN". There the AI was the *only* evidence, so no verdict was
     possible without it.
   - Safe Browsing is the source we can't do without: if it's unavailable, the job retries, and the link ends UNKNOWN.
5. **The transitional AI outcome.** `AI_FLAGGED` → BLOCKED for now, because REVIEW isn't enforced on redirects until
   PR 6. Setting it to REVIEW now would let visitors through links that 3.4c blocked. PR 6 switches the setting to
   REVIEW, and the code refuses any other value.
6. **Two halves:**
   - **At creation** (`LinkSafetyCheck.assess`): Safe Browsing plus shape, without the AI. A listed URL is refused;
     any other link starts with the policy's provisional verdict. A clean link starts ALLOWED and works at once.
   - **In the scan job:** the same rules plus the AI (`app.linkguard.ai.mode`, `ALL` during the transition). The job's
     result is the recorded, explained verdict.
7. **The stored evidence:** facts per evidence ID (`safe_browsing`, `ai`, `shape.<code>`), the rule, and the IDs it
   cites. It never holds the URL. A test checks that every cited ID is present.

## Consequences

- (+) Every published verdict answers "why": a rule plus evidence IDs. That's the basis for the owner's security
  panel (PR 7) and operator review (PR 10).
- (+) Lookalikes are held for review the moment they're created, by a rule, with no AI call.
- (+) An AI outage no longer blocks anything or retries pointlessly.
- (−) **The creation-time verdict is provisional and not stored as a result.** The job records the full verdict
  moments later. If the worker is down, a link can sit ALLOWED (24 h) with no result row until a worker runs. That
  matches how links behaved before LinkGuard, and it's documented here.
- (−) **The brand list is hand-curated** (16 brands that people in India are phished with), and typo matching has
  false positives at the edges, such as a fan site one letter off. Those are REVIEW, not BLOCKED, and the tests pin
  down the known legitimate cases. PR 11's evaluation measures the precision.
- (−) Safe Browsing is called twice for a new link: before creation, and in its job. That's far inside the free
  quota, and the second answer can catch a URL listed in between.
- **Rollback:** no schema change. `576cfcc` ignores the states and still blocks `FLAGGED` links.
