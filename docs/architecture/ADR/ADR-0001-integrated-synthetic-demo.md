# ADR-0001 Integrated synthetic demo

## Status

Accepted for the local demo scope.

## Context

The allocation document describes a full deployment. The demo needs to preserve the four portal experiences and exercise shared persistence while excluding ML. The architecture also contains earlier Go, Siddhi, and FHIR preview proposals.

## Decision

Use the existing Spring Boot IAM foundation as the identity service, the Next.js same-origin gateway as the browser entry point, WSO2 FHIR R4 as the clinical store, and Kafka for demo events. The clinical, care operations, and event modules run in one Spring Boot process. The clinical journal and read projections use the clinical database. Care operations own a separate operations database and consume clinical events through Kafka.

Persist the command and deterministic FHIR logical IDs before attempting a FHIR write. The confirmed write makes its projection and outbox visible in one clinical transaction. The retry worker checks the command tag against FHIR resources before replaying. Projection payloads are derived from accepted demo commands. Editing FHIR directly requires reconciliation. CHDR corrections retain prior values and the reason in PostgreSQL and retain the FHIR resource versions.

## Alternatives considered

- A browser-only demo cannot exercise shared persistence, authorization, or integration.
- Deploying each module separately adds local orchestration while the demo workflows use the same host.

## Consequences

The demo can be exercised by switching accounts in the existing UI. Separate module deployment, production FHIR profiles, a projection rebuild command, and production recovery runbooks remain outside this demo.

## Security impact

The browser uses a same-origin cookie managed by IAM. The trusted gateway forwards a server credential, and the API verifies the session or token with IAM before applying clinic and family authorization. Demo password login also supports signed access tokens and rotating refresh tokens. Run the synthetic role picker on loopback.

## Operational impact

PostgreSQL, WSO2 FHIR and Kafka are required. Supply either the Compose dependencies or configured native services. Outbox state, service health, Actuator metrics and request IDs provide demo diagnostics.

## Related issues

Builds on the IAM foundation in PR #50 and the WSO2 FHIR local profile.
