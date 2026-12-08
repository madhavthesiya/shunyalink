# ADR 0044: Touch targets for thumbs, and speed changes only when measured

- **Status:** Accepted (6 Dec 2026).
- **Code:** `frontend/app/globals.css` (touch targets), `frontend/app/layout.tsx`, `frontend/app/page.tsx` and
  `frontend/app/dashboard/(app)/layout.tsx` (where the toaster is), `tools/ui-audit/capture.mjs`. Report: `docs/ui/report.md`.

## Context

U9 re-ran U0's measurements. Accessibility and the phone layout already met their targets. Two did not: controls of at least 44 px, and
Lighthouse performance of at least 90 (mobile) on the home and bio pages.

Most controls are 40 px, and the small ones 32 px. That is a deliberate, approved look with a mouse, and well above WCAG AA's 24 px.

Lighthouse on this machine is noisy. Five runs of the same page scored from 49 to 78, and its CPU benchmark changed from 141 to 554
between runs. A near-empty page (`/demo`, 79 elements) scores the same as the home page. So the score is set mostly by React, the Next.js
router and the machine, not by the page.

## Options

For touch targets:

| Option | For | Against |
|---|---|---|
| Make every control 44 px | Simple | Changes the approved look with a mouse, where it isn't needed |
| Fix each component | Precise | A dozen files, and the next component forgets |
| **44 px minimum on touch screens only (`pointer: coarse`)** | One rule; the look with a mouse stays pixel-identical | Desktop sizes and phone sizes differ |

For speed, each idea is measured before it is kept:

| Idea | Measured | Kept? |
|---|---|---|
| Inline the CSS into the page (`experimental.inlineCss`), no render-blocking request | 5 runs each: home first paint 1.9 s → 2.3 s, largest paint 3.6 s → 4.4 s; bio page level. Bigger pages that can't be cached | **No** |
| Load the toaster only where toasts are shown | Exactly 33 KB less JavaScript (9 KB compressed) on login, bio, password and blocked pages; none on home and dashboard | **Yes** |

## Decision

1. **On a touch screen every control is at least 44 px.** A base-layer rule with no specificity, so a component that sets its own minimum
   keeps it. Exceptions: switches (their whole row is the label), the chart's day bars (full-height columns, and the total is written
   out), links inside a sentence, and Google's sign-in button (drawn by Google).
2. **A speed change is kept only if a measurement shows it helps.** JavaScript size is exact. Lighthouse is compared by medians of the
   same setup, and changes within its noise don't count.
3. **The toaster is mounted by the dashboard and the home page**, not by every page. A browser test fails if a public page mounts it.

## Consequences

- With a mouse, 31 of 32 screenshots were pixel-identical, and the 32nd was capture noise: the old code captured twice differs from itself.
- Lighthouse performance stays below 90 locally, and that is reported, not hidden. The next real measurement is on the deployed site
  (PageSpeed Insights) and in PR 12's load tests.
  - *8 Dec 2026:* PageSpeed Insights on the live home page gave performance 100 on mobile and desktop. Mobile accessibility
    was 97: the decorative "शून्य" fell below 3:1 contrast. It is decoration, which WCAG exempts, so it is now drawn from CSS
    (`content: attr(data-word)`) rather than recoloured, and the checkers no longer read it as page text.
- `/cp/@name` downloads 947 KB of JavaScript, mostly its chart library. It is replaced in the rest of U7.
