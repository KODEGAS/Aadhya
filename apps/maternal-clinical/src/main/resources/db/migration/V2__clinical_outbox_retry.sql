ALTER TABLE clinical_outbox ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE clinical_outbox ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE clinical_outbox ADD COLUMN dead_lettered_at TIMESTAMPTZ;
ALTER TABLE clinical_outbox ADD COLUMN last_error VARCHAR(600);

CREATE INDEX clinical_outbox_pending
    ON clinical_outbox(next_attempt_at)
    WHERE published_at IS NULL AND dead_lettered_at IS NULL;
