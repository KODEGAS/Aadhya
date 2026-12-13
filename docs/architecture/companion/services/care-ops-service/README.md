# Care Ops & CHDR Service (`care-ops-service`)

**Stack:** Node.js + TypeScript + Express/Fastify + Mongoose + MongoDB (`adhya_ops`) + KafkaJS

## Purpose
Owns operational workflows, flexible CHDR records, Siddhi-generated alerts, the fast `patient_summaries` read model, and immutable `audit_logs`.

## How to Implement
1. **Initialize Project:** `npm init -y` with TypeScript, `mongoose`, `kafkajs`, `zod`, and `fastify` (or `express`).
2. **Mongoose Models (`src/models/`):**
   - `PatientSummary`: `fhirPatientId` (unique index), `opd`, `name`, `clinic`, `midwife`, `risk`, `latestWeight`, `latestBP`, `openAlertCount`, `mlRiskScore`.
   - `Appointment`: `fhirPatientId` (indexed), `date`, `time`, `type`, `clinic`, `provider`, `status`.
   - `ChdrRecord`: `fhirChildId` (indexed), `collection` (`visits`, `feeding`, `supplements`, `assessments`, `dental`, `risks`, `special`), `payload`, `history[]` (append-only audit trail matching `src/lib/chdr/store.ts`).
   - `Alert`: `fhirPatientId`, `severity`, `ruleName`, `title`, `detail`, `acknowledged`, `acknowledgedBy`.
   - `AuditLog`: `eventId` (unique), `at`, `actor`, `role`, `action`, `resource`, `outcome`.
3. **Kafka Consumers (`src/consumers/`):**
   - Idempotently upsert `PatientSummary` on `clinical.patient.upserted`, `clinical.observations.recorded`, and `ml.predictions.weight`.
   - Save `Alert` and increment `openAlertCount` on `incidents.critical`.
   - Persist `AuditLog` on `audit.events`.
4. **REST Routes (`src/routes/`):**
   - `GET /patients/summaries`, `GET/POST /appointments`, `GET/POST/PATCH /children/{id}/chdr`, `GET/PATCH /alerts/{id}/ack`, `GET /events` (audit feed).
   - Validate `fhirPatientId` exists in `PatientSummary` before creating operational records.
5. **Containerization:** Add `Dockerfile` and wire into `docker-compose.yml`.
