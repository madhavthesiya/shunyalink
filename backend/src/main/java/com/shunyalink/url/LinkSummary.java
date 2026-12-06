package com.shunyalink.url;

import com.shunyalink.safety.SecurityState;

import java.time.Instant;
import java.util.List;

/**
 * How all of an owner's links stand, for the dashboard's one-sentence summary (ADR 0048). Counted by the database in
 * one grouped query, so it is right however many pages of links there are.
 *
 * @param unchecked       links made before LinkGuard (LEGACY): nothing may be claimed about them
 * @param oldestFineCheck the oldest last check among the fine links, so the page can say "every working link was
 *                        checked in the last N hours"; null when no link is fine
 */
public record LinkSummary(long fine, long checking, long review, long delayed, long blocked, long unchecked,
                          Instant oldestFineCheck) {

    /** One row of the grouped query: how many links have this status and state, and their oldest last check. */
    public interface Count {
        LinkStatus getStatus();
        SecurityState getState();
        long getLinks();
        Instant getOldest();
    }

    static LinkSummary of(List<? extends Count> counts) {
        long fine = 0, checking = 0, review = 0, delayed = 0, blocked = 0, unchecked = 0;
        Instant oldestFineCheck = null;
        for (Count count : counts) {
            long links = count.getLinks();
            // FLAGGED alone means blocked: older blocks set only the status, and the list calls them blocked too
            SecurityState state = count.getStatus() == LinkStatus.FLAGGED ? SecurityState.BLOCKED : count.getState();
            switch (state) {
                case ALLOWED -> {
                    fine += links;
                    Instant oldest = count.getOldest();
                    if (oldest != null && (oldestFineCheck == null || oldest.isBefore(oldestFineCheck))) oldestFineCheck = oldest;
                }
                case PENDING -> checking += links;
                case REVIEW -> review += links;
                case UNKNOWN -> delayed += links;
                case BLOCKED -> blocked += links;
                case LEGACY -> unchecked += links;
            }
        }
        return new LinkSummary(fine, checking, review, delayed, blocked, unchecked, oldestFineCheck);
    }
}
