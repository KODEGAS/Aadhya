ALTER TABLE iam_users ADD COLUMN display_name VARCHAR(100);
ALTER TABLE iam_users ADD COLUMN clinic VARCHAR(120);
ALTER TABLE iam_users ADD COLUMN demo_persona VARCHAR(20) UNIQUE;
ALTER TABLE iam_users ADD COLUMN demo_patient_id VARCHAR(64);
ALTER TABLE iam_users ADD COLUMN last_login_at TIMESTAMPTZ;

CREATE TABLE spring_session (
    primary_id CHAR(36) PRIMARY KEY,
    session_id CHAR(36) NOT NULL UNIQUE,
    creation_time BIGINT NOT NULL,
    last_access_time BIGINT NOT NULL,
    max_inactive_interval INTEGER NOT NULL,
    expiry_time BIGINT NOT NULL,
    principal_name VARCHAR(100)
);

CREATE INDEX spring_session_ix_expiry ON spring_session (expiry_time);
CREATE INDEX spring_session_ix_principal ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36) NOT NULL REFERENCES spring_session (primary_id) ON DELETE CASCADE,
    attribute_name VARCHAR(200) NOT NULL,
    attribute_bytes BYTEA NOT NULL,
    PRIMARY KEY (session_primary_id, attribute_name)
);
