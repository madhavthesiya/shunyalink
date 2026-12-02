package com.shunyalink.url;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

/**
 * Short codes for automatic links (LinkGuard plan PR 2b, ADR 0034): a keyed permutation of the database id. Codes
 * reveal neither creation order nor how many links exist, so nobody can walk every link by counting (threat T13).
 *
 * <ul>
 *   <li>A 4-round Feistel network over 40-bit ids (two 20-bit halves). The round function is HMAC-SHA256 of the
 *       secret, the round number and the half, cut to 20 bits. A Feistel network is a permutation whatever its
 *       round function, so distinct ids always get distinct codes: no collision check, no retry.</li>
 *   <li>Written as exactly 7 characters: an uppercase letter, then 6 base62 characters (26 × 62^6 ≥ 2^40).
 *       Custom aliases are lowercase ({@link ShortenRequest}), so a generated code can never equal one.</li>
 *   <li>Codes made before this change (base62 of the id: b, c, d…) are stored on their links and keep working.
 *       They are at most 6 characters for any id this table will reach, so they never meet a 7-character code.</li>
 * </ul>
 */
@Component
public class FeistelIdEncoder implements IdEncoder {

    static final int LENGTH = 7;
    static final long MAX_ID = (1L << 40) - 1;
    private static final int HALF_BITS = 20;
    private static final int HALF_MASK = (1 << HALF_BITS) - 1;
    private static final int ROUNDS = 4;
    private static final long TAIL_SPACE = 56_800_235_584L; // 62^6
    private static final String FIRST = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private final SecretKeySpec key;

    public FeistelIdEncoder(@Value("${app.shortcode.secret:}") String secret) {
        if (secret == null || secret.strip().length() < 32) {
            // No silent fallback: without the secret, codes would be guessable again
            throw new IllegalStateException(
                    "SHORTCODE_SECRET must be at least 32 characters (generate one with: openssl rand -hex 32)");
        }
        this.key = new SecretKeySpec(secret.strip().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Override
    public String encode(long id) {
        if (id < 0 || id > MAX_ID) {
            throw new IllegalArgumentException("Id out of range for a 7-character code: " + id);
        }
        long value = permute(id);
        char[] code = new char[LENGTH];
        code[0] = FIRST.charAt((int) (value / TAIL_SPACE));
        long tail = value % TAIL_SPACE;
        for (int i = LENGTH - 1; i >= 1; i--) {
            code[i] = BASE62.charAt((int) (tail % 62));
            tail /= 62;
        }
        return new String(code);
    }

    @Override
    public long decode(String shortId) {
        if (!isValid(shortId)) {
            throw new IllegalArgumentException("Not a generated short code");
        }
        long value = FIRST.indexOf(shortId.charAt(0)) * TAIL_SPACE;
        long tail = 0;
        for (int i = 1; i < LENGTH; i++) {
            tail = tail * 62 + BASE62.indexOf(shortId.charAt(i));
        }
        value += tail;
        if (value > MAX_ID) {
            throw new IllegalArgumentException("Not a generated short code");
        }
        return unpermute(value);
    }

    @Override
    public boolean isValid(String shortId) {
        if (shortId == null || shortId.length() != LENGTH || FIRST.indexOf(shortId.charAt(0)) < 0) {
            return false;
        }
        for (int i = 1; i < LENGTH; i++) {
            if (BASE62.indexOf(shortId.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }

    // One round maps (left, right) to (right, left XOR F(right)); undoing it needs only F, never its inverse.
    private long permute(long value) {
        int left = (int) (value >>> HALF_BITS) & HALF_MASK;
        int right = (int) value & HALF_MASK;
        for (int round = 0; round < ROUNDS; round++) {
            int next = left ^ round(round, right);
            left = right;
            right = next;
        }
        return ((long) left << HALF_BITS) | right;
    }

    private long unpermute(long value) {
        int left = (int) (value >>> HALF_BITS) & HALF_MASK;
        int right = (int) value & HALF_MASK;
        for (int round = ROUNDS - 1; round >= 0; round--) {
            int previous = right ^ round(round, left);
            right = left;
            left = previous;
        }
        return ((long) left << HALF_BITS) | right;
    }

    private int round(int round, int half) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256"); // not thread-safe, so one per call: 4 per new link
            mac.init(key);
            mac.update(new byte[]{(byte) round, (byte) (half >>> 16), (byte) (half >>> 8), (byte) half});
            byte[] digest = mac.doFinal();
            return ((digest[0] & 0xFF) << 16 | (digest[1] & 0xFF) << 8 | (digest[2] & 0xFF)) & HALF_MASK;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
}
