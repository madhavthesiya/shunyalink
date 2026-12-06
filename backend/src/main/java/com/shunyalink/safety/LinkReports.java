package com.shunyalink.safety;

import com.shunyalink.safety.job.ScanJobRepository;
import com.shunyalink.safety.job.ScanTrigger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Keeps visitors' reports (plan PR 10, ADR 0049). A report asks for a check; only a check or the operator changes a link's state. */
@Service
public class LinkReports {

    private final JdbcTemplate jdbc;
    private final ScanJobRepository scans;

    public LinkReports(JdbcTemplate jdbc, ScanJobRepository scans) {
        this.jdbc = jdbc;
        this.scans = scans;
    }

    /**
     * Keeps the report and queues a check of the link's current destination (nothing new if one is already waiting or running).
     * One transaction, so a report never exists without its check. Returns false, and keeps nothing, if there is no such link.
     */
    @Transactional
    public boolean report(String shortId, ReportReason reason, String note) {
        return jdbc.query("""
                INSERT INTO link_report (url_id, reason, note)
                SELECT id, ?, ? FROM urls WHERE short_id = ?
                RETURNING url_id
                """, (rs, row) -> rs.getLong(1), reason.name(), note, shortId).stream()
                .peek(urlId -> scans.enqueue(urlId, ScanTrigger.REPORT))
                .findFirst().isPresent();
    }
}
