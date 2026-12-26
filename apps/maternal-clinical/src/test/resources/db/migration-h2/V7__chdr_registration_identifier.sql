CREATE TABLE clinical_chdr_identifier (
    registration_key VARCHAR(64) PRIMARY KEY,
    child_id VARCHAR(64) NOT NULL
);
CREATE INDEX clinical_chdr_identifier_child_idx ON clinical_chdr_identifier(child_id);
