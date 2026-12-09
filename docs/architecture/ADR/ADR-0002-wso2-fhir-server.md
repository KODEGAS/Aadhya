# ADR-0002: WSO2 FHIR Server for Canonical Clinical Records

- **Status:** Accepted
- **Date:** 2026-12-09
- **Related issues:** #3, #4, #13

## Context

Adhya needs one authoritative FHIR R4 store for clinical records. The current run guide describes HAPI FHIR JPA behind WSO2 Micro Integrator, while the maternal backend scope calls for WSO2 FHIR R4. WSO2 FHIR Server is a distinct product: it provides FHIR R4 REST persistence backed by PostgreSQL. WSO2 Micro Integrator's FHIR connector mediates calls to a FHIR server; it is not the persistence server selected here.

The maternal clinical API is a separate Java service. It needs a standards-based client to read and write FHIR resources while IAM authentication and API gateway ownership remain with the IAM/platform workstream.

## Decision

1. Use **WSO2 FHIR Server v2.2.0** as the canonical clinical FHIR R4 store for the first maternal Patient slice. Pin the container release; do not use a floating `latest` tag.
2. Run the WSO2 FHIR Server with its own PostgreSQL database. Do not share the IAM or maternal service database with the FHIR repository.
3. The maternal service uses Java 21, Spring Boot 3, and an HAPI FHIR R4 REST client to call the WSO2 FHIR Server. It does not store a second editable copy of Patient demographics.
4. WSO2 Micro Integrator's FHIR connector is not in the first maternal write path. Add a mediation layer only through a later architecture decision with a clear need.
5. Keep the FHIR server on a private network. WSO2 FHIR Server delegates identity, authorization, and TLS termination to a gateway or ingress. WSO2 API Manager or an approved ingress protects any exposed FHIR endpoint; the maternal service also enforces patient- and clinic-scope authorization.
6. Represent OPD numbers as `Patient.identifier` values under a deployment-configured identifier system. The FHIR logical resource ID is the internal record reference; OPD is never a database primary key.
7. The maternal service may own operational metadata such as OPD sequence state, idempotent command records, and an event outbox. These records must not duplicate clinical demographics or become a competing clinical source of truth.
8. Confirm required resource types, profiles, search parameters, interactions, and operations against the deployed server's CapabilityStatement before relying on them.

## Alternatives considered

- **HAPI FHIR JPA Server:** already appears in the current run guide, but does not meet the explicit selection to use WSO2 FHIR Server as the canonical store.
- **WSO2 Micro Integrator FHIR connector as the server:** rejected because the connector performs mediation against a separate FHIR REST server; it does not replace the FHIR persistence server.
- **Direct browser access to the FHIR server:** rejected because the server delegates authentication and authorization to a gateway or ingress and clinical resource access needs application-level scope checks.

## Consequences

- The local FHIR profile and run guide must replace the HAPI FHIR JPA server with WSO2 FHIR Server and its dedicated PostgreSQL store.
- The maternal Java service can use the HAPI R4 client against the WSO2 FHIR REST API; HAPI is a client library here, not the server.
- The team must provision a stable OPD identifier system URI and configure clinic `Organization` resources before enabling clinic-scoped patient registration.
- Cross-database writes are not atomic. The maternal service must use idempotent requests and a command journal/reconciliation strategy for operations that span its database and FHIR.
- The IAM owner must publish issuer, JWKS, audience, role, and clinic-scope claims before the maternal endpoints can be integrated end to end.

## Security impact

The FHIR endpoint must not be exposed directly to the browser or public network. Gateway/ingress policy protects the server boundary; the maternal service validates IAM-issued tokens and checks the requested patient's `managingOrganization` against the caller's clinic assignments. Missing or unknown scope claims fail closed. Logs must not contain tokens or unnecessary clinical details.

## Operational impact

The FHIR server and its PostgreSQL store require separate configuration, persistence, backups, health/readiness monitoring, and version pinning. Local-only credentials must be supplied through an ignored environment file; shared deployments must use the approved secret manager and TLS. Profile validation and terminology behavior must be enabled only after the relevant implementation-guide packages and terminology dependencies are selected.

## Related references

- [WSO2 FHIR Server](https://github.com/wso2/fhir-server)
- [WSO2 FHIR Server architecture](https://wso2.github.io/fhir-server/docs/2.1.0/architecture/)
- [HL7 FHIR R4 Patient](https://hl7.org/fhir/R4/patient.html)
- [HL7 FHIR R4 CapabilityStatement](https://hl7.org/fhir/R4/capabilitystatement.html)
