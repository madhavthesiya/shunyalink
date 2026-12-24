# ADR 0064: jjwt's unbounded JWE decompression (CVE-2026-142242) can't be reached here; a test keeps it that way

- **Status:** Accepted (24 Dec 2026).
- **Code:** `JwtService.extractClaims` (unchanged); `JwtServiceTest`.
- **Alert:** Dependabot #70, GHSA-j78m-9g88-c867, high, `io.jsonwebtoken:jjwt-impl` ≤ 0.13.0, no fixed release yet.
  We use 0.12.6.

## Context

The advisory: jjwt decompresses an encrypted token (JWE) without a size limit. Someone who knows the server's public
key can send a few KB that inflate to hundreds of MB and run the JVM out of memory.

ShunyaLink's tokens are signed (JWS) with one HMAC key and never encrypted. Signing doesn't rule out compression,
though: jjwt also supports compressed JWS, and it can decompress unsigned (`alg: none`) tokens when told to. The
question was whether any token from a visitor reaches decompression.

Reading jjwt 0.12.6's `DefaultJwtParser` (the sources jar, checksum checked against Maven Central):

- **JWE:** the parser looks up a decryption key first (`keyLocator.locate`). With only `verifyWith(key)`, the
  builder makes `ConstantKeyLocator(signingKey, null)`, so there is no key, and the token is refused before
  decryption. Decompression comes after decryption.
- **JWS:** with no custom `SigningKeyResolver`, the signature is checked before the payload is read. A compressed JWS
  is decompressed only once its signature has verified with our key, so only someone holding our secret gets there,
  and they could mint any token anyway.
- **Unsigned:** refused on reading the header, as `unsecured()` isn't enabled.

## Options

| Option | For | Against |
|---|---|---|
| Wait for a fixed jjwt, change nothing | No work | Nothing stops a later change (a `decryptWith`, a key locator) from opening the path, unnoticed |
| Switch JWT library (Nimbus JOSE + JWT) | Off the affected code | A rewrite of security code to remove a risk that isn't reachable, with its own chance of mistakes |
| Reject any token with a `zip` header before parsing | Defence in depth | Our own parsing of an untrusted header, done before the library's own checks |
| **Keep jjwt, and pin with tests that nothing reaches decompression without our signature** | No change to working security code; the guarantee is checked on every build | Relies on reading jjwt correctly; the tests are what check that reading |

## Decision

1. **Keep jjwt 0.12.6 and `JwtService` as they are.** Upgrade when a fixed release comes out; Dependabot will open it.
2. **`JwtServiceTest` pins the reading against the real library:**
   - an encrypted zip bomb (1 MB of zeros in a 1,837-character token) is refused with "unable to locate key";
   - a compressed token signed with another key is refused with a `SignatureException`;
   - an unsigned compressed token is refused on its header ("Unsecured JWSs …");
   - controls: a compressed token signed with our key is read, and an ordinary token is valid.
3. **A second bound, not relied on:** a token arrives in a header, and Spring Boot's default request-header limit
   (8 KB, which we don't change) caps what can be sent. DEFLATE inflates by at most about 1,000 to 1, so even an
   unguarded path would see about 8 MB, not hundreds.

## Evidence

- `JwtServiceTest`: 5 tests, all passing against jjwt 0.12.6.
- Mutation checks in a throwaway worktree, 4 of 4 caught:
  - the parser given a key to decrypt with;
  - `unsecured().unsecuredDecompression()` turned on;
  - one key for every header (`keyLocator`);
  - verifying with another key.
  The `unsecuredDecompression` mutant's Maven run died first, with the machine out of memory, so it doesn't count.
  I re-checked it with a small program running the same parser chain on the same jars: with the mutant, the unsigned
  token is decompressed and then refused with a different message ("Unexpected unsecured content JWT."), which the
  test's message check rejects.

## Consequences

- (+) The alert's attack path is shown closed by a test, not only by argument, and stays checked if the parser
  changes.
- (+) No change to authentication code for an unreachable risk.
- (−) If we ever need encrypted tokens (a `decryptWith`), the first test fails on purpose. Then the fix is a size cap
  or a fixed jjwt, not deleting the test.
- (−) The alert stays open until the owner dismisses it with this ADR as the reason, or a fixed release lands.
