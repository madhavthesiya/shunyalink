# Design system: The chain

*Shunya* means zero. Links are drawn as a chain of zeros, and the orange one is the link that got caught. The owner chose this on
3 Dec 2026, after turning down the plainer "Zero" look; [ADR 0039](../adr/0039-the-home-page-shows-the-real-dashboard.md) records why.

## What ShunyaLink says about itself

A link management and security platform that also shortens links. In order of weight: managing links, LinkGuard, analytics, making
short links, then QR codes, bio pages and coding profiles. No headline is about shortening.

## Logo

Two zeros linked like a chain: *shunya* + link. It takes the text colour.

- In the app: `components/brand/mark.tsx`.
- Everywhere else: `public/icon.svg`, the same drawing. The phone icons and the QR code's centre were rendered from it.

## Colour

| Token | Light | Dark | Use |
|---|---|---|---|
| `paper`, `card` | `#FFFFFF` | `#0C1512`, `#14201B` | Pages and panels |
| `ink`, `ink-soft` | `#10211B`, `#51635B` | `#EEF4F0`, `#A3B5AC` | Text. Never with an opacity modifier |
| `deep` | `#0D3B2E` | same | Big panels, through the `deep` class. Anything on one with its own background uses `surface` |
| `signal` | `#D63A08` | same | With white text. **Blocked, or the one main action on a page** |
| `safe`, `checking`, `blocked` | `-ink` on `-wash` | same | A link's state |
| `peach` | `#F7B690` | same | One supporting band |

## Type and shape

- **Anek Latin** for everything. `display` is for titles. The Devanagari word on the home page is its sibling, cut to one word (3 KB).
- Corners: 10 px for controls, 14 px for panels. No shadows and no gradients.
- Motion only answers something the person did. `prefers-reduced-motion` switches it off everywhere.

## Link states

Always a sign **and** a word, never colour alone (`components/links/link-state.tsx`).

| Word | Backend state |
|---|---|
| Safe | `ALLOWED` |
| Being checked | `PENDING`, `REVIEW` |
| Blocked | `BLOCKED`, or the older `FLAGGED` status |
| Check delayed | `UNKNOWN` |

`LEGACY` links show no state: they haven't been assessed, and the page must not claim they have.

## Product pictures

They are the app's own components with example data (`components/links/`), never screenshots or separate drawings.

## Writing

Sentence case. A button says what happens ("Load it again"). An error says what went wrong and what to do next. The site claims only
what is built.

## Pages not rebuilt yet

Old pages keep their markup and get the look through the tokens and a short "bridge" section in `globals.css`. Each bridge class goes
when the last page using it is rebuilt; U9 deletes what's left. Bio pages keep their owner's colour.
