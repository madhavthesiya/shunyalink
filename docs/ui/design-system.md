# Design system: Zero

*Shunya* means zero. The interface is a black-and-white poster with one signal colour, and the only round thing in it
is the zero. The owner chose this direction on 3 Dec 2026 over five others (plan U1); ADR 0036 records why and how.

## Logo

Two zeros linked like a chain: *shunya* + link. It replaces the four-loop logo and keeps its idea; the owner chose it on 3 Dec
2026. It's always ink on paper, or paper on ink, never the signal colour.

- In the app: `components/brand/mark.tsx`. It takes the text colour.
- Everywhere else: `public/icon.svg`, the same drawing. The phone icons, the share image (`logo-social.png`) and the QR
  code's centre (`backend/src/main/resources/qr-logo.png`) were rendered from it.

## Colour

| Token | Light | Dark | Use |
|---|---|---|---|
| `paper` | `#FFFFFF` | `#0A0A0A` | Every surface |
| `ink` | `#0A0A0A` | `#FFFFFF` | Text, rules, buttons |
| `ink-soft` | `#525252` | `#B8B8B8` | Secondary text. Never with an opacity modifier: that's what failed contrast before |
| `wash` | `#F1F1F1` | `#1F1F1F` | Hover, quiet panels |
| `signal` | `#FF4F00` | `#FF4F00` | A background only, with `signal-ink` (`#0A0A0A`) on top |

**The signal means two things:** the one main action on a page, and *blocked*. Using it for anything else weakens both.
As text on white it has a contrast of about 3:1, so it's never text.

## Type

- **Archivo** for everything. Its width axis does the work of two typefaces:
  - `wordmark`: the widest cut, for the name only;
  - `display`: condensed capitals, for the hero and page titles only;
  - the normal width, in sentence case, for everything people read.
- **IBM Plex Mono** for short links, codes and the main navigation.

## Shape and motion

- Square corners, no shadows, no gradients. Structure comes from rules: 3 px under the header and above the footer, 1 px
  between rows.
- Motion only answers something the person did. `prefers-reduced-motion` switches it off everywhere.
- Focus is one 3 px ink outline, set globally.

## Link states

A state is always a glyph **and** a word, never colour alone.

| Glyph | Word | Backend state |
|---|---|---|
| ● | Safe | `ALLOWED` |
| ◐ | Being checked | `PENDING`, `REVIEW` |
| Ø | Blocked (on the signal) | `BLOCKED` |
| ○ | Check delayed | `UNKNOWN` |

`LEGACY` links show no state: they haven't been assessed, and the page must not claim they have. The glyphs and the
**route row** (a link's last three checks drawn as stops on a line) are built with the screens that have that data (plan
PR 6, U5, PR 7).

## Writing

Sentence case. A button says what happens ("Load it again"). An error says what went wrong and what to do next. The site
claims only what is built and measured.

## Pages not rebuilt yet

Old pages keep their markup and get the new look through the tokens and a short "bridge" section in `globals.css`. Each
bridge class goes when the last page using it is rebuilt; U9 deletes what's left. Bio pages keep their owner's colour.
