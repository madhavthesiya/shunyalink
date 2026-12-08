package com.shunyalink.safety.scan;

import com.shunyalink.cp.LlmIntegrationService;
import com.shunyalink.safety.SafeBrowsingClient;
import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.job.ScanFailedException;
import com.shunyalink.safety.job.ScanStage;
import com.shunyalink.safety.job.ScanVerdict;
import com.shunyalink.safety.scan.PolicyV1.AiOpinion;
import com.shunyalink.safety.scan.PolicyV1.Reputation;
import com.shunyalink.url.SafeUrlFetcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * What a scan job does (plan PR 5): gather the evidence, then let {@link PolicyV1} decide.
 * <p>If the page sends visitors to another site, the evidence is about that site too: it's where they end up.
 * <ol>
 *   <li>Google Safe Browsing. If it can't be asked, the job fails and is retried; after the last attempt the link is
 *       UNKNOWN, never allowed (ADR 0031).</li>
 *   <li>URL-shape signals ({@link UrlShapeSignals}), from the string alone.</li>
 *   <li>The AI one-shot check, by {@code app.linkguard.ai.mode}:
 *     <ul>
 *       <li>{@code AMBIGUOUS}: only links with at least one shape signal (ADR 0060). Off for now: with the rules
 *           fixed it adds more false alarms than the evaluation allows (ADR 0061);</li>
 *       <li>{@code ALL}: every link, as 3.4c did. On real links it flagged 44% of ordinary sites;</li>
 *       <li>{@code OFF} (default, and production's): deterministic only.</li>
 *     </ul>
 *     It isn't asked when Safe Browsing already matched.</li>
 * </ol>
 * The evidence stored with the result holds bounded facts per evidence ID, the rule, and the IDs it cites. It never
 * holds the URL.
 */
@Component
public class LinkScanPipeline implements ScanStage {

    public enum AiMode { ALL, AMBIGUOUS, OFF }

    private final SafeBrowsingClient safeBrowsing;
    private final UrlShapeSignals shape;
    private final LlmIntegrationService ai;
    private final PolicyV1 policy;
    private final SafeUrlFetcher fetcher;
    private final AiMode aiMode;
    private final Clock clock;

    @Autowired
    public LinkScanPipeline(SafeBrowsingClient safeBrowsing, UrlShapeSignals shape, LlmIntegrationService ai,
                            PolicyV1 policy, SafeUrlFetcher fetcher, @Value("${app.linkguard.ai.mode:OFF}") AiMode aiMode) {
        this(safeBrowsing, shape, ai, policy, fetcher, aiMode, Clock.systemUTC());
    }

    LinkScanPipeline(SafeBrowsingClient safeBrowsing, UrlShapeSignals shape, LlmIntegrationService ai,
                     PolicyV1 policy, SafeUrlFetcher fetcher, AiMode aiMode, Clock clock) {
        this.fetcher = fetcher;
        this.safeBrowsing = safeBrowsing;
        this.shape = shape;
        this.ai = ai;
        this.policy = policy;
        this.aiMode = aiMode;
        this.clock = clock;
    }

    @Override
    public ScanVerdict scan(Target target) {
        Optional<String> elsewhere = fetcher.landing(target.url())
                .filter(landing -> !UrlShapeSignals.site(landing).equals(UrlShapeSignals.site(target.url())));
        Reputation reputation = reputation(safeBrowsing.check(target.url()));
        if (elsewhere.isPresent() && reputation != Reputation.MATCH && reputation != Reputation.UNAVAILABLE) {
            reputation = reputation(safeBrowsing.check(elsewhere.get()));
        }
        if (reputation == Reputation.UNAVAILABLE) {
            throw new ScanFailedException("SAFE_BROWSING_UNAVAILABLE", "Safe Browsing couldn't be asked");
        }
        Map<String, UrlSignal> byCode = new LinkedHashMap<>(); // one fact about both addresses counts once
        Stream.concat(shape.of(target.url()).stream(), elsewhere.stream().flatMap(landing -> shape.of(landing).stream()))
                .forEach(signal -> byCode.putIfAbsent(signal.code(), signal));
        List<UrlSignal> signals = List.copyOf(byCode.values());
        AiOpinion opinion = askAi(elsewhere.orElse(target.url()), reputation, signals);
        PolicyV1.Decision decision = policy.decide(new PolicyV1.Evidence(reputation, signals, opinion));

        Map<String, Object> items = new LinkedHashMap<>();
        items.put(PolicyV1.SAFE_BROWSING, Map.of("verdict", reputation.name()));
        if (opinion != AiOpinion.NOT_ASKED) {
            items.put(PolicyV1.AI, Map.of("opinion", opinion.name()));
        }
        signals.forEach(signal -> items.put(signal.evidenceId(),
                Map.of("strength", signal.strength().name(), "facts", signal.facts())));
        List<String> reasons = new ArrayList<>(decision.reasonCodes());
        if (elsewhere.isPresent()) {
            reasons.add("SENDS_ELSEWHERE"); // for the owner; plenty of fine pages do, so the policy doesn't weigh it
        }
        Map<String, Object> evidence = Map.of("items", items, "rule", decision.rule(), "cites", decision.cites());

        return new ScanVerdict(decision.state(), PolicyV1.VERSION, riskBand(decision.state()), reasons,
                evidence, opinion != AiOpinion.NOT_ASKED, opinion == AiOpinion.NOT_ASKED ? "safe_browsing" : "safe_browsing+llm",
                clock.instant(), decision.state() == SecurityState.ALLOWED ? PolicyV1.ALLOWED_FOR : null);
    }

    private AiOpinion askAi(String url, Reputation reputation, List<UrlSignal> signals) {
        if (reputation == Reputation.MATCH || aiMode == AiMode.OFF || (aiMode == AiMode.AMBIGUOUS && signals.isEmpty())) {
            return AiOpinion.NOT_ASKED; // certain already, switched off, or nothing ambiguous to ask about
        }
        Optional<Boolean> phishing = ai.phishingVerdict(url);
        return phishing.map(flagged -> flagged ? AiOpinion.FLAGGED : AiOpinion.CLEAR).orElse(AiOpinion.UNAVAILABLE);
    }

    /** Safe Browsing's answer as policy evidence. No answer at all (null) counts as unavailable, never as clear. */
    public static Reputation reputation(SafeBrowsingClient.Verdict verdict) {
        if (verdict == null) {
            return Reputation.UNAVAILABLE;
        }
        return switch (verdict) {
            case UNSAFE -> Reputation.MATCH;
            case CLEAR -> Reputation.NO_MATCH;
            case UNAVAILABLE -> Reputation.UNAVAILABLE;
            case DISABLED -> Reputation.DISABLED;
        };
    }

    private static String riskBand(SecurityState state) {
        return switch (state) {
            case BLOCKED -> "HIGH";
            case REVIEW -> "MEDIUM";
            case ALLOWED -> "LOW";
            default -> null;
        };
    }
}
