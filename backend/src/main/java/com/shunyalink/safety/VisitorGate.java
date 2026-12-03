package com.shunyalink.safety;

import com.shunyalink.url.LinkStatus;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The one decision about whether a visitor may reach a link's destination. Every path that could reveal it asks here:
 * redirects (cached or not), link previews, password unlock and bio pages.
 *
 * <p>A blocked link is always stopped. The other restrictive states stop visitors only with
 * {@code app.linkguard.enforcement=ENFORCE}; with {@code OBSERVE} (the default) they're counted, so the effect is known
 * before it's switched on ({@code shunyalink.linkguard.would_restrict{state}}).
 */
@Component
public class VisitorGate {

    public enum Enforcement { OBSERVE, ENFORCE }

    /** What a visitor gets: the destination, or the page that says why not. */
    public enum Visit { OPEN, BLOCKED, CHECKING, DELAYED }

    private final boolean enforcing;
    private final MeterRegistry metrics;

    public VisitorGate(@Value("${app.linkguard.enforcement:OBSERVE}") Enforcement enforcement, MeterRegistry metrics) {
        this.enforcing = enforcement == Enforcement.ENFORCE;
        this.metrics = metrics;
    }

    public Visit decide(LinkStatus status, SecurityState state) {
        Visit strict = strict(status, state);
        return enforcing || strict == Visit.BLOCKED ? strict : Visit.OPEN;
    }

    /** {@link #decide} for an actual visit: in OBSERVE, also counts the visits enforcement would have stopped. */
    public Visit visit(LinkStatus status, SecurityState state) {
        Visit decision = decide(status, state);
        if (decision != strict(status, state)) {
            metrics.counter("shunyalink.linkguard.would_restrict", "state", state.name()).increment();
        }
        return decision;
    }

    private static Visit strict(LinkStatus status, SecurityState state) {
        if (status == LinkStatus.FLAGGED) {
            return Visit.BLOCKED; // 576cfcc, the rollback build, blocks with the status alone
        }
        return switch (state) {
            case BLOCKED -> Visit.BLOCKED;
            case PENDING, REVIEW -> Visit.CHECKING;
            case UNKNOWN -> Visit.DELAYED;
            case LEGACY, ALLOWED -> Visit.OPEN;
        };
    }
}
