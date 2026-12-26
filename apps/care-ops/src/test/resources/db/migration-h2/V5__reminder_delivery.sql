CREATE TABLE reminder_delivery (
    scope_id VARCHAR(128) NOT NULL,
    reminder_key VARCHAR(200) NOT NULL,
    actor_id VARCHAR(128) NOT NULL,
    first_shown_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (scope_id, reminder_key, actor_id)
);
