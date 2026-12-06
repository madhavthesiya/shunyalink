package com.shunyalink.url;

import com.shunyalink.safety.SecurityState;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static com.shunyalink.safety.SecurityState.*;
import static org.assertj.core.api.Assertions.assertThat;

class LinkSummaryTest {

    private record Row(LinkStatus getStatus, SecurityState getState, long getLinks, Instant getOldest) implements LinkSummary.Count { }

    private static final Instant EARLY = Instant.parse("2026-12-06T02:00:00Z");
    private static final Instant LATE = Instant.parse("2026-12-06T07:00:00Z");

    @Test
    void eachStateIsCountedOnce_andTheOldestCheckIsTakenOnlyFromFineLinks() {
        LinkSummary summary = LinkSummary.of(List.of(
                new Row(LinkStatus.ACTIVE, ALLOWED, 4, LATE),
                new Row(LinkStatus.ACTIVE, PENDING, 1, EARLY), // older, but not fine: says nothing about fine links
                new Row(LinkStatus.ACTIVE, REVIEW, 2, EARLY),
                new Row(LinkStatus.ACTIVE, UNKNOWN, 3, EARLY),
                new Row(LinkStatus.FLAGGED, BLOCKED, 1, EARLY),
                new Row(LinkStatus.ACTIVE, LEGACY, 5, null)));

        assertThat(summary).isEqualTo(new LinkSummary(4, 1, 2, 3, 1, 5, LATE));
    }

    @Test
    void aFlaggedLinkIsBlocked_whateverItsState_asTheListSaysToo() {
        // Older blocks set only the status. The list (linkState) already calls these blocked; the summary must agree
        LinkSummary summary = LinkSummary.of(List.of(new Row(LinkStatus.FLAGGED, LEGACY, 2, null), new Row(LinkStatus.FLAGGED, ALLOWED, 1, EARLY)));

        assertThat(summary).isEqualTo(new LinkSummary(0, 0, 0, 0, 3, 0, null));
    }

    @Test
    void ifFineLinksEverComeInSeveralRows_theOldestCheckStillWins() {
        // Today one row holds them all (FLAGGED rows count as blocked); a new status would add a row, and must not break this
        LinkSummary summary = LinkSummary.of(List.of(new Row(LinkStatus.ACTIVE, ALLOWED, 2, LATE), new Row(LinkStatus.ACTIVE, ALLOWED, 1, EARLY)));

        assertThat(summary.fine()).isEqualTo(3);
        assertThat(summary.oldestFineCheck()).isEqualTo(EARLY);
    }

    @Test
    void noLinks_isAllZeros_andNoCheckTime() {
        assertThat(LinkSummary.of(List.of())).isEqualTo(new LinkSummary(0, 0, 0, 0, 0, 0, null));
    }
}
