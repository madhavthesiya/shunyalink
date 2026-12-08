package com.shunyalink.safety.scan;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** URL-shape signals, table-driven: phishing shapes fire, and the legitimate look-alikes of those shapes don't. */
class UrlShapeSignalsTest {

    private final UrlShapeSignals shape = new UrlShapeSignals();

    private List<String> codes(String url) {
        return shape.of(url).stream().map(UrlSignal::code).toList();
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            # phishing shapes
            https://paypa1.com/                                  | BRAND_LOOKALIKE
            https://paypa1-secure.com/login                      | BRAND_LOOKALIKE CREDENTIAL_WORDS
            https://pay-pal.net/                                 | BRAND_LOOKALIKE
            https://gooogle.co.in/                               | BRAND_LOOKALIKE
            https://hdfcbnak.com/                                | BRAND_LOOKALIKE
            # only the homoglyph skeleton catches these: a short brand (no typo matching), and two swapped characters
            https://app1e-id.com/                                | BRAND_LOOKALIKE
            https://p4yp4l.com/                                  | BRAND_LOOKALIKE
            https://pаypal.com/                             | MIXED_SCRIPT_HOST BRAND_LOOKALIKE
            https://paypal.com.account-check.xyz/                | BRAND_IN_SUBDOMAIN CREDENTIAL_WORDS
            https://www.paypal.com@evil.example/                 | USERINFO_IN_URL
            http://192.168.1.10/login                            | IP_LITERAL_HOST
            http://3232235777/                                   | IP_LITERAL_HOST
            http://0x7f.1/                                       | IP_LITERAL_HOST
            http://[2001:db8::1]/                                | IP_LITERAL_HOST
            https://a.b.c.d.example.com/                         | DEEP_SUBDOMAINS
            https://bit.ly/3abcdef                               | SHORTENER_DESTINATION
            https://paypal-help.net/                             | BRAND_IN_UNRELATED_DOMAIN
            https://example.com/account/verify                   | CREDENTIAL_WORDS
            https://россия.рф/                 | PUNYCODE_HOST
            """)
    void phishingShapes_fire(String url, String expected) {
        assertThat(codes(url)).containsExactlyInAnyOrderElementsOf(Arrays.asList(expected.trim().split("\\s+")));
    }

    @ParameterizedTest(name = "{0} is quiet")
    @CsvSource(textBlock = """
            https://www.paypal.com/signin
            https://accounts.google.com/v3/signin/identifier?continue=x
            https://www.amazon.in/gp/your-account
            https://onlinesbi.sbi/
            https://github.com/madhavthesiya/shunyalink
            https://apply.example.com/
            https://www.apple.com/in/
            https://example.com/blog/how-to-cook
            https://en.wikipedia.org/wiki/Phishing
            https://user.github.io/project/
            https://docs.example.co.uk/guide
            https://example.com/a path with spaces|and pipes
            """)
    void legitimateUrls_areQuiet(String url) {
        assertThat(codes(url)).isEmpty();
    }

    /** Unicode's moderately restrictive profile (UTS #39): how languages write is not an attack. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            # Japanese mixes kanji, hiragana and katakana (the evaluation's one false alarm was like this)
            https://東京ショップ.jp/                            | PUNYCODE_HOST
            https://おいしい料理.jp/                            | PUNYCODE_HOST
            # Korean mixes hangul and hanja; Latin with one other script (here Devanagari) is ordinary
            https://한국大學.kr/                                 | PUNYCODE_HOST
            https://shopदुकान.in/                               | PUNYCODE_HOST
            # Latin with Greek or Cyrillic is the homograph attack
            https://pαypal.com/                                 | MIXED_SCRIPT_HOST BRAND_LOOKALIKE
            https://shopмагазин.com/                            | MIXED_SCRIPT_HOST
            """)
    void scriptsALanguageWritesTogether_areNotAnAttack(String url, String expected) {
        assertThat(codes(url)).containsExactlyInAnyOrderElementsOf(Arrays.asList(expected.trim().split("\\s+")));
    }

    /** Brands added from the evaluation's dev split: crypto wallets, foreign banks and telcos, Indian favourites. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', textBlock = """
            https://ledgrr-live.com/                            | BRAND_LOOKALIKE
            https://trezor-suite-update.net/                    | BRAND_IN_UNRELATED_DOMAIN CREDENTIAL_WORDS
            https://c0inbase.com/                               | BRAND_LOOKALIKE
            https://santandr.com/                               | BRAND_LOOKALIKE
            # binance has no typo matching (one edit from "finance"), so b1nance gets past; a Cyrillic і doesn't
            https://bіnance.com/                                | MIXED_SCRIPT_HOST BRAND_LOOKALIKE
            https://flipkart-sale.shop/                         | BRAND_IN_UNRELATED_DOMAIN
            """)
    void newBrands_areRecognised(String url, String expected) {
        assertThat(codes(url)).containsExactlyInAnyOrderElementsOf(Arrays.asList(expected.trim().split("\\s+")));
    }

    @ParameterizedTest(name = "{0} is quiet")
    @CsvSource(textBlock = """
            https://www.ledger.com/
            https://www.coinbase.com/signin
            https://www.santander.co.uk/
            https://www.finance.com/
            https://yahoo-finance.example.com/
            https://www.flipkart.com/
            """)
    void newBrandsOwnSites_andWordsNextToThem_areQuiet(String url) {
        assertThat(codes(url)).isEmpty();
    }

    @Test
    void cyrillicWithGreek_isStillMixed_withoutAnyLatin() {
        assertThat(UrlShapeSignals.plausibleMix(java.util.EnumSet.of(Character.UnicodeScript.CYRILLIC,
                Character.UnicodeScript.GREEK))).isFalse();
        assertThat(UrlShapeSignals.plausibleMix(java.util.EnumSet.of(Character.UnicodeScript.LATIN,
                Character.UnicodeScript.HAN, Character.UnicodeScript.HANGUL))).isTrue();
        assertThat(UrlShapeSignals.plausibleMix(java.util.EnumSet.of(Character.UnicodeScript.HAN,
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.HANGUL))).as("no language writes all three").isFalse();
    }

    @Test
    void urlsThatCannotBeParsed_produceNoSignals_ratherThanAFalseAlarm() {
        assertThat(codes("not a url")).isEmpty();
        assertThat(codes("")).isEmpty();
        assertThat(codes(null)).isEmpty();
        assertThat(codes("https://localhost:8080/")).isEmpty();
    }

    @Test
    void signals_neverCarryTheUrl() {
        assertThat(shape.of("https://paypa1-secure.com/login/secret-token-123").toString())
                .doesNotContain("paypa1").doesNotContain("secret-token");
    }

    @Test
    void typoMatching_isOnlyForLongBrandNames_soCommonWordsDontMatch() {
        assertThat(UrlShapeSignals.imitates("goggle", "google")).isTrue(); // substitution
        assertThat(UrlShapeSignals.imitates("gogole", "google")).isTrue(); // adjacent swap
        assertThat(UrlShapeSignals.imitates("netfix", "netflix")).isTrue(); // deletion
        assertThat(UrlShapeSignals.imitates("apply", "apple")).isFalse(); // "apple" is too short for typo matching
        assertThat(UrlShapeSignals.imitates("app1e", "apple")).isTrue(); // but a homoglyph still counts
        assertThat(UrlShapeSignals.imitates("goodle", "google")).isTrue();
        assertThat(UrlShapeSignals.imitates("googlers", "google")).isFalse(); // two edits
    }
}
