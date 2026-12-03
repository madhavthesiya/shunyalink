package com.shunyalink.safety.scan;

import java.util.Map;

/**
 * One fact about a URL's shape that phishing tends to have. A signal is evidence, not a verdict: policy v1 decides
 * what it means ({@link PolicyV1}). Facts are bounded and never include the URL itself.
 *
 * @param code     stable reason code, e.g. {@code BRAND_LOOKALIKE}; it ends up in the link's scan result
 * @param strength STRONG is enough for review on its own; WEAK only counts in combination
 * @param facts    what was observed, e.g. the brand a host imitates
 */
public record UrlSignal(String code, Strength strength, Map<String, Object> facts) {

    public enum Strength { STRONG, WEAK }

    public UrlSignal {
        facts = Map.copyOf(facts);
    }

    /** The evidence ID a policy rule cites for this signal. */
    public String evidenceId() {
        return "shape." + code.toLowerCase(java.util.Locale.ROOT);
    }
}
