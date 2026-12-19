# Maternal Clinical Service

Spring Boot service boundary for maternal clinical workflows and the approved FHIR
adapter. Clinical facts represented by FHIR resources remain canonical in WSO2 FHIR;
local journal and projection data must be documented, rebuildable, and keyed by FHIR
logical IDs.

The service provides clinic-scoped pregnancy, delivery, and postpartum visit workflows.
Postpartum records are stored as FHIR `Encounter` resources linked to the pregnancy
`EpisodeOfCare`, with a local index, idempotency record, provenance, and outbox event.

## Run

```sh
mvn -f apps/maternal-clinical/pom.xml spring-boot:run
```

The default port is `8082`. Configure `ADHYA_CLINICAL_PORT` and `ADHYA_FHIR_URL`
through the environment. Do not place credentials or real healthcare data in local
configuration or fixtures.

## Boundary

- Owns maternal, pregnancy, delivery, and child-linking clinical commands.
- Owns postpartum visit recording and retrieval after a delivery is recorded.
- Writes canonical clinical facts through the FHIR adapter.
- Publishes versioned events through a transactional outbox.
- Enforces patient, clinic, role, and mother-child authorization server-side.
- Does not own IAM tables or care-operations workflow state.

### Postpartum visits

- `GET /api/v1/pregnancies/{id}/postpartum-visits` lists visits for an authorized pregnancy.
- `POST /api/v1/pregnancies/{id}/postpartum-visits` records a completed visit and requires an `Idempotency-Key`.
- A visit must be dated on or after the recorded delivery and cannot be future-dated. The service derives `dayAfterBirth` from those dates.
- Required visit fields: date, blood pressure, temperature in Celsius, uterine findings, lochia findings, breastfeeding status, and an integer EPDS score from 0 to 30. Family-planning notes are optional.
- Records use FHIR `Encounter` with `episodeOfCare` pointing to the pregnancy. Each write includes provenance and emits `clinical.postpartum.recorded.v1`.

### Mother registration

- `POST /api/v1/patients/mothers` requires `name`, `dob`, `opd`, `bloodGroup`, and `district`. Blood group must be one of `A+`, `A-`, `B+`, `B-`, `AB+`, `AB-`, `O+`, or `O-`; district is limited to 60 characters.
- District maps to `Patient.address[0].district`; the clinic identifier is taken from the authenticated actor and maps to `Patient.managingOrganization.identifier`, regardless of any clinic value in the request.
- Blood group is represented by an `Observation` with LOINC `882-1` (“ABO and Rh group [Type] in Blood”) referencing the Patient. LOINC `882-1` is the observation code, while the accepted blood group is its coded-text result.
- Non-empty `midwife` values are currently rejected until IAM provides a contract to verify that the user exists and has the MIDWIFE role. IAM user IDs must not be treated as FHIR Practitioner logical IDs.
- Mother-list/search backed by a local clinical-payload projection is not implemented. The V5 migration keeps clinical payloads on FHIR; an approved architecture decision is required before adding that projection.

- **Runtime:** Java 25, Spring Boot 3.
- **FHIR client:** HAPI FHIR R4 client calling the private WSO2 FHIR Server endpoint. HAPI is a client library here, not a server.
- **Ownership:** FHIR owns Patient demographics and clinical facts. The service database may own OPD sequence/idempotency metadata and an event outbox, but not a second editable patient record.
- **Security:** Validate IAM-issued JWTs and enforce role plus clinic scope in this service. The exact IAM claims must be agreed with the IAM owner before end-to-end integration.

See [the implementation plan](../../docs/architecture/maternal-clinical-implementation-plan.md) and [ADR-0002](../../docs/architecture/ADR/ADR-0002-wso2-fhir-server.md). The API is not production-ready until the IAM contract, Organization resources, and OPD identifier system are approved.
