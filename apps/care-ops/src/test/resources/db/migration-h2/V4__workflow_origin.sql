ALTER TABLE appointment_workflow ADD COLUMN command_hash VARCHAR(64);
ALTER TABLE medication_collection ADD COLUMN command_hash VARCHAR(64);

CREATE TABLE ops_command (
    request_id VARCHAR(80) PRIMARY KEY,
    command_hash VARCHAR(64) NOT NULL,
    resource_type VARCHAR(64) NOT NULL,
    resource_id VARCHAR(128) NOT NULL
);

CREATE TABLE reminder_ack (
    child_id VARCHAR(128) NOT NULL,
    reminder_key VARCHAR(200) NOT NULL,
    actor_id VARCHAR(128) NOT NULL,
    acknowledged_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (child_id, reminder_key)
);
