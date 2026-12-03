package com.shunyalink.safety.scan;

import com.shunyalink.cp.LlmIntegrationService;
import com.shunyalink.safety.SecurityState;
import com.shunyalink.safety.job.ScanFailedException;
import com.shunyalink.safety.job.ScanStage;
import com.shunyalink.safety.job.ScanVerdict;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Today's AI phishing check (3.4c), moved onto the durable queue (plan PR 4). Same question, same providers, same
 * consequence for visitors. What changed is where it runs: a job that survives restarts, not a task in memory.
 *
 * <p>Policy "0" is the pre-LinkGuard rule set, recorded honestly:
 * <ul>
 *   <li><b>The AI says phishing → BLOCKED.</b> That's what 3.4c did, and visitors must not see a change in this PR. It
 *       violates the rule that a model alone never blocks (ADR 0033): policy v1 (plan PR 5) turns it into REVIEW,
 *       once REVIEW is enforced on the redirect path (plan PR 6).</li>
 *   <li><b>The AI says clear → ALLOWED for 24 hours.</b> It means "today's checks found nothing": Safe Browsing
 *       before creation, then this check. Policy v1 replaces it with explained, evidence-based rules.</li>
 *   <li><b>No verdict → a retryable failure.</b> 3.4c silently let the link through. Now the job retries, and after
 *       the last attempt the link is UNKNOWN, never ALLOWED. Visitors still reach it until UNKNOWN is enforced (plan
 *       PR 6), as before; the difference is that the gap is recorded on the link.</li>
 * </ul>
 */
@Component
public class AiPhishingStage implements ScanStage {

    static final String POLICY_VERSION = "0";
    static final Duration ALLOWED_FOR = Duration.ofHours(24);

    private final LlmIntegrationService ai;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public AiPhishingStage(LlmIntegrationService ai) {
        this(ai, Clock.systemUTC());
    }

    AiPhishingStage(LlmIntegrationService ai, Clock clock) {
        this.ai = ai;
        this.clock = clock;
    }

    @Override
    public ScanVerdict scan(Target target) {
        Optional<Boolean> phishing = ai.phishingVerdict(target.url());
        if (phishing.isEmpty()) {
            throw new ScanFailedException("AI_UNAVAILABLE", "No AI provider returned a verdict");
        }
        boolean flagged = phishing.get();
        // Evidence: bounded facts only, never the URL or the model's text
        Map<String, Object> evidence = Map.of("check", "ai_one_shot", "phishing", flagged);
        return flagged
                ? new ScanVerdict(SecurityState.BLOCKED, POLICY_VERSION, "HIGH", List.of("AI_PHISHING"), evidence,
                        true, "llm", clock.instant(), null)
                : new ScanVerdict(SecurityState.ALLOWED, POLICY_VERSION, "LOW", List.of("AI_CLEAR"), evidence,
                        true, "llm", clock.instant(), ALLOWED_FOR);
    }
}
