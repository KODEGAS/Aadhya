# Maternal Clinical Service

This Java 21 / Spring Boot service implements the first clinic-scoped mother Patient slice:

- `POST /api/v1/mothers` creates a FHIR R4 Patient and returns its FHIR logical ID and OPD identifier.
- `GET /api/v1/mothers/{fhirPatientId}` reads the canonical Patient only when the caller has its clinic scope.

## Data ownership

WSO2 FHIR Server v2.2.0 is the canonical Patient store. The service uses HAPI FHIR 8.6 as an R4 REST client, not as a server. The service's own PostgreSQL database stores annual OPD sequence state, hashed idempotency keys, request digests, FHIR Patient logical IDs, command state, and audit events. It does not store a second editable copy of Patient demographics.

## Local prerequisites

1. Copy `.env.example` to `.env` and set local secrets.
2. Start the WSO2 FHIR store: `make fhir-up`.
3. Start the maternal operational database: `make maternal-db-up`.
4. Configure `IAM_ISSUER_URI`, `IAM_JWT_AUDIENCE`, `IAM_ROLES_CLAIM`, `IAM_CLINICS_CLAIM`, and `OPD_IDENTIFIER_SYSTEM` from the approved IAM and clinic contracts. The application does not load `.env` itself; export the values in your shell (for example, `set -a; . ./.env; set +a`).
5. Run `mvn -f apps/maternal-clinical/pom.xml spring-boot:run`.

The service fails closed when its issuer, audience, role/scope claims, or OPD system are absent. PR #50 is an IAM foundation and does not yet provide OAuth2/OIDC JWT issuance, so end-to-end authentication remains blocked on the IAM owner's follow-up. Do not use mock tokens or expose the endpoints without that contract. Local FHIR Organizations must be pre-provisioned, and the OPD identifier system URI must be approved before registration is enabled.

The FHIR resource mapping is in [maternal-patient-mapping.md](../../contracts/fhir/maternal-patient-mapping.md), the API is in [maternal-clinical-v1.yaml](../../contracts/openapi/maternal-clinical-v1.yaml), and the work plan is in [maternal-clinical-implementation-plan.md](../../docs/architecture/maternal-clinical-implementation-plan.md).
