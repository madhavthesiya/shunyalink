package com.shunyalink.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Refresh tokens (ADR 0054): 256 random bits, given to the browser once, stored only as a SHA-256 hash. Each use replaces
 * the token with a new one in the same family. A replaced token used again means someone kept a copy: the family is revoked,
 * so the thief and the owner are both signed out, and the owner signs in again. One exception: two tabs refreshing at the
 * same moment both send the same token, so a reuse within {@code app.session.reuse-grace} of the replacement is answered
 * as {@link Outcome#RACE} and changes nothing. The other tab already has the new cookies.
 */
@Component
public class RefreshTokens {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokens.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** What using a refresh token did. Only {@link #ROTATED} carries a new token. */
    public enum Outcome { ROTATED, RACE, INVALID }

    public record Rotation(Outcome outcome, long userId, String email, String token) {
        static Rotation of(Outcome outcome) { return new Rotation(outcome, 0, null, null); }
    }

    private final JdbcTemplate jdbc;
    private final Duration lifetime;
    private final Duration reuseGrace;

    public RefreshTokens(JdbcTemplate jdbc,
                         @Value("${app.session.refresh-ttl:30d}") Duration lifetime,
                         @Value("${app.session.reuse-grace:30s}") Duration reuseGrace) {
        this.jdbc = jdbc;
        this.lifetime = lifetime;
        this.reuseGrace = reuseGrace;
    }

    public Duration lifetime() { return lifetime; }

    /** A new family, for a sign-in. Returns the token to put in the cookie. Clears the user's expired tokens on the way. */
    @Transactional
    public String start(long userId) {
        jdbc.update("DELETE FROM auth_refresh_token WHERE user_id = ? AND expires_at < now()", userId);
        return insert(userId, UUID.randomUUID());
    }

    /** Exchanges a token for the next one in its family, or says why not. */
    @Transactional
    public Rotation rotate(String token) {
        if (token == null || token.isBlank()) {
            return Rotation.of(Outcome.INVALID);
        }
        List<Row> rows = jdbc.query("""
                SELECT t.id, t.user_id, t.family_id, u.email,
                       t.revoked_at IS NOT NULL OR t.expires_at <= now() AS dead,
                       t.used_at IS NOT NULL AS used,
                       t.used_at > now() - make_interval(secs => ?) AS recently_used
                  FROM auth_refresh_token t JOIN users u ON u.id = t.user_id
                 WHERE t.token_hash = ? FOR UPDATE OF t
                """, (rs, n) -> new Row(rs.getLong(1), rs.getLong(2), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getBoolean(5), rs.getBoolean(6), rs.getBoolean(7)), (double) reuseGrace.toSeconds(), hash(token));
        if (rows.isEmpty()) {
            return Rotation.of(Outcome.INVALID);
        }
        Row row = rows.getFirst();
        if (row.dead()) {
            return Rotation.of(Outcome.INVALID);
        }
        if (row.used()) {
            if (row.recentlyUsed()) {
                return Rotation.of(Outcome.RACE);
            }
            int revoked = jdbc.update("UPDATE auth_refresh_token SET revoked_at = now() WHERE family_id = ? AND revoked_at IS NULL",
                    row.familyId());
            log.warn("A replaced refresh token was used again; its session family was revoked ({} tokens) for user {}", revoked, row.userId());
            return Rotation.of(Outcome.INVALID);
        }
        jdbc.update("UPDATE auth_refresh_token SET used_at = now() WHERE id = ?", row.id());
        return new Rotation(Outcome.ROTATED, row.userId(), row.email(), insert(row.userId(), row.familyId()));
    }

    /** Sign-out: the family of this token ends. Unknown tokens are ignored. */
    public void revokeFamily(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        jdbc.update("""
                UPDATE auth_refresh_token SET revoked_at = now()
                 WHERE revoked_at IS NULL AND family_id = (SELECT family_id FROM auth_refresh_token WHERE token_hash = ?)
                """, hash(token));
    }

    /** Every session of the user ends: a password reset, or an account taken back from whoever registered it first. */
    public void revokeAll(long userId) {
        jdbc.update("UPDATE auth_refresh_token SET revoked_at = now() WHERE user_id = ? AND revoked_at IS NULL", userId);
    }

    private String insert(long userId, UUID family) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("""
                INSERT INTO auth_refresh_token (user_id, family_id, token_hash, expires_at)
                VALUES (?, ?, ?, now() + make_interval(secs => ?))
                """, userId, family, hash(token), (double) lifetime.toSeconds());
        return token;
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    private record Row(long id, long userId, UUID familyId, String email, boolean dead, boolean used, boolean recentlyUsed) {}
}
