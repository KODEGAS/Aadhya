# Maternal Clinical Service

Spring Boot service boundary for maternal clinical workflows and the approved FHIR
adapter. Clinical facts represented by FHIR resources remain canonical in WSO2 FHIR;
local journal and projection data must be documented, rebuildable, and keyed by FHIR
logical IDs.

This first slice provides an independently buildable service and a liveness endpoint.
Clinical routes, persistence migrations, FHIR profiles, and authorization filters are
introduced in subsequent extraction steps. Until then, `apps/demo-api` remains the
authoritative implementation for the integrated workspace.

## Run

```sh
mvn -f apps/maternal-clinical/pom.xml spring-boot:run
```

The default port is `8082`. Configure `ADHYA_CLINICAL_PORT` and `ADHYA_FHIR_URL`
through the environment. Do not place credentials or real healthcare data in local
configuration or fixtures.

## Boundary

- Owns maternal, pregnancy, delivery, and child-linking clinical commands.
- Writes canonical clinical facts through the FHIR adapter.
- Publishes versioned events through a transactional outbox.
- Enforces patient, clinic, role, and mother-child authorization server-side.
- Does not own IAM tables or care-operations workflow state.

### Pregnancy creation

- `POST /api/v1/patients/mothers/{id}/pregnancies` requires `lmp`, `gravida`, and `para`. LMP must be a valid ISO date and cannot be in the future. `para` cannot be greater than `gravida`.
- `edd` is optional. When omitted, it is calculated as LMP plus 280 days. A supplied EDD cannot be before LMP.
- `riskFactors` is an optional list of at most 10 short text values (100 characters or fewer). Each value maps to a FHIR `Condition` resource linked from the pregnancy `EpisodeOfCare.diagnosis`.
- Gestational age and trimester are calculated when the pregnancy is read. Gestational age is based on elapsed days from LMP: trimester 1 ends at 13 weeks 6 days, trimester 2 ends at 27 weeks 6 days, and trimester 3 follows. They are not stored as clinical facts.
- Pregnancy reads and writes remain restricted to providers or admins from the mother's clinic. Wrong-clinic access returns 403.
The maternal clinical service will provide maternal-care APIs and call WSO2 FHIR Server as the canonical FHIR R4 store. The planned first slice registers and retrieves clinic-scoped mother `Patient` resources; it does not implement pregnancy workflows or mother self-service access.

- **Runtime:** Java 21, Spring Boot 3.
- **FHIR client:** HAPI FHIR R4 client calling the private WSO2 FHIR Server endpoint. HAPI is a client library here, not a server.
- **Ownership:** FHIR owns Patient demographics and clinical facts. The service database may own OPD sequence/idempotency metadata and an event outbox, but not a second editable patient record.
- **Security:** Validate IAM-issued JWTs and enforce role plus clinic scope in this service. The exact IAM claims must be agreed with the IAM owner before end-to-end integration.

See [the implementation plan](../../docs/architecture/maternal-clinical-implementation-plan.md) and [ADR-0002](../../docs/architecture/ADR/ADR-0002-wso2-fhir-server.md). The API is not production-ready until the IAM contract, Organization resources, and OPD identifier system are approved.
