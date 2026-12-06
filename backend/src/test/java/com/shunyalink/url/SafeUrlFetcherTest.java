package com.shunyalink.url;

import com.shunyalink.util.InternalAddresses;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SafeUrlFetcherTest {

    /** Fake DNS so hostname cases don't depend on the network. Literals resolve normally (no lookup). */
    private static final Map<String, String> FAKE_DNS = Map.of(
            "public.example", "93.184.215.14",
            "internal.example", "10.0.0.5",
            "metadata.example", "169.254.169.254");

    private static InetAddress[] fakeResolve(String host) throws UnknownHostException {
        String ip = FAKE_DNS.get(host);
        if (ip != null) {
            return new InetAddress[]{InetAddress.getByName(ip)};
        }
        InetAddress literal = InternalAddresses.parseLiteral(host);
        if (literal != null) {
            return new InetAddress[]{literal};
        }
        if (host.equals("localhost")) {
            return InetAddress.getAllByName("localhost");
        }
        throw new UnknownHostException(host);
    }

    private final SafeUrlFetcher productionPolicy = new SafeUrlFetcher(
            InternalAddresses::isInternal, SafeUrlFetcher::isStandardWebPort, SafeUrlFetcherTest::fakeResolve);

    // ─── URL validation (production policy) ──────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1/",
            "http://localhost:80/admin",
            "http://169.254.169.254/latest/meta-data/",   // cloud instance metadata
            "http://10.0.0.5/",
            "http://[::1]/",
            "http://[::ffff:127.0.0.1]/",
            "http://internal.example/",                   // public-looking name, private address
            "http://metadata.example/",
            "http://0.0.0.0/",
            "file:///etc/passwd",
            "ftp://public.example/",
            "gopher://public.example/",
            "http://public.example:6379/",                // non-web port (e.g. Redis)
            "http://user:pass@public.example/",           // embedded credentials
            "http:///no-host",
            "not a url"
    })
    void validate_rejectsInternalTargetsAndNonWebUrls(String url) {
        assertThatThrownBy(() -> productionPolicy.validate(url)).isInstanceOf(BlockedUrlException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://public.example/page?q=1", "http://public.example:80/", "https://93.184.215.14/"})
    void validate_allowsPublicWebUrls(String url) throws Exception {
        assertThat(productionPolicy.validate(url)).isNotNull();
    }

    // ─── Redirect handling against a real HTTP server ─────────────────

    private HttpServer server;
    private SafeUrlFetcher fetcher;
    private String base;
    private final AtomicInteger pageHits = new AtomicInteger();
    private final java.util.List<String> methods = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/page", exchange -> {
            pageHits.incrementAndGet();
            methods.add(exchange.getRequestMethod());
            if (exchange.getRequestMethod().equals("HEAD")) {
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
                return;
            }
            byte[] body = "<html><head><title>Hello</title></head></html>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        // A page that declares itself XML: the remote server, not us, would choose jsoup's parser
        server.createContext("/xml", exchange -> {
            byte[] body = "<?xml version=\"1.0\"?><feed><title>Feed</title></feed>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/xml");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        redirect("/to-page", "/page");
        redirect("/to-metadata", "http://169.254.169.254/latest/meta-data/");
        redirect("/to-private", "http://10.0.0.5/admin");
        redirect("/loop", "/loop");
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        // Test policy: only the loopback test server itself is exempt, and any port is allowed
        fetcher = new SafeUrlFetcher(a -> InternalAddresses.isInternal(a) && !a.isLoopbackAddress(),
                port -> true, SafeUrlFetcherTest::fakeResolve);
    }

    /** Never opens the page: opening can confirm, unsubscribe or use up a one-time link. */
    @Test
    void landing_followsToTheEnd_withoutOpeningThePage() {
        assertThat(fetcher.landing(base + "/to-page")).contains(base + "/page");
        assertThat(methods).containsExactly("HEAD");
    }

    /** Socket timeouts restart with every byte. Without a limit on the whole chain, this server would hold a scan worker forever. */
    @Test
    void landing_givesUpOnAServerThatDripsItsAnswer() throws Exception {
        try (java.net.ServerSocket dripping = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread server = Thread.ofVirtual().start(() -> {
                try (var socket = dripping.accept()) {
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nX: ".getBytes(StandardCharsets.US_ASCII));
                    while (true) {
                        socket.getOutputStream().write('a');
                        Thread.sleep(50);
                    }
                } catch (IOException | InterruptedException closed) {
                    // the fetcher hung up
                }
            });
            var answer = java.util.concurrent.CompletableFuture.supplyAsync(() -> fetcher.landing(
                    "http://127.0.0.1:" + dripping.getLocalPort() + "/", java.time.Duration.ofSeconds(1)));
            assertThat(answer.get(5, java.util.concurrent.TimeUnit.SECONDS)).isEmpty();
            assertThat(server.join(java.time.Duration.ofSeconds(5))).as("the connection was closed, not left open").isTrue();
        }
    }

    @Test
    void landing_isUnknown_forInternalTargets_loops_andDeadHosts() {
        assertThat(fetcher.landing(base + "/to-metadata")).isEmpty();
        assertThat(fetcher.landing(base + "/to-private")).isEmpty();
        assertThat(fetcher.landing(base + "/loop")).isEmpty();
        assertThat(fetcher.landing("http://nowhere.example/")).isEmpty();
    }

    /** Every hop is checked like the first. Internal addresses are also refused when connecting, but ports and schemes only here. */
    @Test
    void landing_checksEveryHop_notOnlyTheFirst() throws Exception {
        HttpServer other = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        other.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        other.start();
        try {
            String elsewhere = "http://127.0.0.1:" + other.getAddress().getPort() + "/";
            redirect("/to-other-port", elsewhere);
            SafeUrlFetcher onlyThisPort = new SafeUrlFetcher(a -> InternalAddresses.isInternal(a) && !a.isLoopbackAddress(),
                    port -> port == server.getAddress().getPort(), SafeUrlFetcherTest::fakeResolve);

            assertThat(fetcher.landing(base + "/to-other-port")).as("reachable when the port is allowed").contains(elsewhere);
            assertThat(onlyThisPort.landing(base + "/to-other-port")).isEmpty();
        } finally {
            other.stop(0);
        }
    }

    private void redirect(String path, String location) {
        server.createContext(path, exchange -> {
            exchange.getResponseHeaders().add("Location", location);
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void fetch_followsSafeRedirects() throws Exception {
        assertThat(fetcher.fetch(base + "/to-page", 5000).title()).isEqualTo("Hello");
    }

    @Test
    void fetch_alwaysUsesTheHtmlParser_evenWhenTheServerClaimsXml() throws Exception {
        // jsoup's XML tree builder has a memory-exhaustion flaw (CVE-2026-75140), and link previews never
        // need XML, so an attacker-controlled Content-Type must not be able to select that parser.
        var document = fetcher.fetch(base + "/xml", 5000);
        // The HTML parser always builds an <html> root; the XML parser would keep <feed> as the root.
        assertThat(document.child(0).tagName()).isEqualTo("html");
        assertThat(document.selectFirst("title").text()).isEqualTo("Feed"); // content still parsed, as HTML
    }

    @Test
    void fetch_redirectToCloudMetadata_isBlockedBeforeConnecting() {
        assertThatThrownBy(() -> fetcher.fetch(base + "/to-metadata", 5000))
                .isInstanceOf(BlockedUrlException.class);
    }

    @Test
    void fetch_redirectToPrivateNetwork_isBlocked() {
        assertThatThrownBy(() -> fetcher.fetch(base + "/to-private", 5000))
                .isInstanceOf(BlockedUrlException.class);
    }

    // ─── DNS rebinding: the address checked must be the address connected to ─────

    @Test
    void fetch_dnsRebinding_neverConnectsToTheInternalAddress() {
        // An attacker's DNS server answers "public" to the first lookup (the check) and loopback to every
        // later one (the connection). The production address policy applies; only the port is relaxed so
        // the test server's random port is reachable if the guard fails.
        AtomicInteger lookups = new AtomicInteger();
        SafeUrlFetcher guarded = new SafeUrlFetcher(InternalAddresses::isInternal, port -> true,
                host -> lookups.getAndIncrement() == 0
                        ? new InetAddress[]{InetAddress.getByName("93.184.215.14")}
                        : new InetAddress[]{InetAddress.getLoopbackAddress()});
        String rebindingUrl = "http://localhost:" + server.getAddress().getPort() + "/page";

        assertThatThrownBy(() -> guarded.fetch(rebindingUrl, 5000)).isInstanceOf(BlockedUrlException.class);
        assertThat(pageHits).as("requests that reached the internal server").hasValue(0);
    }

    @Test
    void fetch_connectsOnlyToAddressesTheGuardResolved() throws Exception {
        // The connection must use the guard's resolver, not the system's: "only-in-fake-dns.test" exists
        // nowhere but in this resolver, and it points at the (test-allowed) loopback server.
        SafeUrlFetcher viaGuardDns = new SafeUrlFetcher(a -> InternalAddresses.isInternal(a) && !a.isLoopbackAddress(),
                port -> true, host -> host.equals("only-in-fake-dns.test")
                        ? new InetAddress[]{InetAddress.getLoopbackAddress()}
                        : fakeResolve(host));

        var document = viaGuardDns.fetch("http://only-in-fake-dns.test:" + server.getAddress().getPort() + "/page", 5000);

        assertThat(document.title()).isEqualTo("Hello");
        assertThat(pageHits).hasValue(1);
    }

    /**
     * The page's title is read the same way: a server that sends one byte every 50 ms never trips the socket timeout, and the
     * 512 KB cap would take hours to reach. The timeout given is a limit on the whole fetch, and the connection is closed.
     */
    @Test
    void fetch_givesUpOnAServerThatDripsItsPage() throws Exception {
        try (java.net.ServerSocket dripping = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread server = Thread.ofVirtual().start(() -> {
                try (var socket = dripping.accept()) {
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\n\r\n<title>"
                            .getBytes(StandardCharsets.US_ASCII));
                    while (true) {
                        socket.getOutputStream().write('a');
                        Thread.sleep(50);
                    }
                } catch (IOException | InterruptedException closed) {
                    // the fetcher hung up
                }
            });
            SafeUrlFetcher anyPort = new SafeUrlFetcher(a -> false, port -> true, InetAddress::getAllByName);
            long start = System.nanoTime();
            var answer = java.util.concurrent.CompletableFuture.<Object>supplyAsync(() -> {
                try {
                    return anyPort.fetch("http://127.0.0.1:" + dripping.getLocalPort() + "/", 1000);
                } catch (IOException e) {
                    return e;
                }
            });
            assertThat(answer.get(5, java.util.concurrent.TimeUnit.SECONDS)).isInstanceOf(IOException.class);
            assertThat(java.time.Duration.ofNanos(System.nanoTime() - start)).isLessThan(java.time.Duration.ofSeconds(3));
            assertThat(server.join(java.time.Duration.ofSeconds(5))).as("the connection was closed, not left open").isTrue();
        }
    }

    @Test
    void fetch_redirectLoop_stopsAfterTheLimit() {
        assertThatThrownBy(() -> fetcher.fetch(base + "/loop", 5000))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("redirects");
    }
}
