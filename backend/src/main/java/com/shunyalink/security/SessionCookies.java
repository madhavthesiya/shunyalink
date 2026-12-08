package com.shunyalink.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;

/**
 * The session's three cookies (ADR 0054), and the one place that names them.
 * <ul>
 *   <li>{@value #ACCESS}: the access token. HttpOnly, path {@code /api}: sent to the API and never to a redirect, so the
 *       redirect path stays as fast for signed-in people as for anyone.</li>
 *   <li>{@value #REFRESH}: the refresh token. HttpOnly, path {@code /api/v1/auth}: only refresh and sign-out ever see it.</li>
 *   <li>{@value #SIGNED_IN}: "1", readable by the site's scripts and server. Not a secret and grants nothing: it lets the
 *       site show the right menu and send signed-out visitors from {@code /dashboard} to the login page.</li>
 * </ul>
 * All are {@code Secure; SameSite=Lax}, on the domain the site and the API share ({@code madhavv.me}), so the site's
 * server can see them too. State-changing requests that rely on them must also send {@value #CSRF_HEADER}.
 */
@Component
public class SessionCookies {

    public static final String ACCESS = "sl_access";
    public static final String REFRESH = "sl_refresh";
    public static final String SIGNED_IN = "sl_signed_in";
    /** Any value. A page on another site can't add a custom header to a request here: CORS refuses it first. */
    public static final String CSRF_HEADER = "X-Requested-By";

    private final String domain;

    public SessionCookies(@Value("${app.session.cookie-domain:}") String configured,
                          @Value("${app.frontend-url}") String frontendUrl,
                          @Value("${app.base-url}") String apiUrl) {
        this.domain = StringUtils.hasText(configured) ? configured.trim() : sharedDomain(host(frontendUrl), host(apiUrl));
    }

    /** The cookie domain, or null for host-only cookies (local development, or a site and an API with nothing in common). */
    public String domain() { return domain; }

    /** {@code shunyalink.madhavv.me} and {@code sl.madhavv.me} share {@code madhavv.me}; one label alone (localhost) is no domain. */
    static String sharedDomain(String a, String b) {
        if (a == null || b == null) {
            return null;
        }
        String[] x = a.toLowerCase().split("\\.");
        String[] y = b.toLowerCase().split("\\.");
        int shared = 0;
        while (shared < Math.min(x.length, y.length) && x[x.length - 1 - shared].equals(y[y.length - 1 - shared])) {
            shared++;
        }
        if (shared < 2 || a.matches("[0-9.]+")) {
            return null;
        }
        return String.join(".", Arrays.copyOfRange(x, x.length - shared, x.length));
    }

    public String header(String name, String value, String path, Duration maxAge, boolean httpOnly) {
        ResponseCookie.ResponseCookieBuilder cookie = ResponseCookie.from(name, value)
                .path(path).maxAge(maxAge).httpOnly(httpOnly).secure(true).sameSite("Lax");
        if (domain != null) {
            cookie.domain(domain);
        }
        return cookie.build().toString();
    }

    /** The headers that make the browser forget all three. */
    public String[] clearing() {
        return new String[] {
                header(ACCESS, "", "/api", Duration.ZERO, true),
                header(REFRESH, "", "/api/v1/auth", Duration.ZERO, true),
                header(SIGNED_IN, "", "/", Duration.ZERO, false),
        };
    }

    public static String read(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        return Arrays.stream(cookies).filter(c -> name.equals(c.getName())).map(Cookie::getValue)
                .filter(StringUtils::hasText).findFirst().orElse(null);
    }

    private static String host(String url) {
        try {
            return Objects.requireNonNull(URI.create(url.trim()).getHost());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
