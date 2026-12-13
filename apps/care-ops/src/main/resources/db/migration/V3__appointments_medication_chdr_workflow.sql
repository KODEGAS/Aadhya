CREATE TABLE appointment_workflow (
    id VARCHAR(64) PRIMARY KEY,
    request_id VARCHAR(80) NOT NULL UNIQUE,
    fhir_appointment_id VARCHAR(128) NOT NULL UNIQUE,
    fhir_patient_id VARCHAR(128) NOT NULL,
    pregnancy_id VARCHAR(64),
    child_fhir_id VARCHAR(128),
    clinic VARCHAR(160) NOT NULL,
    requested_by_user_id VARCHAR(128) NOT NULL,
    assigned_to_user_id VARCHAR(128),
    status VARCHAR(32) NOT NULL CHECK (status IN ('BOOKED','RESCHEDULED','CANCELLED','COMPLETED','NO_SHOW')),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (ends_at > starts_at)
);
CREATE INDEX appointment_workflow_patient ON appointment_workflow(fhir_patient_id, starts_at DESC);

CREATE TABLE medication_collection (
    id VARCHAR(64) PRIMARY KEY,
    request_id VARCHAR(80) NOT NULL UNIQUE,
    medication_request_fhir_id VARCHAR(128) NOT NULL,
    medication_dispense_fhir_id VARCHAR(128),
    fhir_patient_id VARCHAR(128) NOT NULL,
    clinic VARCHAR(160) NOT NULL,
    requested_by_user_id VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('BOOKED','READY','COLLECTED','CANCELLED')),
    slot_start TIMESTAMPTZ NOT NULL,
    slot_end TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (slot_end > slot_start)
);
CREATE INDEX medication_collection_patient ON medication_collection(fhir_patient_id, slot_start DESC);

CREATE TABLE operational_chdr_task (
    id VARCHAR(64) PRIMARY KEY,
    child_fhir_id VARCHAR(128) NOT NULL,
    source_fhir_resource_id VARCHAR(128),
    assigned_to_user_id VARCHAR(128),
    created_by_user_id VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('OPEN','IN_PROGRESS','COMPLETED','CANCELLED')),
    due_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE reminder (
    id VARCHAR(64) PRIMARY KEY,
    fhir_patient_id VARCHAR(128) NOT NULL,
    source_resource_id VARCHAR(128) NOT NULL,
    reminder_type VARCHAR(64) NOT NULL,
    created_by_user_id VARCHAR(128) NOT NULL,
    status VARCHAR(32) NOT NULL CHECK (status IN ('SCHEDULED','DELIVERED','ACKNOWLEDGED','FAILED')),
    scheduled_at TIMESTAMPTZ NOT NULL,
    delivered_at TIMESTAMPTZ,
    acknowledged_at TIMESTAMPTZ
);
