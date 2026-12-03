package com.shunyalink.safety;

import java.time.Instant;
import java.util.List;

/**
 * What an owner sees about a link's safety. Reasons are stable codes the page puts into words; the evidence behind them stays
 * on the server.
 *
 * @param checking a check is waiting or running
 * @param lastCheckedAt the last time anything was asked about it, the 6-hourly look at Google's list included
 * @param checks   the latest full checks and blocks, newest first
 */
public record LinkSecurity(SecurityState state, boolean checking, Instant lastCheckedAt, List<Check> checks) {

    /** One finished check. {@code UNKNOWN} without reasons: it couldn't finish, which says nothing about the link. */
    public record Check(Instant checkedAt, SecurityState result, List<String> reasons) {
    }
}
