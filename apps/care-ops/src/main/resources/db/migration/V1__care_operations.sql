CREATE TABLE operational_alert (
    id VARCHAR(64) PRIMARY KEY,
    patient_id VARCHAR(128) NOT NULL,
    severity VARCHAR(16) NOT NULL CHECK (severity IN ('INFO','WARNING','CRITICAL')),
    title VARCHAR(220) NOT NULL,
    detail VARCHAR(600) NOT NULL,
    source_event_id UUID NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    acknowledged_at TIMESTAMP WITH TIME ZONE,
    acknowledged_by VARCHAR(128)
);

CREATE UNIQUE INDEX operational_alert_source ON operational_alert(source_event_id);
CREATE INDEX operational_alert_patient ON operational_alert(patient_id, occurred_at DESC);

CREATE TABLE processed_event (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(120) NOT NULL,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
