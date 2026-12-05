-- LinkGuard (plan PR 9, ADR 0043): the site a link's page last sent visitors to. A change gets the link a full check.
-- Expand-only; unknown to 576cfcc (the rollback target).
ALTER TABLE urls ADD COLUMN landing_site VARCHAR(253);
