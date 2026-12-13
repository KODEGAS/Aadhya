ALTER TABLE iam_users ADD COLUMN password_change_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE iam_users ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE iam_users RENAME COLUMN demo_patient_id TO patient_id;
ALTER TABLE iam_users ADD COLUMN patient_opd VARCHAR(64);
CREATE UNIQUE INDEX iam_users_patient_ix ON iam_users (patient_id) WHERE patient_id IS NOT NULL;

CREATE TABLE iam_login_attempts (
    account_key CHAR(64) PRIMARY KEY,
    attempts INTEGER NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);
