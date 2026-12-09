CREATE TABLE opd_sequences (
    sequence_year SMALLINT PRIMARY KEY CHECK (sequence_year BETWEEN 2000 AND 9999),
    last_value BIGINT NOT NULL CHECK (last_value >= 0)
);

CREATE TABLE registration_commands (
    id BIGSERIAL PRIMARY KEY,
    caller_subject VARCHAR(255) NOT NULL,
    idempotency_key_hash CHAR(64) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    opd_identifier VARCHAR(32) NOT NULL UNIQUE,
    fhir_patient_id VARCHAR(64),
    state VARCHAR(16) NOT NULL CHECK (state IN ('PENDING', 'COMPLETED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    UNIQUE (caller_subject, idempotency_key_hash),
    CHECK ((state = 'PENDING' AND completed_at IS NULL) OR
           (state = 'COMPLETED' AND fhir_patient_id IS NOT NULL AND completed_at IS NOT NULL))
);

CREATE INDEX registration_commands_created_at_idx ON registration_commands (created_at);

CREATE TABLE maternal_audit_events (
    id BIGSERIAL PRIMARY KEY,
    actor_subject VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL CHECK (action IN ('PATIENT_REGISTERED', 'PATIENT_READ')),
    fhir_patient_id VARCHAR(64) NOT NULL,
    clinic_organization_id VARCHAR(64) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX maternal_audit_events_patient_time_idx
    ON maternal_audit_events (fhir_patient_id, occurred_at DESC);
CREATE INDEX maternal_audit_events_actor_time_idx
    ON maternal_audit_events (actor_subject, occurred_at DESC);
