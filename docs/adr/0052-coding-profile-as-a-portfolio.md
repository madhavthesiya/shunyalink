# ADR 0052: The coding profile is laid out like the coding portfolios people know

- **Status:** Accepted (8 Dec 2026). Supersedes [ADR 0046](0046-coding-profile-as-a-climb.md) points 1 and 5 (the climb, and one colour for difficulty); its other points still hold.
- **Code:** `frontend/components/cp/` (`cp-page.tsx`, `rating-chart.tsx`, `heatmap.tsx`, `profile-actions.tsx`), `frontend/lib/cp.ts`
  (and its tests); the data from `backend/.../cp/Practice.java`, `CodeforcesService`, `LeetCodeService` (PR #110).
- **Design:** the owner approved the portfolio concept on 8 Dec, after judging the climb page "technically not good": the chart
  too big, the links at the very bottom, and a layout unlike the CP portfolio pages students already use.

## Context

The climb (ADR 0046) made one Codeforces chart the whole first screen. A visitor, often a recruiter or a classmate, had to
scroll past it to see the person's other platforms, and the links came last. Students compare their profile with the
portfolio pages they already know: a profile card on one side, a grid of numbers on the other, a year of practice as a
heatmap. A page that breaks that pattern reads as unfinished, not as original.

## Options

| Option | For | Against |
|---|---|---|
| Keep the climb, make it smaller | Small change | Still one platform's chart leading the page, and no picture of practice |
| **A profile card and a grid of cards, as portfolio pages do, in our colours** | Familiar at a glance; every platform is in the first screen; practice and topics shown for the first time | More pieces to build; leaves the distinctive picture behind |
| Copy a known portfolio site closely | Fastest to recognise | Not ours; the owner asked for our theme, not a clone |

## Decision

1. **Who it is on the left, numbers on the right.** The card (picture, name, bio, platforms with links to each public
   profile) shows at once from the profile; the numbers stream in beside it. On a phone the order is card, numbers, then
   the person's links, so the numbers aren't below a long list.
2. **Four tiles: problems solved, contests, active days, longest streak.** Each says where its number comes from. There is
   no "best rating" tile: ratings on different platforms are on different scales, so adding or comparing them would mislead.
3. **A year of practice as a heatmap**, Codeforces and LeetCode submissions added up per UTC day. One green, four steps up
   to the busiest day, its own steps in dark mode. A streak counts as going if today or yesterday had practice.
4. **The rating chart is normal size, one platform at a time** (Codeforces or LeetCode), with Codeforces' rank bands
   behind the line. Pointer and arrow keys still read each contest in a status line, as in ADR 0046.
5. **Contest ratings in one card**, with the distance to the next Codeforces rank as a bar and in words, and a platform
   that didn't answer named in its own row.
6. **LeetCode difficulty as a ring in LeetCode's own green, amber and red**, with the count beside each colour.
   ADR 0046 chose one colour so difficulty wouldn't read as good and bad; but these are the colours every LeetCode user
   already reads as easy, medium and hard, and the numbers carry the meaning, so colour is never the only cue.
7. **Strongest topics** add both platforms' tags under one name ("dp" and "Dynamic Programming" are one topic).
8. **Copy profile link and Share in the header**: sending the page is what most visitors do with it.

## Consequences

- The page has more to show only when a platform gives it something real; every card hides when its data is missing.
- Rating colours are no longer the page's picture, so the page is less distinctive; the person's theme colour in the
  header and the avatar ring keep it theirs.
- The practice, topics, tiles and chart frame are unit-tested; deliberate bugs in the streak and in the blank days before
  the year began were both caught. Browser tests cover both rating tabs by keyboard and pointer, the combined topics, a
  platform that didn't answer, both themes, axe, and no sideways scroll on a phone.
