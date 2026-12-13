ALTER TABLE clinical_record ADD COLUMN actor_user_id VARCHAR(128);
ALTER TABLE clinical_record ADD COLUMN actor_role VARCHAR(32);
ALTER TABLE clinical_record ADD COLUMN actor_clinic VARCHAR(160);
ALTER TABLE clinical_record ADD COLUMN subject_fhir_id VARCHAR(128);
ALTER TABLE clinical_record ADD COLUMN correlation_id VARCHAR(80);
ALTER TABLE clinical_record ALTER COLUMN actor_user_id SET NOT NULL;
ALTER TABLE clinical_record ALTER COLUMN actor_role SET NOT NULL;
ALTER TABLE clinical_record ALTER COLUMN subject_fhir_id SET NOT NULL;

ALTER TABLE clinical_command ADD COLUMN actor_user_id VARCHAR(128);
ALTER TABLE clinical_command ADD COLUMN actor_role VARCHAR(32);
ALTER TABLE clinical_command ADD COLUMN correlation_id VARCHAR(80);
ALTER TABLE clinical_command ALTER COLUMN actor_user_id SET NOT NULL;
ALTER TABLE clinical_command ALTER COLUMN actor_role SET NOT NULL;

CREATE TABLE clinical_provenance (
    command_id VARCHAR(80) PRIMARY KEY,
    fhir_provenance_id VARCHAR(128) NOT NULL,
    actor_user_id VARCHAR(128) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    subject_fhir_id VARCHAR(128) NOT NULL,
    source_event_id UUID,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX clinical_record_subject ON clinical_record(subject_fhir_id, kind);

CREATE TABLE clinical_medication_request (
    id VARCHAR(64) PRIMARY KEY,
    fhir_resource_id VARCHAR(128) NOT NULL UNIQUE,
    subject_fhir_id VARCHAR(128) NOT NULL,
    pregnancy_id VARCHAR(64),
    actor_user_id VARCHAR(128) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical_chdr_record (
    id VARCHAR(64) PRIMARY KEY,
    fhir_resource_type VARCHAR(64) NOT NULL,
    fhir_resource_id VARCHAR(128) NOT NULL UNIQUE,
    subject_fhir_id VARCHAR(128) NOT NULL,
    actor_user_id VARCHAR(128) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    encounter_fhir_id VARCHAR(128),
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
