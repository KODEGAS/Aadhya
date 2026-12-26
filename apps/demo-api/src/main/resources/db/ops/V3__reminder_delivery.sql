CREATE TABLE reminder_delivery (
    scope_id VARCHAR(64) NOT NULL,
    reminder_key VARCHAR(200) NOT NULL,
    audience VARCHAR(16) NOT NULL CHECK (audience IN ('MOTHER','CARE_TEAM')),
    first_delivered_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (scope_id,reminder_key,audience)
);
