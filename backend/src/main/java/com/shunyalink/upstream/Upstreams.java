package com.shunyalink.upstream;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Every external HTTP service the backend calls, in one place: where it is, how long one call may take, and its
 * circuit breaker. Link previews are not here: they fetch user-supplied URLs through {@code SafeUrlFetcher}, which
 * has its own limits and SSRF checks.
 *
 * <p>Timeouts. Connecting gets 2 s: a TCP and TLS handshake from Azure to these services takes well under 0.5 s.
 * The read timeout covers the whole response, body included, and is set per service:
 * <ul>
 *   <li>3 s for the coding-platform APIs, below the portfolio's 5 s deadline, so a hung call ends and is counted by
 *       its breaker soon after the page has moved on;</li>
 *   <li>5 s for Kenkoooo, which took 2 s to answer even from a home connection (Nov 19); a reply after the
 *       portfolio's deadline still fills the cache for the next view;</li>
 *   <li>10 s for Codeforces, whose {@code user.status} reply lists every submission and can be several MB;</li>
 *   <li>10 s for CodeChef, whose profile page is about 300 KB of HTML (ADR 0057);</li>
 *   <li>3 s for each AI provider, as before: the phishing check runs while a user waits for their short link.</li>
 *   <li>2 s for Google Safe Browsing, which normally answers in well under a second, also while a user waits.</li>
 *   <li>10 s for Resend, which sends email: nobody waits on it, and 10 s is what SMTP had (ADR 0056).</li>
 * </ul>
 */
@Component
public class Upstreams {

    /**
     * One service. {@code followRedirects} is false only for CodeChef, which answers an unknown handle with a redirect to
     * its home page: the caller has to see that redirect (ADR 0057).
     */
    public record Spec(String name, String baseUrl, Duration readTimeout, boolean followRedirects) {
        public Spec(String name, String baseUrl, Duration readTimeout) {
            this(name, baseUrl, readTimeout, true);
        }
    }

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);

    static List<Spec> specs() {
        return List.of(
                new Spec("github", "https://api.github.com", Duration.ofSeconds(3)),
                new Spec("leetcode", "https://leetcode.com", Duration.ofSeconds(3)),
                new Spec("codeforces", "https://codeforces.com", Duration.ofSeconds(10)),
                new Spec("atcoder", "https://atcoder.jp", Duration.ofSeconds(3)),
                new Spec("kenkoooo", "https://kenkoooo.com", Duration.ofSeconds(5)),
                new Spec("codechef", "https://www.codechef.com", Duration.ofSeconds(10), false),
                new Spec("gemini", "https://generativelanguage.googleapis.com", Duration.ofSeconds(3)),
                new Spec("groq", "https://api.groq.com", Duration.ofSeconds(3)),
                new Spec("safebrowsing", "https://safebrowsing.googleapis.com", Duration.ofSeconds(2)),
                new Spec("resend", "https://api.resend.com", Duration.ofSeconds(10)));
    }

    private final Map<String, Upstream> byName = new LinkedHashMap<>();

    @Autowired
    public Upstreams(RestClient.Builder builder, ObjectProvider<MeterRegistry> metrics) {
        this(specs(), withTimeouts(builder), metrics.getIfAvailable(SimpleMeterRegistry::new));
    }

    Upstreams(List<Spec> specs, Function<Spec, RestClient.Builder> clients, MeterRegistry metrics) {
        for (Spec spec : specs) {
            RestClient client = clients.apply(spec).baseUrl(spec.baseUrl()).build();
            byName.put(spec.name(), new Upstream(spec.name(), client, metrics));
        }
    }

    /**
     * One JDK HttpClient (one connection pool) shared by every service that follows redirects, one more for those that
     * don't, and a request factory per service for its read timeout. The JDK client does not tie up a carrier thread
     * while a virtual thread waits on it.
     */
    static Function<Spec, RestClient.Builder> withTimeouts(RestClient.Builder builder) {
        HttpClient following = client(HttpClient.Redirect.NORMAL);
        HttpClient notFollowing = client(HttpClient.Redirect.NEVER);
        return spec -> {
            JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(spec.followRedirects() ? following : notFollowing);
            requests.setReadTimeout(spec.readTimeout());
            return builder.clone().requestFactory(requests);
        };
    }

    private static HttpClient client(HttpClient.Redirect redirects) {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).followRedirects(redirects).build();
    }

    /**
     * For tests: every service's requests go through {@code builder}, for example one bound to a
     * {@code MockRestServiceServer}. Base URLs are the real ones.
     */
    public static Upstreams using(RestClient.Builder builder) {
        return new Upstreams(specs(), spec -> builder.clone(), new SimpleMeterRegistry());
    }

    public Upstream github() { return get("github"); }
    public Upstream leetcode() { return get("leetcode"); }
    public Upstream codeforces() { return get("codeforces"); }
    public Upstream atcoder() { return get("atcoder"); }
    public Upstream kenkoooo() { return get("kenkoooo"); }
    public Upstream codechef() { return get("codechef"); }
    public Upstream gemini() { return get("gemini"); }
    public Upstream groq() { return get("groq"); }
    public Upstream safeBrowsing() { return get("safebrowsing"); }
    public Upstream resend() { return get("resend"); }

    Upstream get(String name) {
        return byName.get(name);
    }
}
