-- Plan PR 7b (ADR 0054): the session lives in HttpOnly cookies. A short-lived access token (a JWT, never stored) and a
-- refresh token that is replaced each time it is used. Only the SHA-256 of a refresh token is kept, so a copy of this
-- table can't sign anyone in. Each sign-in starts a family; using a token that was already replaced (outside a short
-- grace window for two tabs refreshing at once) means it was copied, and the whole family is revoked.
-- Expand-only: a new table. Older builds don't know it and keep working with bearer tokens.
CREATE TABLE auth_refresh_token (
    id          BIGSERIAL   PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id   UUID        NOT NULL,
    token_hash  CHAR(64)    NOT NULL UNIQUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ NOT NULL,
    -- set when this token was exchanged for the next one in its family
    used_at     TIMESTAMPTZ,
    -- set by sign-out, a password reset, or reuse of a replaced token
    revoked_at  TIMESTAMPTZ
);

CREATE INDEX idx_auth_refresh_token_user ON auth_refresh_token (user_id);
CREATE INDEX idx_auth_refresh_token_family ON auth_refresh_token (family_id);
