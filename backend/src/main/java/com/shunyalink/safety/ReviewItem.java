package com.shunyalink.safety;

import java.time.Instant;
import java.util.List;

/**
 * One link waiting for an operator. Unlike anything an owner or visitor sees, it shows the destination: deciding needs it.
 *
 * @param reports how many reports came in over the last 30 days
 * @param notes   the latest three notes visitors wrote, newest first
 */
public record ReviewItem(String shortId, String longUrl, String title, SecurityState state, long securityVersion,
                         Instant lastCheckedAt, int reports, List<ReportReason> reasons, List<String> notes) {
}
