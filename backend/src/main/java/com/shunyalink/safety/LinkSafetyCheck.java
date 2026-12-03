package com.shunyalink.safety;

import com.shunyalink.safety.scan.LinkScanPipeline;
import com.shunyalink.safety.scan.PolicyV1;
import com.shunyalink.safety.scan.UrlShapeSignals;
import org.springframework.stereotype.Service;

/**
 * The checks a URL gets before a link to it is created: the synchronous half of LinkGuard's policy v1 (plan PR 5,
 * §3.3). Google Safe Browsing (about 0.4 s from production) plus URL-shape signals (microseconds); no AI, which takes
 * seconds and runs afterwards as a scan job.
 *
 * <ul>
 *   <li>Safe Browsing lists the URL → the link is never created (as since 3.4b).</li>
 *   <li>Otherwise the link is created with policy v1's verdict on this evidence: ALLOWED (it works at once), REVIEW
 *       (a strong or combined shape signal) or UNKNOWN (Safe Browsing couldn't be asked). That's provisional: the
 *       scan job queued with the link decides with the full evidence, and records it.</li>
 * </ul>
 * It runs before the database transaction, so it never holds a connection.
 */
@Service
public class LinkSafetyCheck {
    private final SafeBrowsingClient safeBrowsing;
    private final UrlShapeSignals shape;
    private final PolicyV1 policy;

    public LinkSafetyCheck(SafeBrowsingClient safeBrowsing, UrlShapeSignals shape, PolicyV1 policy) {
        this.safeBrowsing = safeBrowsing;
        this.shape = shape;
        this.policy = policy;
    }

    /** Policy v1 on the evidence available before creation. */
    public Assessment assess(String url) {
        var reputation = LinkScanPipeline.reputation(safeBrowsing.check(url));
        var evidence = new PolicyV1.Evidence(reputation, shape.of(url), PolicyV1.AiOpinion.NOT_ASKED);
        return new Assessment(policy.decide(evidence));
    }

    /** What creation does with a URL. */
    public record Assessment(PolicyV1.Decision decision) {

        /** A link that would start BLOCKED is never created at all: an authoritative list says it's unsafe. */
        public boolean refused() {
            return decision.state() == SecurityState.BLOCKED;
        }

        public SecurityState initialState() {
            return decision.state();
        }

        /** For tests and callers that don't care: nothing adverse known, as with Safe Browsing switched off. */
        public static Assessment clear() {
            return new Assessment(new PolicyV1.Decision(SecurityState.ALLOWED, "NO_ADVERSE_EVIDENCE",
                    java.util.List.of("NO_ADVERSE_EVIDENCE"), java.util.List.of()));
        }
    }
}
