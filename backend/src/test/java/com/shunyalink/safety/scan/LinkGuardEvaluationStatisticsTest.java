package com.shunyalink.safety.scan;

import com.shunyalink.safety.scan.LinkGuardEvaluation.Case;
import com.shunyalink.safety.scan.LinkGuardEvaluation.Outcome;
import com.shunyalink.safety.scan.LinkGuardEvaluation.Result;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The arithmetic behind the evaluation's verdict (plan PR 11): if this is wrong, so is the decision about the AI. */
class LinkGuardEvaluationStatisticsTest {

    @Test
    void mcNemar_isTheExactTwoSidedBinomialTestOnTheDisagreements() {
        assertThat(LinkGuardEvaluation.mcnemar(0, 0)).isEqualTo(1.0); // they never disagree: no evidence either way
        assertThat(LinkGuardEvaluation.mcnemar(0, 6)).isCloseTo(2.0 / 64, within(1e-12));
        assertThat(LinkGuardEvaluation.mcnemar(9, 1)).isCloseTo(2.0 * (1 + 10) / 1024, within(1e-12));
        assertThat(LinkGuardEvaluation.mcnemar(5, 5)).isEqualTo(1.0); // capped
        assertThat(LinkGuardEvaluation.mcnemar(600, 640)).isBetween(0.0, 1.0); // large n doesn't underflow
    }

    @Test
    void wilson_staysInsideZeroAndOne_andIsNotDegenerateAtZero() {
        double[] none = LinkGuardEvaluation.wilson(0, 10);
        assertThat(none[0]).isEqualTo(0.0);
        assertThat(none[1]).isCloseTo(0.2775, within(1e-3)); // "0 of 10" still allows up to ~28%
        double[] some = LinkGuardEvaluation.wilson(19, 349);
        assertThat(some[0]).isCloseTo(0.035, within(1e-3));
        assertThat(some[1]).isCloseTo(0.083, within(1e-3));
        assertThat(LinkGuardEvaluation.wilson(0, 0)[0]).isNaN();
    }

    @Test
    void theSplitFollowsTheRegistrableDomain_soOneSiteNeverSitsOnBothSides() {
        Case a = new Case("x-1", "adverse", "https://login.example.co.in/a", "phishunt");
        Case b = new Case("x-2", "adverse", "http://www.example.co.in/b?c=d", "phishing-database");
        assertThat(LinkGuardEvaluation.group(a)).isEqualTo(LinkGuardEvaluation.group(b)).isIn("dev", "test");
        assertThat(LinkGuardEvaluation.group(new Case("s", "adverse", "https://paypa1.com/", "synthetic"))).isEqualTo("synthetic");
    }

    @Test
    void hosting_tellsPlatformsPopularSitesAndAddressesApart() {
        Set<String> popular = Set.of("google.com");
        assertThat(LinkGuardEvaluation.hosting("https://opensea-six.vercel.app/", popular)).isEqualTo("hosting-platform");
        assertThat(LinkGuardEvaluation.hosting("https://docs.google.com/forms/x", popular)).isEqualTo("popular-site");
        assertThat(LinkGuardEvaluation.hosting("https://paypa1.com/", popular)).isEqualTo("own-domain");
        assertThat(LinkGuardEvaluation.hosting("http://192.168.4.20/x", popular)).isEqualTo("ip-address");
        assertThat(LinkGuardEvaluation.hosting("http://[2001:db8::1]/x", popular)).isEqualTo("ip-address");
    }

    @Test
    void theGate_needsMoreCatchesThatAreSignificant_andFewEnoughExtraFalseAlarms() {
        List<Result> baseline = results(10, 0);
        assertThat(LinkGuardEvaluation.passes(baseline, results(20, 0))).isTrue();  // +10 points, p ≈ 0.002, no new alarms
        assertThat(LinkGuardEvaluation.passes(baseline, results(14, 0))).isFalse(); // +4 points: under the bar
        assertThat(LinkGuardEvaluation.passes(baseline, results(20, 2))).isFalse(); // +2 points of false alarms
        assertThat(LinkGuardEvaluation.passes(baseline, results(20, 1))).isTrue();  // +1 point is the most allowed
    }

    /** 100 adverse and 100 benign test cases; the first {@code caught} adverse and first {@code falseAlarms} benign are flagged. */
    private static List<Result> results(int caught, int falseAlarms) {
        List<Result> results = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            results.add(result("adverse", i < caught));
        }
        for (int i = 0; i < 100; i++) {
            results.add(result("benign", i < falseAlarms));
        }
        return results;
    }

    private static Result result(String label, boolean flagged) {
        return new Result(new Case("id", label, "https://example.com/", "test-source"), "test", "own-domain",
                flagged ? Outcome.FLAGGED : Outcome.ALLOWED, "RULE", List.of(), false, 0);
    }
}
