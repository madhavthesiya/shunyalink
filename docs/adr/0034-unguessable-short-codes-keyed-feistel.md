# ADR 0034: Automatic short codes are a keyed permutation of the id

- **Status:** Accepted (3 Dec 2026; LinkGuard plan PR 2b, old roadmap 3.2; the design was owner-approved on Nov 21).
  Closes threat T13.
- **Code:** `url/FeistelIdEncoder` (replaces `Base62IdEncoder`), `FeistelIdEncoderTest`, and
  `UrlIntegrationTest.linksCreatedInARow_getCodesThatRevealNeitherOrderNorCount`; `app.shortcode.secret` /
  `SHORTCODE_SECRET`.

## Context

Automatic short codes were the database id in base62: three links in a row got `b`, `d`, `f` (the test shows it).
- Anyone could walk every link by counting.
- Each redirect reveals its destination, so every link anyone made, including ones never shared publicly, could be
  listed.
- The codes also leaked how many links exist and how fast they're created.

For a product whose pitch is link security, that's the first thing a reviewer would try.

## Options

| Option | For | Against |
|---|---|---|
| Random codes, checked against the table | Simple | Needs a collision check and a retry on insert; still guessable if too short |
| Hashids-style obfuscation | Short codes | Not designed to resist analysis; the alphabet shuffle is recoverable from samples |
| Encrypt the id with a block cipher (e.g. AES on a 64-bit value) | Strong | Fixed 64- or 128-bit blocks give 11+ character codes |
| **A keyed Feistel permutation over 40 bits, with HMAC-SHA256 as the round function** | A permutation by construction: distinct ids get distinct codes, with no collision check and no retry. 7 characters. Only the key holder can link a code to an id or to its neighbours | We own about 120 lines of crypto-adjacent code, so it must be tested hard |

## Decision

1. **4 Feistel rounds over 40-bit ids,** in two 20-bit halves. The round function is HMAC-SHA256 of
   (secret, round, half), cut to 20 bits. The capacity is 2^40, about 1.1 trillion links.
2. **Exactly 7 characters:** one uppercase letter, then 6 base62 characters. 26 × 62^6 ≥ 2^40, so every id fits.
   **Custom aliases are lowercase** (`ShortenRequest`), so a generated code can never equal one; that holds by
   construction, not by a database lookup.
3. **Old codes stay valid:** they're stored on their links. A base62 code reaches 7 characters only at id 62^6
   (about 57 billion), so old and new codes never meet.
4. **The secret is required:** `SHORTCODE_SECRET`, at least 32 characters. Startup fails without it, because there's
   no silent fallback to guessable codes. Rotating it changes only *new* codes; existing ones are stored.

## Consequences

- (+) Codes reveal neither order nor count. A test shows consecutive ids share a first character only by chance
  (about 1 in 20), and the 200,000 consecutive ids tested never collide.
- (+) It's invertible (`decode`) for tests and tooling, but only with the key.
- (−) **The owner must set `SHORTCODE_SECRET` in production** before go-live, a deploy blocker: startup fails without
  it. Local compose, the load-test cluster and the UI-audit stack now provide one.
- (−) **This is not encryption.** Someone with very many code/id pairs could attempt to analyse a 4-round Feistel
  network with a 20-bit half. The ids are never exposed, so they don't get those pairs; the goal is
  non-enumerability, not secrecy of the id.
- **Rollback:** `576cfcc` resolves the new codes, because they're stored. It would create sequential codes again for
  new links while rolled back, which is documented.
