package com.shunyalink.url;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Property tests for the short-code permutation (ADR 0034). */
class FeistelIdEncoderTest {

    private static final String SECRET = "test-only-shortcode-secret-0123456789abcdef";
    private final FeistelIdEncoder encoder = new FeistelIdEncoder(SECRET);

    @Test
    void everyCode_isSevenCharacters_startingUppercase_soItNeverEqualsALowercaseAlias() {
        for (long id = 0; id < 50_000; id++) {
            assertThat(encoder.encode(id)).matches("[A-Z][0-9A-Za-z]{6}");
        }
        assertThat(encoder.encode(FeistelIdEncoder.MAX_ID)).matches("[A-Z][0-9A-Za-z]{6}");
    }

    @Test
    void distinctIds_getDistinctCodes_noCollisionCheckNeeded() {
        Set<String> codes = new HashSet<>();
        for (long id = 1; id <= 200_000; id++) {
            assertThat(codes.add(encoder.encode(id))).as("id %d collided", id).isTrue();
        }
    }

    @Test
    void decode_undoesEncode_acrossTheWholeRange() {
        SplittableRandom random = new SplittableRandom(42);
        for (int i = 0; i < 100_000; i++) {
            long id = random.nextLong(FeistelIdEncoder.MAX_ID + 1);
            assertThat(encoder.decode(encoder.encode(id))).isEqualTo(id);
        }
        assertThat(encoder.decode(encoder.encode(0))).isZero();
        assertThat(encoder.decode(encoder.encode(FeistelIdEncoder.MAX_ID))).isEqualTo(FeistelIdEncoder.MAX_ID);
    }

    @Test
    void consecutiveIds_lookUnrelated() {
        // Sequential codes shared long prefixes (b, c, d…). Here neighbours should share a first character only by
        // chance (about 1 in 20) and two leading characters almost never.
        int sameFirst = 0;
        int sameTwo = 0;
        for (long id = 1; id <= 10_000; id++) {
            String a = encoder.encode(id);
            String b = encoder.encode(id + 1);
            if (a.charAt(0) == b.charAt(0)) sameFirst++;
            if (a.startsWith(b.substring(0, 2))) sameTwo++;
        }
        assertThat(sameFirst).isLessThan(1_000);   // ~500 expected (20 possible first characters)
        assertThat(sameTwo).isLessThan(50);       // ~10 expected
    }

    @Test
    void theMappingDependsOnTheSecret() {
        FeistelIdEncoder other = new FeistelIdEncoder("another-test-secret-abcdefghijklmnopqrstuvwxyz");
        int same = 0;
        for (long id = 1; id <= 1_000; id++) {
            if (encoder.encode(id).equals(other.encode(id))) same++;
        }
        assertThat(same).isZero();
        assertThat(new FeistelIdEncoder(SECRET).encode(12_345)).isEqualTo(encoder.encode(12_345)); // stable per key
    }

    @Test
    void idsOutsideTheRange_areRejected() {
        assertThatThrownBy(() -> encoder.encode(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> encoder.encode(FeistelIdEncoder.MAX_ID + 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"b", "abc", "my-alias", "aBCDEFG", "A12345", "A123456X", "A12345-", ""})
    void isValid_acceptsOnlyGeneratedShapes(String code) {
        assertThat(encoder.isValid(code)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "too-short-secret"})
    void aMissingOrWeakSecret_failsStartup(String secret) {
        assertThatThrownBy(() -> new FeistelIdEncoder(secret))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SHORTCODE_SECRET");
    }
}
