package com.shunyalink.safety.job;

/** What happened when a worker finished with a claimed job. Each is counted ({@code shunyalink.linkguard.scan.jobs}). */
public enum JobOutcome {
    /** The verdict was applied to the link, with its evidence. */
    PUBLISHED,
    /**
     * The verdict was recorded, but a person's earlier allow for this destination overruled it (ADR 0050): the link stays
     * allowed. The verdict wasn't applied, so nothing listening for applied verdicts hears about it.
     */
    PERSON_ALLOWED,
    /** The stage failed; the job is queued again with backoff. */
    RETRY_SCHEDULED,
    /** The last attempt failed. The link becomes UNKNOWN unless it already had a verdict that still holds. */
    FAILED,
    /** The lease was no longer ours (it expired and another worker took the job, or the link was deleted). Nothing written. */
    LEASE_LOST,
    /** The link's destination changed while it was being scanned: the result describes the old one. Job cancelled. */
    DESTINATION_CHANGED,
    /** The link expired while it was being scanned. Job cancelled. */
    LINK_EXPIRED
}
