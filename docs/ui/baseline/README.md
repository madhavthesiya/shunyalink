# UI baseline before the revamp (plan U0)

**Captured:** 2 Dec 2026, from `d072576`, with `tools/ui-audit` (`stack.sh up`, then `node capture.mjs baseline`).

**Setup:**
- a production build of the frontend on a local stack, with a seeded demo account: 5 links, one password-protected and
  one blocked, a bio page, and a few clicks;
- 12 routes, each at 360 px and 1280 px in light and dark: 48 screenshots in `screens/`;
- axe in both themes at 1280 px, a horizontal-scroll check at 360 px, and Lighthouse (mobile, median of 3) on 4 public
  pages;
- raw data in `results.json`.

U9 re-runs the same tool on the same stack. **The before/after comparison is the point; the absolute numbers are
local.** It's a production build, but served from this machine, not Vercel's CDN.

## Measurements

**Accessibility (axe), violations by impact:**

| Impact | Rule | Count | Where |
|---|---|---|---|
| critical | `button-name`: icon-only buttons with no accessible name | 10 | the show-password toggle on login, register, reset-password and the password page |
| serious | `color-contrast` | 10 | home, dashboard and not-found (light theme) |
| serious | `link-name`: links with no text | 6 | home |
| serious | `svg-img-alt`: chart graphics with no text alternative | 6 | insights |
| moderate | `region` / `landmark-one-main` / `heading-order` / `page-has-heading-one` | 128 | every page: content outside `<main>` and other landmarks |

**360 px (phone):** the **dashboard and insights pages scroll sideways.** The dashboard renders 680 px wide (the
"Export CSV" button overflows); insights renders 454 px wide (the range tabs).

**Lighthouse, mobile, median of 3:**

| Page | Performance | Accessibility | Best practices | SEO | LCP | TBT |
|---|---|---|---|---|---|---|
| Home | 58 | 95 | 96 | 100 | 3.8 s | 1,040 ms |
| Bio profile | 70 | 100 | 96 | 92 | 3.9 s | 775 ms |
| Password page | 74 | 94 | 96 | 100 | 3.2 s | 787 ms |
| Login | 78 | 91 | 96 | 100 | 3.1 s | 601 ms |

Scores vary between runs: an earlier run gave the bio profile 58, not 70. So U9 compares medians from the same setup,
and small differences don't count.

**Client JavaScript:** 28 chunks, 1,710 KB in total (`.next/static/chunks`, uncompressed). About 40 of the 57
`components/ui` files are unused (plan §5B).

## Heuristic review (Nielsen's heuristics, from the screenshots)

Ranked by how much each hurts a first-time visitor or an owner.

1. **The homepage is about 9,400 px tall on a phone,** roughly 12 screens. Two products (short links and a developer
   portfolio) compete for the first screen, and the security story is one card among twelve. *(Aesthetic and
   minimalist design; matches old 7.1.)*
2. **The dashboard leads with creation, not the user's links.** A full form and a large chart come before "Your
   Shortened URLs". Someone returning to manage links scrolls past both every time. The chart's x-axis shows short
   IDs (`j h f d b`), which say nothing. *(Recognition rather than recall; match with the real world.)*
3. **A floating "STATUS: UP" badge** (`SystemStatus` in the root layout) covers form labels: "Lock with Password" on
   desktop, "Expires after" on mobile. It also shows on the public bio page, where visitors don't care about backend
   health. *(Aesthetic and minimalist design; old 6.8.)*
4. **Phone layouts overflow** on the dashboard and insights pages (above).
5. **Security state is barely visible.** A blocked link gets a small red "BLOCKED" tag, with no reason and no next
   step; a password link gets a faint lock. LinkGuard needs a clear status chip and a detail view (plan PR 7).
   *(Visibility of system status.)*
6. **Insights charts:**
   - donut charts with a single slice ("Local/Dev", "Direct") say little;
   - the click-activity axis labels are nearly invisible in dark mode;
   - the short-link domain is hard-coded (`sl.madhavv.me/b`), even locally.

   *(Old 7.5 and 6.8.)*
7. **Icon-only actions** (copy, edit, stats, QR, delete) have no visible labels, and some have no accessible names.
   That's 5 identical-looking icons per row. *(Recognition rather than recall; accessibility.)*

**What already works, and should be kept:**
- the bio page is clean and readable in both themes;
- blocked and password-protected links are visually distinct in the table;
- the mobile dashboard turns table rows into cards;
- no layout shift (CLS 0 everywhere).

## What U9 must show

These are the plan's targets, measured with this same tool:
- 0 critical and 0 serious axe issues on every page;
- no horizontal scroll at 360 px;
- Lighthouse Accessibility ≥ 95 and Performance ≥ 90 (mobile) on the home page and the bio profile, or the miss
  written down;
- less client JavaScript than 1,710 KB.
