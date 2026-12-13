CREATE TABLE alert (
    id VARCHAR(64) PRIMARY KEY,
    patient_id VARCHAR(64) NOT NULL,
    severity VARCHAR(16) NOT NULL CHECK (severity IN ('INFO','WARNING','CRITICAL')),
    title VARCHAR(220) NOT NULL,
    detail VARCHAR(600) NOT NULL,
    date DATE NOT NULL,
    acknowledged_at TIMESTAMPTZ,
    acknowledged_by VARCHAR(64)
);
CREATE INDEX alert_patient ON alert(patient_id, date DESC);

CREATE TABLE reminder_ack (
    child_id VARCHAR(64) NOT NULL,
    reminder_key VARCHAR(200) NOT NULL,
    actor_id VARCHAR(64) NOT NULL,
    acknowledged_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (child_id, reminder_key)
);

CREATE TABLE collection_state (
    prescription_id VARCHAR(64) PRIMARY KEY,
    patient_id VARCHAR(64) NOT NULL,
    collected BOOLEAN NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE processed_event (
    id UUID PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE operations_audit (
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
CREATE INDEX operations_audit_time ON operations_audit(occurred_at DESC);
