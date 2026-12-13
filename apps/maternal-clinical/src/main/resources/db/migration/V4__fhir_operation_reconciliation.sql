CREATE TABLE fhir_operation (
    operation_id UUID PRIMARY KEY,
    request_id VARCHAR(80) NOT NULL UNIQUE,
    actor_user_id VARCHAR(128) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    subject_fhir_id VARCHAR(128) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(128) NOT NULL,
    state VARCHAR(32) NOT NULL CHECK (state IN ('PENDING','FHIR_CONFIRMED','LOCAL_CONFIRMED','RECONCILIATION_REQUIRED','FAILED','RESOLVED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(600),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX fhir_operation_reconcile ON fhir_operation(state, next_attempt_at);

CREATE TABLE fhir_resource_version (
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(128) NOT NULL,
    version_id VARCHAR(128),
    last_updated TIMESTAMPTZ,
    response_hash CHAR(64) NOT NULL,
    observed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (resource_type, resource_id)
);
