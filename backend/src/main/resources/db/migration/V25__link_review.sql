-- LinkGuard (plan PR 10, ADR 0050): a person decides what the checks couldn't settle, and what visitors reported.
-- An operator is a user with role ADMIN, set by hand (docs/operations/review.md); there's no way to become one through the API.
-- Every decision is kept: who, what, from which state, why, and the versions it applied to. The destination version lets a
-- later check tell that a person already allowed this destination. Expand-only; unknown to 576cfcc (the rollback target).
ALTER TABLE users ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'USER';
ALTER TABLE users ADD CONSTRAINT users_role_check CHECK (role IN ('USER', 'ADMIN'));

CREATE TABLE link_review_decision (
    id                   BIGSERIAL    PRIMARY KEY,
    url_id               BIGINT       NOT NULL REFERENCES urls (id) ON DELETE CASCADE,
    operator_id          BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    decision             VARCHAR(8)   NOT NULL CHECK (decision IN ('ALLOW', 'BLOCK')),
    from_state           VARCHAR(16)  NOT NULL,
    reason               VARCHAR(500) NOT NULL,
    security_version     BIGINT       NOT NULL,
    destination_version  INT          NOT NULL,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_link_review_decision_url ON link_review_decision (url_id, created_at);
