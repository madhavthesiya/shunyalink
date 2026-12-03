package com.shunyalink.safety.job;

/** Why a scan job exists. Stored as text; V21 allows exactly these values. */
public enum ScanTrigger {
    /** A new link (plan PR 4). */
    CREATED,
    /** A due re-check (plan PR 9). */
    SCHEDULED,
    /** The owner asked for a re-scan. */
    MANUAL,
    /** A visitor reported the link (plan PR 10). */
    REPORT
}
