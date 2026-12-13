# Maternal Clinical Service

The maternal clinical service will provide maternal-care APIs and call WSO2 FHIR Server as the canonical FHIR R4 store. The planned first slice registers and retrieves clinic-scoped mother `Patient` resources; it does not implement pregnancy workflows or mother self-service access.

- **Runtime:** Java 21, Spring Boot 3.
- **FHIR client:** HAPI FHIR R4 client calling the private WSO2 FHIR Server endpoint. HAPI is a client library here, not a server.
- **Ownership:** FHIR owns Patient demographics and clinical facts. The service database may own OPD sequence/idempotency metadata and an event outbox, but not a second editable patient record.
- **Security:** Validate IAM-issued JWTs and enforce role plus clinic scope in this service. The exact IAM claims must be agreed with the IAM owner before end-to-end integration.

See [the implementation plan](../../docs/architecture/maternal-clinical-implementation-plan.md) and [ADR-0002](../../docs/architecture/ADR/ADR-0002-wso2-fhir-server.md). The API is not production-ready until the IAM contract, Organization resources, and OPD identifier system are approved.
