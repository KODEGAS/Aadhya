-- Identifier index only. The clinical payload stays on the FHIR resource.
ALTER TABLE clinical_command ADD COLUMN fhir_resource_type VARCHAR(64);
ALTER TABLE clinical_command ADD COLUMN fhir_resource_id VARCHAR(128);
ALTER TABLE clinical_command ADD COLUMN subject_fhir_id VARCHAR(128);

CREATE TABLE clinical_index (
    kind VARCHAR(32) NOT NULL,
    id VARCHAR(64) NOT NULL,
    mother_id VARCHAR(64),
    clinic VARCHAR(160),
    link_id VARCHAR(64),
    fhir_resource_type VARCHAR(64) NOT NULL,
    fhir_resource_id VARCHAR(128) NOT NULL,
    subject_fhir_id VARCHAR(128) NOT NULL,
    PRIMARY KEY (kind, id),
    UNIQUE (fhir_resource_type, fhir_resource_id)
);

CREATE TABLE clinical_opd (
    opd_key VARCHAR(64) PRIMARY KEY,
    mother_id VARCHAR(64) NOT NULL
);

CREATE INDEX clinical_index_clinic ON clinical_index(clinic, kind);
CREATE INDEX clinical_index_link ON clinical_index(kind, link_id);
CREATE INDEX clinical_index_subject ON clinical_index(subject_fhir_id, kind);
