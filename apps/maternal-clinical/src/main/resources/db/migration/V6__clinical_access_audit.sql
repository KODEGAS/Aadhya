CREATE TABLE clinical_access_audit (
    id UUID PRIMARY KEY,
    actor_id VARCHAR(128) NOT NULL,
    role VARCHAR(32) NOT NULL,
    action VARCHAR(64) NOT NULL,
    resource VARCHAR(180) NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX clinical_access_audit_time_idx ON clinical_access_audit(occurred_at);
