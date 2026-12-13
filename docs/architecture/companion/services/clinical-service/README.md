# Clinical & FHIR Service (`clinical-service`)

**Stack:** Go + PostgreSQL (Outbox) + WSO2 FHIR Server (`http://fhir-server:9090/fhir/r4`) + Kafka

## Purpose
Canonical clinical API wrapping WSO2 FHIR R4. Ensures all clinical writes succeed in FHIR **before** emitting domain events to Kafka.

## How to Implement
1. **Initialize Go module:** `go mod init adhya/clinical-service`.
2. **WSO2 FHIR Client:**
   - Map frontend DTOs (`Mother`, `Pregnancy`, `Observation`, `Child`, `Vaccination`, `Medication`) to FHIR R4 resources (`Patient`, `Condition`, `Observation` with LOINC codes, `RelatedPerson`, `Immunization`, `MedicationRequest`).
3. **Endpoints (from `docs/api-integration.md`):**
   - `POST /patients/mothers` & `GET /patients/mothers/{id}`
   - `POST /patients/mothers/{id}/pregnancies`
   - `POST /pregnancies/{id}/observations`
   - `POST /pregnancies/{id}/delivery`
   - `GET /fhir/Patient/{id}` (proxy `$everything` / `Patient/{id}` from WSO2 FHIR)
4. **Transactional Outbox (Zero-Orphan Guarantee):**
   - After WSO2 FHIR returns `201 Created` with the canonical `fhirPatientId`, record an `outbox_events` row and publish to Kafka (`clinical.patient.upserted`, `clinical.observations.recorded`, `audit.events`) partitioned by `fhirPatientId`.
   - If FHIR rejects the write (e.g., `refIntegrityOnWrite` failure), do **not** emit any Kafka event.
5. **Containerization:** Add a multi-stage `Dockerfile` and wire into `docker-compose.yml`.
