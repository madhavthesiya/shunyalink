-- LinkGuard (plan PR 2, ADR 0033): a link's security state, separate from its lifecycle status.
--
--   status          lifecycle: what the link is (ACTIVE; FLAGGED mirrors a block, see below)
--   security_state  what LinkGuard last concluded about its destination:
--                   LEGACY   not yet assessed by LinkGuard's policy (every link, until the creation path changes)
--                   PENDING  first assessment running        REVIEW   ambiguous, or the AI suspects it
--                   ALLOWED  policy allowed it               BLOCKED  strong adverse evidence
--                   UNKNOWN  checks couldn't finish
--   security_version     +1 on every change that matters for enforcement (cache writes are fenced by it)
--   destination_version  +1 when the destination changes (destination editing comes later)
--
-- Expand-only, so 576cfcc (the rollback target) still starts: it doesn't map the new columns, its inserts get the
-- defaults below, and PostgreSQL 11+ adds a column with a constant default without rewriting the table.
ALTER TABLE urls ADD COLUMN security_state VARCHAR(16) NOT NULL DEFAULT 'LEGACY';
ALTER TABLE urls ADD CONSTRAINT urls_security_state_check
    CHECK (security_state IN ('LEGACY', 'PENDING', 'ALLOWED', 'REVIEW', 'BLOCKED', 'UNKNOWN'));
ALTER TABLE urls ADD COLUMN security_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE urls ADD COLUMN destination_version INTEGER NOT NULL DEFAULT 1;
ALTER TABLE urls ADD COLUMN last_assessed_at TIMESTAMPTZ;
ALTER TABLE urls ADD COLUMN verdict_valid_until TIMESTAMPTZ;
ALTER TABLE urls ADD COLUMN next_scan_at TIMESTAMPTZ;

-- Links already flagged (3.4c) are blocked: same evidence, now recorded in the security state
UPDATE urls SET security_state = 'BLOCKED', security_version = 1 WHERE status = 'FLAGGED';

-- The rollback rule (plan §3.6), enforced where it can't be bypassed: 576cfcc only reads `status`, so a blocked link
-- must be FLAGGED there too. One-way on purpose: 576cfcc's own flag statement sets status alone, and must keep working.
ALTER TABLE urls ADD CONSTRAINT urls_blocked_is_flagged CHECK (security_state <> 'BLOCKED' OR status = 'FLAGGED');

-- Due-time scheduling (plan PR 9) claims links by next_scan_at; blocked links are reviewed on their own slow track
CREATE INDEX idx_urls_next_scan_at ON urls (next_scan_at)
    WHERE next_scan_at IS NOT NULL AND security_state <> 'BLOCKED';
