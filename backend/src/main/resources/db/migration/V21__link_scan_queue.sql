-- LinkGuard (plan PR 3, ADR 0031): the durable scan queue, and the evidence each finished scan leaves behind.
--
-- A job moves QUEUED -> RUNNING (claimed: a lease token and an expiry) -> SUCCEEDED | FAILED | CANCELLED.
-- A RUNNING job whose lease has expired belongs to a worker that died; it's claimed again.
-- Every time decision here uses the database clock (now()), so replicas with skewed clocks agree on leases.
--
-- Expand-only: new tables, nothing in `urls` changes, so 576cfcc (the rollback target) never sees them. Its deletes
-- of links still work, and take the jobs and results with them (ON DELETE CASCADE).
CREATE TABLE link_scan_job (
    id                  BIGSERIAL PRIMARY KEY,
    url_id              BIGINT      NOT NULL REFERENCES urls (id) ON DELETE CASCADE,
    -- the destination this job checks; a result for an older destination is never published
    destination_version INTEGER     NOT NULL,
    trigger             VARCHAR(16) NOT NULL,
    state               VARCHAR(16) NOT NULL DEFAULT 'QUEUED',
    -- claims so far; a claim beyond the limit runs nothing and fails the job
    attempts            INTEGER     NOT NULL DEFAULT 0,
    run_after           TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_until         TIMESTAMPTZ,
    lease_token         UUID,
    -- a short code (exception type or stage code), never a message: messages can carry the URL
    failure_code        VARCHAR(64),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at         TIMESTAMPTZ,
    CONSTRAINT link_scan_job_trigger_check CHECK (trigger IN ('CREATED', 'SCHEDULED', 'MANUAL', 'REPORT')),
    CONSTRAINT link_scan_job_state_check
        CHECK (state IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    -- a running job always has a lease; nothing else does
    CONSTRAINT link_scan_job_lease_check
        CHECK ((state = 'RUNNING') = (lease_token IS NOT NULL AND lease_until IS NOT NULL))
);

-- At most one outstanding job per link and destination: a second enqueue is a no-op (ON CONFLICT DO NOTHING)
CREATE UNIQUE INDEX uq_link_scan_job_outstanding ON link_scan_job (url_id, destination_version)
    WHERE state IN ('QUEUED', 'RUNNING');

-- What a claim looks for: due queued jobs, and running jobs whose lease ran out. Finished jobs stay out of both.
CREATE INDEX idx_link_scan_job_due ON link_scan_job (run_after) WHERE state = 'QUEUED';
CREATE INDEX idx_link_scan_job_lease ON link_scan_job (lease_until) WHERE state = 'RUNNING';
CREATE INDEX idx_link_scan_job_url ON link_scan_job (url_id);

-- One row per published scan (job_id is unique: a result is applied at most once, whatever the worker count).
-- Bounded facts and hashes only; raw page content is never stored.
CREATE TABLE link_scan_result (
    id                  BIGSERIAL PRIMARY KEY,
    job_id              BIGINT      NOT NULL UNIQUE REFERENCES link_scan_job (id) ON DELETE CASCADE,
    url_id              BIGINT      NOT NULL REFERENCES urls (id) ON DELETE CASCADE,
    destination_version INTEGER     NOT NULL,
    policy_version      VARCHAR(16) NOT NULL,
    -- what the scan concluded; the link's applied state can differ (a block is never lifted by a scan)
    decision            VARCHAR(16) NOT NULL,
    risk_band           VARCHAR(16),
    reason_codes        JSONB       NOT NULL DEFAULT '[]',
    evidence            JSONB       NOT NULL DEFAULT '{}',
    ai_used             BOOLEAN     NOT NULL DEFAULT FALSE,
    provider            VARCHAR(32),
    observed_at         TIMESTAMPTZ NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT link_scan_result_decision_check CHECK (decision IN ('ALLOWED', 'REVIEW', 'BLOCKED', 'UNKNOWN')),
    CONSTRAINT link_scan_result_evidence_size CHECK (octet_length(evidence::text) <= 16384),
    CONSTRAINT link_scan_result_reasons_size CHECK (octet_length(reason_codes::text) <= 2048)
);

CREATE INDEX idx_link_scan_result_url ON link_scan_result (url_id, created_at DESC);
