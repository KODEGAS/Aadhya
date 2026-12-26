CREATE TABLE fhir_audit_outbox (
    id UUID PRIMARY KEY,
    payload JSONB NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    retry_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    failed_at TIMESTAMPTZ
);
CREATE INDEX fhir_audit_outbox_pending ON fhir_audit_outbox(retry_at)
    WHERE published_at IS NULL AND failed_at IS NULL;
