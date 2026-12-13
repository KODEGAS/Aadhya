# Fast Incident Engine (`siddhi-cep`)

**Stack:** WSO2 Siddhi / Streaming Integrator

## Purpose
Performs sub-second Complex Event Processing (CEP) over Kafka streams to detect critical maternal and child health incidents in real time.

## How to Implement
1. **Create Siddhi App (`apps/incidents.siddhi`):**
   - **Kafka Sources:**
     - `ObservationStream` subscribed to `clinical.observations.recorded`
     - `ChdrStream` subscribed to `ops.chdr.submitted`
     - `MlRiskStream` subscribed to `ml.predictions.weight`
   - **Kafka Sink:**
     - `CriticalIncidentStream` publishing to `incidents.critical` (keyed by `fhirPatientId`)
2. **Core CEP Rules to Define:**
   - **Hypertensive Crisis:** `ObservationStream[loinc == '85354-9' and systolic >= 140]` → emit `CRITICAL` incident.
   - **Rapid Weight Spike:** Sliding time window (`window.time(14 days)`) comparing consecutive weight observations (`loinc == '29463-7'`) for a `fhirPatientId` where delta exceeds threshold → emit `WARNING` / `CRITICAL`.
   - **High ML Risk Escalation:** `MlRiskStream[riskLevel == 'HIGH']` → emit `WARNING` incident.
   - **CHDR Red Flags:** `ChdrStream[hasRedFlag == true]` → emit `WARNING` incident.
3. **Containerization:** Add `Dockerfile` based on WSO2 Streaming Integrator / Siddhi Runner with the Kafka extension enabled and mount `apps/` in `docker-compose.yml`.
