# ADR 0032: Connect only to the address the SSRF guard checked

- **Status:** Accepted (2 Dec 2026; LinkGuard plan PR 1). Closes the DNS-rebinding limitation in ADR 0003 and threat
  T5.
- **Code:** `url/SafeUrlFetcher` (`GuardedDns`, `newClient`), `SafeUrlFetcherTest`, and `httpclient5` in `pom.xml`
  (version managed by Spring Boot).

## Context

`SafeUrlFetcher` fetches user-supplied URLs (link titles today; LinkGuard's scans may later). The guard resolved the
host and rejected internal addresses, but then **jsoup resolved the host again to connect**. An attacker who controls
a domain's DNS can answer "public" to the first lookup and `127.0.0.1` (or a cloud metadata address) to the second.
The guard approves one address, and the connection goes to another: DNS rebinding.

A test reproduces it. The resolver answers `93.184.215.14` at check time and loopback at connect time. **On the old
code the request reached the loopback test server.** A second test showed the connection ignored the guard's resolver
completely.

## Options

| Option | For | Against |
|---|---|---|
| Rewrite the URL to the IP and send `Host:` by hand | No new library | Breaks TLS: SNI and certificate checks would see an IP. Fragile with redirects |
| A custom socket factory under `HttpURLConnection` | JDK only | No supported hook for name resolution, and the system resolver still runs |
| An egress proxy that enforces the policy | Strongest isolation | Another service to run; not available on the free hosts (plan §3.7) |
| **Apache HttpClient 5 with a guarded `DnsResolver`** | A first-class hook: the client resolves hosts **only** through it, and connects to the addresses it returns. TLS still uses the hostname | One dependency (managed by Spring Boot); fetching code rewritten |

## Decision

1. **The guard's resolver is the client's only resolver.** `GuardedDns` resolves the host, rejects the whole host if
   any address is internal, and otherwise returns exactly those addresses for the connection. Checked address =
   connected address.
2. **The existing checks stay:**
   - scheme, port and embedded-credential rules (`validate`), as a fast first check;
   - every redirect hop handled manually and re-validated;
   - a 512 KB body cap, which also bounds decompressed size;
   - the HTML parser forced (the jsoup XML-parser issue, PR #32).
3. **The client does nothing implicit:** no automatic redirects, no cookies, no automatic retries, no auth caching,
   and no proxy taken from the environment.
4. **Jsoup only parses** bytes it is given.
5. `RestClient` users are unaffected: `Upstreams` builds each client on the JDK client explicitly (ADR 0023), so
   adding HttpClient 5 to the classpath doesn't change their transport.

## Consequences

- (+) Rebinding is closed and proven:
  - **red** before the fix (the request reached the internal server);
  - **green** after (`BlockedUrlException`, 0 requests reached it);
  - **mutation:** with the connect-time check disabled, the rebinding test fails.
- (+) TLS is unchanged: certificates are still checked against the hostname, because only name-to-address
  resolution moved.
- (−) **Not covered by an automated test:** TLS hostname verification against a hostile certificate. HttpClient's
  default verifier checks the request hostname, but building a local HTTPS server with a test CA was out of scope
  here. It's noted for the active-fetch work (plan §3.7), which stays off in production.
- (−) A new client per fetch, so no connection reuse. That's fine at this volume (one fetch per new link), and it
  means no pooled connection outlives a DNS change.
