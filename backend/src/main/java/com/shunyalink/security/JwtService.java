package com.shunyalink.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class JwtService{

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-ms}") long expirationMs){
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    /** A bearer token with the configured lifetime ({@code app.jwt.expiration-ms}): what the JSON login answer carries. */
    public String generateToken(Long userId, String email) {
        return generateToken(userId, email, java.time.Duration.ofMillis(expirationMs));
    }

    /** A token with its own lifetime: the session cookie's access token is short-lived (ADR 0054). */
    public String generateToken(Long userId, String email, java.time.Duration lifetime) {
        return Jwts.builder()
                .subject(email)
                .claim("userId", userId)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + lifetime.toMillis()))
                .signWith(signingKey)
                .compact();
    }

    public String extractEmail(String token) {
        return extractClaims(token).getSubject();
    }

    public Long extractUserId(String token) {
        return extractClaims(token).get("userId", Long.class);
    }

    public boolean isTokenValid(String token) {
        try {
            extractClaims(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public java.util.Date extractIssuedAt(String token) {
        return extractClaims(token).getIssuedAt();
    }

    /**
     * Extracts the expiration claim from the token.
     */
    public java.util.Date extractExpiration(String token) {
        return extractClaims(token).getExpiration();
    }

    /**
     * Calculates how many milliseconds are left before the token expires.
     */
    public long getRemainingTimeMs(String token) {
        java.util.Date expiration = extractExpiration(token);
        long diff = expiration.getTime() - System.currentTimeMillis();
        return diff > 0 ? diff : 0;
    }

    private Claims extractClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}