# ADR 0036: One design language through tokens, with old pages restyled by a bridge

- **Status:** Accepted (3 Dec 2026; plan U2). The owner chose the direction (U1).
  The look was replaced the same day (ADR 0039); the token approach stays.
- **Code:** `frontend/app/globals.css`, `components/header.tsx`, `components/footer.tsx`, `components/ui/`,
  `docs/ui/design-system.md`.

## Context

The frontend had a violet SaaS look built from shared classes (`glass-card`, `btn-glow`, `text-gradient`) plus about 120
hard-coded colours. The revamp replaces every page, one PR at a time. Until it's finished, rebuilt and old pages appear
side by side.

## Options

| Option | For | Against |
|---|---|---|
| A long-lived branch, switched over at the end | No mixed look | Weeks of merge conflicts, and nothing ships or gets tested until the end |
| Restyle page by page, leaving the old ones violet | Simple | Two brands on one site for weeks |
| A new UI library | Ready-made components | It brings its own look, which is the opposite of the goal, plus a migration |
| **New tokens under the existing component names, and a small bridge for the old classes** | Every page changes at once, with no page edits; Radix keeps its accessibility work | The bridge is temporary code that must be deleted |

## Decision

1. Keep Tailwind 4 and Radix. No new UI library.
2. The design lives in five tokens (`paper`, `ink`, `ink-soft`, `wash`, `signal`). Component roles such as `primary` point
   at them, so dark mode is only a swap of the first four.
3. The old shared classes get new values in one marked section of `globals.css`, and U9 deletes it.
4. The theme follows the device by default. It used to be always dark.
5. There's **no root `loading.tsx`.** It would start streaming the response before the page knows whether the address
   exists, and a real 404 would become a 200.

## Consequences

- (+) Measured on 7 pages, in both themes, at 360 px and 1280 px: **0 serious or critical axe issues**, and no page
  scrolls sideways (the phone dashboard did, by 320 px).
- (+) Unknown addresses answer 404. They reached the profile route and answered 200.
- (−) Some old sections still show hard-coded colours, mainly the home page's feature cards, until U4–U8 rebuild them.
- (−) An automated scan can't see everything. A white switch on white passed axe and was only found by looking at
  screenshots, so each UI PR includes a look at both themes.
