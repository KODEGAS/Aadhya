CREATE TABLE record_projection (
    kind VARCHAR(32) NOT NULL,
    id VARCHAR(64) NOT NULL,
    patient_id VARCHAR(64) NOT NULL,
    child_id VARCHAR(64),
    payload JSONB NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (kind, id)
);
CREATE INDEX record_projection_patient ON record_projection(patient_id, kind);
CREATE INDEX record_projection_child ON record_projection(child_id, kind) WHERE child_id IS NOT NULL;
CREATE UNIQUE INDEX unique_child_registration ON record_projection (lower(payload->>'regNo')) WHERE kind = 'children';
CREATE UNIQUE INDEX unique_growth_date ON record_projection(child_id, (payload->>'date')) WHERE kind = 'growth';
CREATE UNIQUE INDEX unique_vaccine_code ON record_projection(child_id, (payload->>'code')) WHERE kind = 'vaccines';
CREATE UNIQUE INDEX unique_visit_number ON record_projection(child_id, (payload->>'n')) WHERE kind = 'visits';
CREATE UNIQUE INDEX unique_maternal_opd ON record_projection(lower(payload->>'opd')) WHERE kind = 'mothers';

CREATE TABLE fhir_command (
    id UUID PRIMARY KEY,
    kind VARCHAR(32) NOT NULL,
    record_id VARCHAR(64) NOT NULL,
    patient_id VARCHAR(64) NOT NULL,
    child_id VARCHAR(64),
    payload JSONB NOT NULL,
    resources JSONB NOT NULL,
    version INTEGER NOT NULL CHECK (version > 0),
    actor VARCHAR(100) NOT NULL,
    actor_id VARCHAR(64) NOT NULL,
    actor_role VARCHAR(24) NOT NULL,
    action VARCHAR(32) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    event_enabled BOOLEAN NOT NULL,
    state VARCHAR(15) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','APPLIED','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    retry_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX single_pending_record ON fhir_command(kind,record_id) WHERE state = 'PENDING';
CREATE INDEX fhir_command_retry ON fhir_command(retry_at) WHERE state = 'PENDING';

CREATE TABLE event_outbox (
    id UUID PRIMARY KEY,
    partition_key VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0,
    retry_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    dead_lettered_at TIMESTAMPTZ
);
CREATE INDEX event_outbox_pending ON event_outbox(created_at) WHERE published_at IS NULL AND dead_lettered_at IS NULL;

CREATE TABLE clinical_audit (
    id UUID PRIMARY KEY,
    actor_id VARCHAR(64) NOT NULL,
    actor VARCHAR(100) NOT NULL,
    role VARCHAR(24) NOT NULL,
    action VARCHAR(32) NOT NULL,
    resource VARCHAR(140) NOT NULL,
    outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('SUCCESS','DENIED')),
    request_id VARCHAR(100),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX clinical_audit_time ON clinical_audit(occurred_at DESC);
