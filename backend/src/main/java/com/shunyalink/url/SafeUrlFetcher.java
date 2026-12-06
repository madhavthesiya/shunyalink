package com.shunyalink.url;

import com.shunyalink.util.InternalAddresses;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpHead;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.util.Timeout;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.charset.Charset;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/**
 * Fetches user-supplied URLs (for link titles) without letting them reach internal services: an
 * SSRF guard. Only http(s) on ports 80/443 to hosts whose every resolved address is public, and
 * redirects are followed manually so each hop is re-validated (a public page redirecting to
 * 169.254.169.254 is the classic bypass).
 *
 * <p>DNS rebinding is closed (ADR 0032): the HTTP client resolves hosts only through {@link GuardedDns},
 * which applies the same address check and hands the connection exactly the addresses it approved. A
 * second lookup can't swap in an internal address between the check and the connect. TLS still
 * verifies the certificate against the hostname, because only name-to-address resolution is replaced.
 * Jsoup only parses the bytes.
 */
@Component
public class SafeUrlFetcher {

    static final int MAX_REDIRECTS = 3;
    private static final int MAX_LANDING_REDIRECTS = 6;
    static final int MAX_BODY_BYTES = 512 * 1024;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    @FunctionalInterface
    interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final Predicate<InetAddress> addressBlocked;
    private final IntPredicate portAllowed;
    private final HostResolver resolver;

    public SafeUrlFetcher() {
        this(InternalAddresses::isInternal, SafeUrlFetcher::isStandardWebPort, InetAddress::getAllByName);
    }

    SafeUrlFetcher(Predicate<InetAddress> addressBlocked, IntPredicate portAllowed, HostResolver resolver) {
        this.addressBlocked = addressBlocked;
        this.portAllowed = portAllowed;
        this.resolver = resolver;
    }

    static boolean isStandardWebPort(int port) {
        return port == -1 || port == 80 || port == 443;
    }

    /**
     * The page at this URL, after its redirects. {@code timeoutMs} limits the whole fetch, not just each wait: socket timeouts
     * restart with every byte, so a server that drips its page would otherwise hold the caller for hours.
     */
    public Document fetch(String url, int timeoutMs) throws IOException {
        FutureTask<Document> task = new FutureTask<>(() -> fetchHops(url, timeoutMs));
        Thread.ofVirtual().start(task);
        try {
            return task.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("Interrupted while fetching a page");
        } catch (TimeoutException e) {
            throw new IOException("No complete page within " + timeoutMs + " ms");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException io) {
                throw io; // BlockedUrlException included, so callers still tell "refused" from "failed"
            }
            throw new IOException(e.getCause());
        } finally {
            task.cancel(true); // interrupting a virtual thread closes the socket it's waiting on
        }
    }

    private Document fetchHops(String url, int timeoutMs) throws IOException {
        URI current = validate(url);
        try (CloseableHttpClient client = newClient(timeoutMs)) {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                URI requested = current;
                HttpGet get = new HttpGet(requested);
                get.setHeader(HttpHeaders.USER_AGENT, USER_AGENT);
                Hop result = client.execute(get, response -> readHop(requested, response));
                if (result.redirect() == null) {
                    return result.document();
                }
                current = validate(resolveRedirect(requested, result.redirect()));
            }
        } catch (GuardedDns.BlockedAddress e) {
            throw new BlockedUrlException(e.getMessage());
        }
        throw new IOException("Too many redirects (max " + MAX_REDIRECTS + ")");
    }

    /**
     * Where a visitor of this URL ends up, after its redirects; empty if that can't be told (the site is down, loops, or leads
     * somewhere internal). Asks with HEAD, so the page is never opened: opening can confirm, unsubscribe or use up a one-time link.
     */
    public Optional<String> landing(String url) {
        return landing(url, Duration.ofSeconds(10));
    }

    /** The limit covers the whole chain. Socket timeouts restart with every byte, so a server that drips its answer could hold us forever. */
    Optional<String> landing(String url, Duration limit) {
        FutureTask<String> task = new FutureTask<>(() -> follow(url));
        Thread.ofVirtual().start(task);
        try {
            return Optional.ofNullable(task.get(limit.toMillis(), TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException unknown) {
            // not an answer, so not a change either
        } finally {
            task.cancel(true); // interrupting a virtual thread closes the socket it's waiting on
        }
        return Optional.empty();
    }

    private String follow(String url) throws IOException {
        URI current = validate(url);
        try (CloseableHttpClient client = newClient(3_000)) {
            for (int hop = 0; hop <= MAX_LANDING_REDIRECTS; hop++) {
                HttpHead head = new HttpHead(current);
                head.setHeader(HttpHeaders.USER_AGENT, USER_AGENT);
                String redirect = client.execute(head, SafeUrlFetcher::redirect);
                if (redirect == null) {
                    return current.toString();
                }
                current = validate(resolveRedirect(current, redirect));
            }
        }
        return null;
    }

    private static String redirect(ClassicHttpResponse response) {
        Header location = response.getFirstHeader(HttpHeaders.LOCATION);
        return response.getCode() >= 300 && response.getCode() < 400 && location != null ? location.getValue() : null;
    }

    /** One response: either a redirect target to validate next, or the parsed page. */
    private record Hop(String redirect, Document document) { }

    private static Hop readHop(URI requested, ClassicHttpResponse response) throws IOException {
        int status = response.getCode();
        String redirect = redirect(response);
        if (redirect != null) {
            return new Hop(redirect, null);
        }
        if (status >= 400) {
            throw new IOException("HTTP " + status + " from " + requested.getHost());
        }
        HttpEntity entity = response.getEntity();
        if (entity == null) {
            return new Hop(null, Document.createShell(requested.toString()));
        }
        ContentType contentType = ContentType.parseLenient(entity.getContentType());
        Charset charset = contentType == null ? null : contentType.getCharset(); // null: jsoup reads <meta charset>
        byte[] body;
        try (InputStream in = entity.getContent()) {
            body = in.readNBytes(MAX_BODY_BYTES); // the rest is never read: a cap, also on decompressed size
        }
        // Always the HTML parser: an "application/xml" response must not let the remote server choose
        // jsoup's XML parser (previews only need HTML metadata; its tree builder had CVE-2026-75140).
        return new Hop(null, Jsoup.parse(new ByteArrayInputStream(body), charset == null ? null : charset.name(),
                requested.toString(), Parser.htmlParser()));
    }

    private CloseableHttpClient newClient(int timeoutMs) {
        Timeout timeout = Timeout.ofMilliseconds(timeoutMs);
        return HttpClients.custom()
                .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(new GuardedDns(resolver, addressBlocked))
                        .setDefaultConnectionConfig(ConnectionConfig.custom()
                                .setConnectTimeout(timeout).setSocketTimeout(timeout).build())
                        .build())
                .setDefaultRequestConfig(RequestConfig.custom().setResponseTimeout(timeout).build())
                .disableRedirectHandling() // each hop is validated above
                .disableCookieManagement()
                .disableAutomaticRetries()
                .disableAuthCaching()
                .build(); // no useSystemProperties(): no proxy from the environment
    }

    /**
     * The only way the HTTP client turns a hostname into addresses. Every address must pass the guard,
     * and the connection gets exactly these, so the checked address is the connected address.
     */
    static final class GuardedDns implements DnsResolver {

        /** An UnknownHostException, because that is what a DnsResolver may throw. */
        static final class BlockedAddress extends UnknownHostException {
            BlockedAddress(String message) {
                super(message);
            }
        }

        private final HostResolver resolver;
        private final Predicate<InetAddress> addressBlocked;

        GuardedDns(HostResolver resolver, Predicate<InetAddress> addressBlocked) {
            this.resolver = resolver;
            this.addressBlocked = addressBlocked;
        }

        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
            InetAddress[] addresses = resolver.resolve(bare);
            for (InetAddress address : addresses) {
                if (addressBlocked.test(address)) {
                    throw new BlockedAddress("URL resolves to an internal address");
                }
            }
            return addresses;
        }

        @Override
        public String resolveCanonicalHostname(String host) {
            return host; // never needed for plain http(s); no reverse lookups
        }
    }

    URI validate(String url) throws BlockedUrlException {
        URI uri;
        try {
            uri = new URI(url).normalize();
        } catch (URISyntaxException e) {
            throw new BlockedUrlException("Malformed URL");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new BlockedUrlException("Only http(s) URLs can be fetched");
        }
        if (uri.getRawUserInfo() != null) {
            throw new BlockedUrlException("URLs with embedded credentials are not fetched");
        }
        if (!portAllowed.test(uri.getPort())) {
            throw new BlockedUrlException("Only standard web ports can be fetched");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BlockedUrlException("URL has no host");
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(host);
        } catch (UnknownHostException e) {
            throw new BlockedUrlException("Host does not resolve");
        }
        for (InetAddress address : addresses) {
            if (addressBlocked.test(address)) {
                throw new BlockedUrlException("URL resolves to an internal address");
            }
        }
        return uri;
    }

    private static String resolveRedirect(URI current, String location) throws IOException {
        try {
            return current.resolve(location).toString();
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid redirect location");
        }
    }
}
