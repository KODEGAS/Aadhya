CREATE TABLE iam_users (
    id UUID PRIMARY KEY,
    username VARCHAR(80) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    credentials_changed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_iam_users_username UNIQUE (username),
    CONSTRAINT uq_iam_users_email UNIQUE (email)
);

CREATE TABLE iam_roles (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    description VARCHAR(255),
    system_role BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_iam_roles_code UNIQUE (code)
);

CREATE TABLE iam_permissions (
    id UUID PRIMARY KEY,
    code VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_iam_permissions_code UNIQUE (code)
);

CREATE TABLE iam_user_roles (
    user_id UUID NOT NULL REFERENCES iam_users (id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES iam_roles (id) ON DELETE RESTRICT,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    assigned_by UUID REFERENCES iam_users (id) ON DELETE SET NULL,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE iam_role_permissions (
    role_id UUID NOT NULL REFERENCES iam_roles (id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES iam_permissions (id) ON DELETE CASCADE,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    assigned_by UUID REFERENCES iam_users (id) ON DELETE SET NULL,
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE iam_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES iam_users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    revoke_reason VARCHAR(80),
    ip_address VARCHAR(45),
    user_agent VARCHAR(512),
    CONSTRAINT ck_iam_sessions_expiry CHECK (expires_at > created_at)
);

CREATE INDEX idx_iam_sessions_user_active
    ON iam_sessions (user_id, expires_at)
    WHERE revoked_at IS NULL;

CREATE TABLE iam_refresh_tokens (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES iam_sessions (id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    replaced_by UUID REFERENCES iam_refresh_tokens (id),
    CONSTRAINT uq_iam_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT ck_iam_refresh_tokens_expiry CHECK (expires_at > issued_at)
);

CREATE INDEX idx_iam_refresh_tokens_session
    ON iam_refresh_tokens (session_id, expires_at);

CREATE TABLE iam_audit_events (
    id UUID PRIMARY KEY,
    actor_user_id UUID REFERENCES iam_users (id) ON DELETE SET NULL,
    event_type VARCHAR(100) NOT NULL,
    outcome VARCHAR(32) NOT NULL,
    target_type VARCHAR(80),
    target_id VARCHAR(128),
    request_id VARCHAR(128),
    ip_address VARCHAR(45),
    user_agent VARCHAR(512),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb
);

CREATE INDEX idx_iam_audit_events_occurred_at
    ON iam_audit_events (occurred_at DESC);

CREATE INDEX idx_iam_audit_events_actor
    ON iam_audit_events (actor_user_id, occurred_at DESC);

INSERT INTO iam_roles (id, code, description) VALUES
    ('10000000-0000-4000-8000-000000000001', 'DOCTOR', 'Healthcare provider with doctor responsibilities'),
    ('10000000-0000-4000-8000-000000000002', 'MOTHER_CAREGIVER', 'Mother or authorized caregiver'),
    ('10000000-0000-4000-8000-000000000003', 'CLINIC_STAFF', 'Clinic administration and operational staff'),
    ('10000000-0000-4000-8000-000000000004', 'MIDWIFE', 'Midwife providing maternal and newborn care'),
    ('10000000-0000-4000-8000-000000000005', 'ADMIN', 'Platform administrator');
