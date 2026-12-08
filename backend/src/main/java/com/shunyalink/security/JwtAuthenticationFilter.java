package com.shunyalink.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Who is calling. The token comes from an {@code Authorization: Bearer} header (API clients, and pages loaded before ADR
 * 0054) or from the {@value SessionCookies#ACCESS} cookie. A browser sends cookies by itself, so a state-changing request
 * that carries the session's cookies must also carry {@value SessionCookies#CSRF_HEADER}, which only this site's own
 * scripts can add. A bearer header can't be sent by itself, so it needs no such check.
 *
 * <p>A browser that says it is signed in ({@value SessionCookies#SIGNED_IN}) but brings no valid access token to the API
 * is told so: 401 with {@code WWW-Authenticate: Bearer error="invalid_token"} (RFC 6750), even where strangers are
 * welcome. Its access cookie has run out; the page renews the session and asks again. Treating it as a stranger
 * instead would, for one, make a logged-in person's shortened link anonymous. Logging in and renewing are exempt.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private final JwtService jwtService;
    private final JwtBlacklistService blacklistService;

    public JwtAuthenticationFilter(JwtService jwtService, JwtBlacklistService blacklistService) {
        this.jwtService = jwtService;
        this.blacklistService = blacklistService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");
        String token = authHeader != null && authHeader.startsWith("Bearer ") ? authHeader.substring(7) : null;

        if (token == null && sendsSessionCookies(request) && !SAFE_METHODS.contains(request.getMethod())
                && request.getHeader(SessionCookies.CSRF_HEADER) == null) {
            refuse(response);
            return;
        }
        boolean bearer = token != null;
        if (!bearer) {
            token = SessionCookies.read(request, SessionCookies.ACCESS);
        }
        Long userId = userOf(token);
        if (userId != null) {
            UsernamePasswordAuthenticationToken authToken =
                    new UsernamePasswordAuthenticationToken(userId, null, List.of());
            authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authToken);
        } else if (!bearer && accessRanOut(request)) {
            askToRenew(response);
            return;
        }

        filterChain.doFilter(request, response); // without a user, it might be a public endpoint
    }

    /**
     * Whose token this is; null without one, or when it is invalid, expired, or revoked: alone (logout) or user-wide
     * (password reset, takeover).
     */
    private Long userOf(String token) {
        if (token == null || !jwtService.isTokenValid(token) || blacklistService.isTokenBlacklisted(token)) {
            return null;
        }
        Long userId = jwtService.extractUserId(token);
        return userId == null || blacklistService.isRevokedForUser(userId, jwtService.extractIssuedAt(token)) ? null : userId;
    }

    private static boolean accessRanOut(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return "1".equals(SessionCookies.read(request, SessionCookies.SIGNED_IN))
                && path.startsWith("/api/") && !path.startsWith("/api/v1/auth/");
    }

    private static void askToRenew(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", "Bearer error=\"invalid_token\", error_description=\"The session needs renewing\"");
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("{\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Your session needs renewing. Reload the page.\"}");
    }

    private static boolean sendsSessionCookies(HttpServletRequest request) {
        return SessionCookies.read(request, SessionCookies.ACCESS) != null
                || SessionCookies.read(request, SessionCookies.REFRESH) != null;
    }

    private static void refuse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("{\"title\":\"Forbidden\",\"status\":403,\"detail\":\"This request didn't come from ShunyaLink's own pages.\"}");
    }
}
