package com.shunyalink.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * CVE-2026-142242 (GHSA-j78m-9g88-c867): jjwt up to 0.13.0 decompresses an encrypted token (JWE) without a size limit,
 * so a few KB can inflate to hundreds of MB. These tests pin why our parser never gets that far: it only verifies
 * signed tokens with our HMAC key and holds no key to decrypt with, and jjwt decompresses only after a token's
 * signature or decryption has succeeded.
 */
class JwtServiceTest {

    private static final String SECRET = "test-only-jwt-secret-0123456789-abcdefghijklmnopqrstuvwxyz";
    /** 1 MB of zeros, about 1 KB compressed: the shape of the attack, kept small so the test stays quick. */
    private static final byte[] BOMB = new byte[1024 * 1024];

    private final JwtService jwt = new JwtService(SECRET, 60_000);

    @Test
    void anEncryptedZipBomb_isRefusedBeforeDecrypting_asWeHoldNoKeyToDecryptWith() {
        KeyPair attackers = Jwts.SIG.RS256.keyPair().build();
        String jwe = Jwts.builder().content(BOMB).compressWith(Jwts.ZIP.DEF)
                .encryptWith(attackers.getPublic(), Jwts.KEY.RSA_OAEP_256, Jwts.ENC.A256GCM).compact();

        assertThat(jwe.length()).as("small enough to send").isLessThan(32 * 1024);
        assertThat(jwt.isTokenValid(jwe)).isFalse();
        assertThatThrownBy(() -> jwt.extractEmail(jwe)).isInstanceOf(UnsupportedJwtException.class)
                .hasMessageContaining("unable to locate key");
    }

    @Test
    void aCompressedTokenSignedWithAnotherKey_isRefusedBeforeDecompressing() {
        // HS256: our key is long enough for it, so the refusal is the signature itself, not a key-size check
        SecretKey attackers = Jwts.SIG.HS256.key().build();
        String jws = Jwts.builder().content(BOMB).compressWith(Jwts.ZIP.DEF).signWith(attackers).compact();

        assertThat(jwt.isTokenValid(jws)).isFalse();
        assertThatThrownBy(() -> jwt.extractEmail(jws)).isInstanceOf(SignatureException.class);
    }

    @Test
    void aCompressedUnsignedToken_isRefused() {
        String unsigned = Jwts.builder().content(BOMB).compressWith(Jwts.ZIP.DEF).compact(); // alg "none"

        assertThat(jwt.isTokenValid(unsigned)).isFalse();
        // Refused as unsigned, on reading its header: not after decompressing it, for being unsigned content
        assertThatThrownBy(() -> jwt.extractEmail(unsigned)).isInstanceOf(UnsupportedJwtException.class)
                .hasMessageStartingWith("Unsecured JWSs");
    }

    @Test
    void aCompressedTokenSignedWithOurKey_isRead_soTheRefusalAboveIsTheSignature() {
        SecretKey ours = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        String jws = Jwts.builder().subject("a@example.com").compressWith(Jwts.ZIP.DEF).signWith(ours).compact();

        assertThat(jwt.extractEmail(jws)).isEqualTo("a@example.com");
    }

    @Test
    void aTokenItMade_isValid() {
        String token = jwt.generateToken(7L, "a@example.com");

        assertThat(jwt.isTokenValid(token)).isTrue();
        assertThat(jwt.extractUserId(token)).isEqualTo(7L);
    }
}
