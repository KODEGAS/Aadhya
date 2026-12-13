CREATE TABLE processed_event (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(120) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE derived_incident (
    id UUID PRIMARY KEY,
    source_event_id UUID NOT NULL,
    patient_id VARCHAR(128) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    rule_name VARCHAR(120) NOT NULL,
    title VARCHAR(220) NOT NULL,
    detail VARCHAR(600) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (source_event_id, rule_name)
);
