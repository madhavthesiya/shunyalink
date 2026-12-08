package com.shunyalink.auth;

import com.shunyalink.security.JwtBlacklistService;
import com.shunyalink.security.JwtService;
import com.shunyalink.security.SessionCookies;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * A signed-in browser's session (ADR 0054): a short-lived access token and a rotating refresh token, both in HttpOnly
 * cookies, so no script on the page can read either. Starting, refreshing and ending one all happen here.
 */
@Service
public class SessionService {

    private final JwtService jwt;
    private final JwtBlacklistService blacklist;
    private final RefreshTokens refreshTokens;
    private final SessionCookies cookies;
    private final Duration accessLifetime;

    public SessionService(JwtService jwt, JwtBlacklistService blacklist, RefreshTokens refreshTokens, SessionCookies cookies,
                          @Value("${app.session.access-ttl:15m}") Duration accessLifetime) {
        this.jwt = jwt;
        this.blacklist = blacklist;
        this.refreshTokens = refreshTokens;
        this.cookies = cookies;
        this.accessLifetime = accessLifetime;
    }

    /** After a sign-in: a new family of refresh tokens, and all three cookies. */
    public void start(HttpServletResponse response, long userId, String email) {
        write(response, userId, email, refreshTokens.start(userId));
    }

    /** What a refresh did. On {@link RefreshTokens.Outcome#INVALID} the browser is told to forget the session. */
    public RefreshTokens.Outcome refresh(HttpServletRequest request, HttpServletResponse response) {
        RefreshTokens.Rotation rotation = refreshTokens.rotate(SessionCookies.read(request, SessionCookies.REFRESH));
        switch (rotation.outcome()) {
            case ROTATED -> write(response, rotation.userId(), rotation.email(), rotation.token());
            case INVALID -> forget(response);
            case RACE -> { } // another tab replaced this token a moment ago; the browser already has the new cookies
        }
        return rotation.outcome();
    }

    /** Sign-out: the access token is refused from now on, its refresh family ends, and the browser forgets all three. */
    public void end(HttpServletRequest request, HttpServletResponse response) {
        String bearer = request.getHeader(HttpHeaders.AUTHORIZATION);
        revokeAccess(bearer != null && bearer.startsWith("Bearer ") ? bearer.substring(7) : null);
        revokeAccess(SessionCookies.read(request, SessionCookies.ACCESS));
        refreshTokens.revokeFamily(SessionCookies.read(request, SessionCookies.REFRESH));
        forget(response);
    }

    /** Every session of the user, everywhere: access tokens issued so far are refused, and no refresh token works. */
    public void revokeAll(long userId) {
        blacklist.revokeAllForUser(userId);
        refreshTokens.revokeAll(userId);
    }

    private void revokeAccess(String token) {
        if (token != null && jwt.isTokenValid(token)) {
            blacklist.blacklistToken(token, jwt.getRemainingTimeMs(token));
        }
    }

    private void write(HttpServletResponse response, long userId, String email, String refreshToken) {
        Duration refreshLifetime = refreshTokens.lifetime();
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.header(SessionCookies.ACCESS,
                jwt.generateToken(userId, email, accessLifetime), "/api", accessLifetime, true));
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.header(SessionCookies.REFRESH, refreshToken, "/api/v1/auth", refreshLifetime, true));
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.header(SessionCookies.SIGNED_IN, "1", "/", refreshLifetime, false));
    }

    private void forget(HttpServletResponse response) {
        for (String header : cookies.clearing()) {
            response.addHeader(HttpHeaders.SET_COOKIE, header);
        }
    }
}
