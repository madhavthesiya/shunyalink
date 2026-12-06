-- LinkGuard (plan PR 10, ADR 0049): a visitor's report that a link is harmful. A report never blocks a link: it asks for a
-- check now and puts the link in front of the operator. Who reported is not stored; the rate limit that keeps one person
-- to one report a link a day forgets them after the day. Deleting the link deletes its reports.
-- Expand-only; unknown to 576cfcc (the rollback target).
CREATE TABLE link_report (
    id          BIGSERIAL    PRIMARY KEY,
    url_id      BIGINT       NOT NULL REFERENCES urls (id) ON DELETE CASCADE,
    reason      VARCHAR(16)  NOT NULL CHECK (reason IN ('PHISHING', 'MALWARE', 'SCAM', 'SPAM', 'OTHER')),
    note        VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_link_report_url ON link_report (url_id, created_at);
