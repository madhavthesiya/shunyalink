-- LinkGuard (plan PR 9, ADR 0042): every link has a time for its next check, and an owner hears about a block.
--
-- Expand-only. 576cfcc (the rollback target) doesn't know these columns: its inserts get the defaults, so links it makes are
-- checked too.

-- Existing links are spread over the next 6 hours instead of all being due at once
UPDATE urls SET next_scan_at = now() + random() * interval '6 hours' WHERE next_scan_at IS NULL;
ALTER TABLE urls ALTER COLUMN next_scan_at SET DEFAULT now() + interval '6 hours';

-- Set when a link with an owner becomes blocked, cleared when the owner has been told. It doubles as the retry time.
ALTER TABLE urls ADD COLUMN owner_notice_due TIMESTAMPTZ;
CREATE INDEX idx_urls_owner_notice_due ON urls (owner_notice_due) WHERE owner_notice_due IS NOT NULL;

ALTER TABLE users ADD COLUMN security_emails BOOLEAN NOT NULL DEFAULT TRUE;
