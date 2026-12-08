# LinkGuard evaluation: how to run it

What it measures, and the results: [docs/linkguard/evaluation.md](../../docs/linkguard/evaluation.md).

## Files

| Path | What | In git? |
|---|---|---|
| `cases/synthetic.jsonl` | 68 cases we wrote, labelled adverse or benign | yes |
| `manifest.json` | the seed, the sampling rule, and each downloaded list's licence and SHA-256 | yes |
| `results/*.md` | one report per scoring run: counts only, no feed URLs | yes |
| `data/` | the downloaded lists, the sampled cases, the recorded answers, per-case results | **no**: licences, and live phishing links |
| `keys.env` | your API keys for `collect` | **no** |

No link in any case is ever opened. The lists are downloaded and read; the links in them are only strings.

## The three steps

The runner is `backend/src/test/java/com/shunyalink/safety/scan/LinkGuardEvaluation.java`. The build never runs it.
From `backend/`, in PowerShell (the quotes matter: PowerShell splits `-Da.b=c` at the dot):

```powershell
.\mvnw.cmd -q test "-Dtest=LinkGuardEvaluation" "-Dlinkguard.eval=prepare" "-Djacoco.skip=true"
.\mvnw.cmd -q test "-Dtest=LinkGuardEvaluation" "-Dlinkguard.eval=collect" "-Djacoco.skip=true"
.\mvnw.cmd -q test "-Dtest=LinkGuardEvaluation" "-Dlinkguard.eval=score" "-Djacoco.skip=true"
```

1. **prepare** downloads Tranco, phishunt and Phishing.Database into `data/`, samples 1,000 cases into
   `data/cases.jsonl`, and writes `manifest.json`. Already done on 8 Dec on the owner's laptop; run it again only for
   a new sample (`-Dlinkguard.eval.seed=` changes the draw).
2. **collect** asks Safe Browsing and the AI about each case, once, with the same clients and timeouts as production,
   and appends the answers to `data/evidence.jsonl`. It needs keys (below).
3. **score** replays the recorded answers through the pipeline as variants A, B and C and writes
   `results/<date>-<what ran>.md`. It works without keys: B is then the URL-shape rules alone.

## Keys for collect

Create `eval/linkguard/keys.env` (git-ignored) with the values from Render (Environment tab of `shunyalink-api`). Don't
paste them anywhere else.

```
SAFE_BROWSING_API_KEY=...
GEMINI_API_KEY=...
GROQ_API_KEY=...
# Only if Render sets them; otherwise production's defaults are used
# GEMINI_MODEL=...
# GROQ_MODEL=...
```

Delete the file when the run is finished.

## How long collect takes

About 1,070 links, an AI call for each one Safe Browsing doesn't match, 4.5 seconds apart to stay inside a free tier's
requests per minute: roughly an hour and a half. `-Dlinkguard.eval.pause=6500` slows it down if the AI answers 429.

Free tiers also have a daily cap. Production asks Gemini first and Groq when Gemini fails, and `collect` does the same,
recording which one answered each link. If the AI doesn't answer 10 times in a row, which is a used-up daily quota rather
than its real availability, `collect` stops without recording those 10. Run it again the next day and it carries on
where it stopped. Groq's free tier also caps tokens: about 200,000 a day, roughly 430 questions (measured 8 Dec).

To start the answers over, delete `data/evidence.jsonl`.

## A second set of answers: one provider, or a new prompt

`collect` and `score` take two more options, so a new run never mixes with the 8 Dec answers:

- `"-Dlinkguard.eval.provider=gemini"` (or `groq`) asks only that AI.
- `"-Dlinkguard.eval.label=prompt-v2"` names the set, for example after the prompt changed.

Either one keeps the answers in their own file (`data/evidence-groq-prompt-v2.jsonl`) and reuses the Safe Browsing
answers already in `data/evidence.jsonl`, so the two runs differ only in the AI. Give `score` the same options. A
results file is never overwritten: a second score on the same day gets `-2` on its name.

The AI's re-test (ADR 0061) is exactly this, with the prompt as it is now:

```
.\mvnw.cmd -q test "-Dtest=LinkGuardEvaluation" "-Dlinkguard.eval=collect" "-Dlinkguard.eval.provider=groq" "-Dlinkguard.eval.label=prompt-v2" "-Djacoco.skip=true"
.\mvnw.cmd -q test "-Dtest=LinkGuardEvaluation" "-Dlinkguard.eval=score" "-Dlinkguard.eval.provider=groq" "-Dlinkguard.eval.label=prompt-v2" "-Djacoco.skip=true"
```
