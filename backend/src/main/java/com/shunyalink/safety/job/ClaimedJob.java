package com.shunyalink.safety.job;

import java.util.UUID;

/**
 * A job this worker holds a lease on. Everything a stage needs comes with the claim, so the work itself needs no
 * database connection.
 *
 * @param attempt            which claim this is (1 for the first); a claim beyond the limit runs nothing
 * @param leaseToken         proof of ownership: only the holder of the current token can publish or reschedule
 * @param destinationVersion the destination this job checks; publication is refused if the link has moved on
 */
public record ClaimedJob(long id, long urlId, String shortId, int destinationVersion, ScanTrigger trigger, int attempt,
                         UUID leaseToken, String longUrl) {
}
