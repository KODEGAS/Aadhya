# Maternal Clinical Service: Implementation Plan

## Implementation status

The architecture, mapping, and API contract are in PR #53. Local WSO2 FHIR Server setup is in PR #54. The first Java service slice (Patient create/read, scope checks, idempotency, and operational audit metadata) is in draft PR #55. IAM JWT issuance and the final roles/clinic claims remain dependencies owned by the IAM workstream.

## Goal

Deliver a secure first maternal clinical slice in `apps/maternal-clinical`: an authorized clinic user registers a synthetic mother as a FHIR R4 Patient and retrieves the profile by its FHIR logical ID. WSO2 FHIR Server is the canonical clinical store. The first slice does not implement pregnancy workflows or mother self-service access.

## Dependencies to resolve

### Group and product dependencies

1. **IAM integration contract — owned by the IAM teammate.** Obtain the issuer URL, JWKS endpoint, expected audience, role claim format, and clinic-assignment claim. The initial service proposes `roles` and `clinic_ids`; confirm these names and semantics with the IAM owner before merging the service integration. Do not create a second IAM implementation.
2. **F02 identity boundary — issue #3.** Separate IAM account identity from the clinical Patient. Agree how the account-to-patient relationship is represented. The clinical service owns patient registration and OPD assignment; IAM owns login accounts and authentication.
3. **F03 maternal profile — issue #4.** F03 depends on F02 and remains open. Confirm the minimum fields required for the initial registration slice.
4. **F12 FHIR data layer — issue #13.** F12 remains open and lists F03, F04, F05, F07, F08, and F10 as dependencies. This plan implements only the base Patient slice and does not claim that the wider FHIR domain layer is complete.
5. **WSO2 FHIR Server v2.2.0 and PostgreSQL.** Run the server with a dedicated PostgreSQL database. Pin the release and configure a private network endpoint for the maternal service.
6. **WSO2 API Manager or approved ingress.** Protect any externally reachable FHIR endpoint. The WSO2 FHIR Server itself delegates authentication, authorization, and TLS termination to the gateway/ingress.
7. **Clinic Organizations.** Create or provision the FHIR `Organization` resources used by `Patient.managingOrganization` before registration is enabled for those clinics.
8. **OPD identifier system URI.** Select and configure the stable canonical URI for OPD identifiers before accepting non-demo records. Never use OPD as a database primary key or FHIR logical ID.

### Build and runtime dependencies

- Java 21, Spring Boot 3, Maven, and Spring Security OAuth2 Resource Server.
- HAPI FHIR R4 client library for FHIR REST calls; use it as a client only, not as a second FHIR server.
- PostgreSQL for the WSO2 FHIR Server; a separate maternal-service database only for OPD sequence state, idempotency/command journal, and event outbox if/when events are published.
- Flyway for maternal-service-owned database migrations.
- Docker Compose for local WSO2 FHIR Server and PostgreSQL.
- OpenAPI contract, FHIR Patient mapping, synthetic data, and a test IAM issuer/JWKS configuration.

Kafka is not required for the initial synchronous Patient slice. Add the broker and outbox publisher when this service starts publishing clinical events.

## Proposed first-slice contracts

### API

- `POST /api/v1/mothers` — create a mother Patient for a clinic the caller is assigned to.
- `GET /api/v1/mothers/{fhirPatientId}` — retrieve the Patient only when its `managingOrganization` is in the caller's clinic scope.
- Authentication: bearer token issued by the IAM service; validate signature, issuer, audience, and expiry.
- Authorization: require an approved clinical role and matching `clinic_ids` scope. Missing role/scope, missing Organization, or an unrecognized Patient scope fails closed.
- Use a request idempotency key for retries. Do not return raw downstream exception text or log access tokens.

### FHIR Patient mapping

- `Patient.identifier` carries the OPD identifier with the configured OPD identifier system URI.
- Use the FHIR logical ID as the stable resource reference. Do not copy OPD into `Patient.id`.
- Store name, birth date, administrative gender when supplied, telecom when approved, and a `managingOrganization` reference to a provisioned FHIR Organization.
- Keep only operational command/sequence metadata in the maternal database; demographics and clinical facts remain in FHIR.
- Use conditional create by identifier only after confirming support in the deployed `CapabilityStatement`; map FHIR `OperationOutcome` responses into safe API errors.

## Implementation phases

### Phase 1 — Architecture and contracts

- Accept ADR-0002 selecting WSO2 FHIR Server.
- Record the Patient/OPD mapping and API contract.
- Align token claims and clinic-scope semantics with the IAM owner.
- Confirm WSO2 FHIR Server v2.2.0 CapabilityStatement for Patient, Organization, identifier search, conditional create, versioning, and required media types.

### Phase 2 — Local FHIR environment

- Add a dedicated Compose profile for WSO2 FHIR Server v2.2.0 and its PostgreSQL database.
- Bind the local FHIR port to loopback; keep the service-to-service path on a private network.
- Add Makefile targets and update the run guide. Remove HAPI FHIR JPA from the local canonical-store instructions.

### Phase 3 — Maternal service shell

- Add the Spring Boot service under `apps/maternal-clinical` with externalized configuration, readiness/health endpoint, OpenAPI, database migrations, and JWT validation.
- Configure its FHIR client to use the private WSO2 FHIR base URL.
- Add fail-closed role and clinic-scope authorization using the agreed IAM claims.

### Phase 4 — Patient registration and retrieval

- Generate OPD values from a service-owned, concurrency-safe annual sequence.
- Create Patient resources with the OPD identifier and clinic Organization reference.
- Persist command/idempotency metadata and reconcile uncertain outcomes; do not claim an atomic transaction across PostgreSQL and FHIR.
- Retrieve by FHIR logical ID and enforce clinic scope against `Patient.managingOrganization`.

### Phase 5 — Validation and integration

- Validate resources against the deployed server's base R4 rules and approved profile.
- Validate create/read, duplicate OPD, malformed input, FHIR errors, retries, token issuer/audience, missing scope, wrong role, and cross-clinic denial using synthetic data.
- Publish the service API through WSO2 API Manager only after its auth contract and gateway policy are aligned.
- Add maternal observations and pregnancy workflows in separate follow-up issues after their FHIR mappings are approved.

## Acceptance criteria for the first slice

- A clinic-authorized staff member can create a synthetic mother Patient and receives its FHIR logical ID and OPD.
- The OPD is stored as `Patient.identifier`; it is not a database primary key or FHIR logical ID.
- A caller assigned to the Patient's clinic can retrieve it; a caller outside that clinic is denied.
- Duplicate/retried create requests do not create duplicate Patients.
- Demographics are not stored as a second editable patient record in the maternal database.
- The FHIR endpoint is not publicly reachable without the approved gateway/ingress boundary.
- Deployment docs state versions, required configuration, and which capabilities were confirmed from the deployed CapabilityStatement.

## Known blockers and limits

- IAM claim names and clinic-scope semantics must be agreed with the IAM owner.
- Clinic Organization resources and the OPD identifier system URI must be provisioned/approved.
- F02/F03/F12 remain open; this first slice does not satisfy their full acceptance criteria.
- Do not use this service with real patient data until security, privacy, clinical, and operational review is complete.
