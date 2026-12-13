CREATE TABLE clinical_record (
    kind VARCHAR(32) NOT NULL,
    id VARCHAR(64) NOT NULL,
    mother_id VARCHAR(64),
    payload JSONB NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    fhir_resource_type VARCHAR(64) NOT NULL,
    fhir_resource_id VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (kind, id),
    UNIQUE (fhir_resource_type, fhir_resource_id)
);

CREATE INDEX clinical_record_mother ON clinical_record(mother_id, kind);
CREATE UNIQUE INDEX clinical_record_mother_opd
    ON clinical_record ((lower(payload->>'opd')))
    WHERE kind = 'mother';

CREATE TABLE clinical_command (
    request_id VARCHAR(80) PRIMARY KEY,
    kind VARCHAR(32) NOT NULL,
    record_id VARCHAR(64) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    state VARCHAR(16) NOT NULL CHECK (state IN ('APPLIED','FAILED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clinical_outbox (
    event_id UUID PRIMARY KEY,
    partition_key VARCHAR(128) NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    payload JSONB NOT NULL,
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
