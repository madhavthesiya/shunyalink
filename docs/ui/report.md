# UI revamp: before and after (plan U9)

**Measured:** 5–6 Dec 2026 with `tools/ui-audit`, on the same local stack and seeded demo account as the U0 baseline
(`docs/ui/baseline/`). Raw data: `docs/ui/u9-start/results.json` (the revamp alone, before U9's fixes) and `docs/ui/u9/` (after U9,
with screenshots). The tool was then upgraded (Lighthouse 12.3 → 13.7, Playwright 1.49 → 1.65, axe 4.10 → 4.14) to clear its
Dependabot alerts, so **the numbers below come from the old versions**, the same as the baseline. Later runs start a new series.

## Targets

| Target (plan U9) | U0 baseline | After the revamp | After U9 | Met? |
|---|---|---|---|---|
| 0 critical and 0 serious axe issues | 10 critical, 22 serious | 0, 0 | 0, 0 | **Yes** |
| Moderate axe issues (landmarks) | 128 | 36 | **0** | Yes |
| No sideways scroll at 360 px | 2 pages scroll | none | none | **Yes** |
| Lighthouse accessibility ≥ 95, home and bio | 95, 100 | 97, 100 | 97, 100 | **Yes** |
| Tap targets ≥ 44 px | not measured | most controls 40 px | 44 px on touch screens, with stated exceptions | **Yes** |
| Reduced motion respected | not measured | nothing moves | nothing moves | **Yes** |
| Less client JavaScript than 1,710 KB | 1,710 KB | 1,443 KB | 1,476 KB in all files; per page, below | **Yes** |
| Lighthouse performance ≥ 90 (mobile), home and bio | 58, 70 | 60, 79 | 58, 60 | **No** |

The baseline covered 12 pages. The bio editor and the account page are new, so they are measured from "after the revamp" on.

## What U9 changed

- **Touch targets.** On a touch screen every control is at least 44 px (`app/globals.css`, ADR 0044). With a mouse the approved
  look is unchanged: 31 of 32 screenshots were pixel-identical, and the 32nd differs only by capture noise (the old code captured twice
  differs from itself). Exceptions:
  - switches: the whole row is their label;
  - the chart's day bars: full-height columns, and the total is written above them;
  - "Create an account": it sits inside a sentence;
  - Google's sign-in button: Google draws it, at 40 px.
- **Landmarks.** The home page's headline and demo are now inside `<main>`, the bio page's "Made with ShunyaLink" is in a `<footer>`,
  and the old coding-profile page has a `<main>`.
- **Less JavaScript on public pages.** The toaster is mounted only where toasts are shown, the dashboard and the home page's demo.
  A browser test fails if a public page mounts it again.

| Page (first visit) | Before | After |
|---|---|---|
| Home | 589 KB (180 KB gzip) | 589 KB (181 KB gzip) |
| Log in | 563 KB (171) | 530 KB (162) |
| Bio page | 549 KB (166) | 516 KB (157) |
| Password page | 555 KB (169) | 522 KB (160) |
| Blocked page | 549 KB (166) | 516 KB (157) |
| Dashboard | 664 KB (205) | 664 KB (205) |
| Coding profile (old page) | 979 KB (278) | 947 KB (269) |

The total of all files grew by 33 KB, because the toaster's code now sits in two page bundles instead of a shared one. What a visitor
downloads, above, is what counts.

## Why performance misses 90, and what was tried

Lighthouse medians from 3 runs (5 for the experiments):

| Page | Baseline | After the revamp | After U9 |
|---|---|---|---|
| Home | 58 | 60 | 58 |
| Bio profile | 70 | 79 | 60 |
| Password page | 74 | 73 | 70 |
| Log in | 78 | 69 | 69 |

**These differences are noise, not regressions.**
- Five runs of the same home page scored from 49 to 78.
- Lighthouse's CPU benchmark for this machine ranged from 141 to 554 between runs.
- Total blocking time rose on every page in the last run, including log in, which only lost code.

**The score is set by the framework and the machine, not by the page:**
- A near-empty page (`/demo`, 79 elements) scores 57–70, the same as the home page.
- A trace of a page with one heading and one paragraph spends 0.4–0.6 s on layout here, because Chrome on Windows loads its fonts
  for each new profile.
- About 380 KB of every page is React DOM and the Next.js router.

**Tried and rejected:** inlining the CSS (`experimental.inlineCss`). It removes the render-blocking stylesheet, but over 5 runs the
home page's first paint went from 1.9 s to 2.3 s and its largest paint from 3.6 s to 4.4 s, and the bio page didn't change. It would
also make every page bigger and uncacheable (ADR 0044).

**Next measurements:**
- PageSpeed Insights on the deployed site (PR 14): Google's hardware, and the same for every run.
- k6 for redirect speed (PR 12).

## Found, not fixed here

- The old coding-profile page (`/cp/@name`) loads 947 KB of JavaScript, mostly its chart library. Its floating "Back to Bio" button
  covers the "Roast me" button on a phone. The page is rebuilt in the rest of U7.
- Two browser tests (log in, and the email link) open `/login`, which loads Google's sign-in script. Under load they take 6–14 s
  against a 30 s limit, and once timed out locally. They passed 6 of 6 when run again.
- The usability test with 3–5 people (optional, the owner's) hasn't been repeated yet.
