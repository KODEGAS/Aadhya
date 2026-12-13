# Kafka Event Contracts

## Integrated demo

`adhya.demo.clinical.v1` uses the [version 1 envelope](adhya-demo-clinical-v1.schema.json). The clinical transaction inserts the projection and outbox row after WSO2 FHIR confirms the write. The publisher waits for Kafka acknowledgment and uses the maternal identifier as the partition key. Care operations record the event ID and update the alert projection in one transaction. Explicitly flagged observations and missed appointments generate demo review alerts.

Delivery is at least once. The outbox retries pending delivery every 15 seconds with a ten-failure limit. The health endpoint exposes failed rows for inspection. The consumer retries three times and publishes exhausted messages to `adhya.demo.clinical.v1.DLT`. An operator can replay a corrected event with the original ID. Use one publisher and the single demo partition to retain the demo ordering guarantees.

## Companion proposal

This is a [companion repository proposal](../../../docs/architecture/companion/README.md). The event list below describes proposed topics and envelopes.

Shared JSON Schemas for all asynchronous events on Apache Kafka. Every event **must** use `fhirPatientId` (or `fhirChildId`) as the Kafka partition key to guarantee per-patient ordering.

## Schemas to Define Here
1. `clinical.patient.upserted.json` — Produced by `clinical-service`; consumed by `care-ops-service` (`patient_summaries`) and `auth-service` (profile link).
2. `clinical.observations.recorded.json` — Produced by `clinical-service`; consumed by `siddhi-cep`, `ml-service`, and `care-ops-service`.
3. `ops.chdr.submitted.json` — Produced by `care-ops-service`; consumed by `siddhi-cep` and `care-ops-service` (audit).
4. `incidents.critical.json` — Produced by `siddhi-cep`; consumed by `care-ops-service` (`alerts`) and `api-gateway` (SSE push).
5. `ml.predictions.weight.json` — Produced by `ml-service`; consumed by `care-ops-service` and `siddhi-cep`.
6. `audit.events.json` — Produced by all services; consumed by `care-ops-service` (`audit_logs`).

## Required Envelope Fields
Every event schema should include:
- `eventId` (UUID — used by consumers for idempotency)
- `eventType` (string)
- `occurredAt` (ISO-8601 UTC timestamp)
- `fhirPatientId` (canonical patient correlation ID)
- `payload` (event-specific object)
