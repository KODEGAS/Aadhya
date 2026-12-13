# ADR-0003 Local microservice Compose stack

## Status

Proposed for local integration development only.

## Context

The accepted implementation baseline in ADR-0002 uses the IAM service and `demo-api` modular backend. The active service extraction introduces separate maternal-clinical, care-ops, and event-processor applications. Developers need one reproducible local environment to build and exercise those applications together without representing the extraction as a production architecture decision.

## Decision

Provide a root Docker Compose stack for local integration. Build and run the web app, IAM, demo compatibility API, maternal-clinical, care-ops, and event-processor applications alongside their dependencies. Route extracted API paths to the owning service through the same-origin web gateway; retain `demo-api` only for paths not yet extracted. Do not configure both implementations as authoritative writers for the same route or record.

Give IAM, maternal-clinical, care-ops, event-processor, and the compatibility API separate application databases/roles. Keep the WSO2 FHIR R4 store on its own PostgreSQL database. Use separate Kafka topics for compatibility API events and extracted clinical events. Keep backend, database, broker, and FHIR ports private to Compose networks; publish only the web app on loopback.

Growth analysis remains opt-in under the `advisory` Compose profile. This topology is a local integration harness; it does not supersede ADR-0001 or ADR-0002, finalize all service contracts, or establish production readiness. Revisit this decision when service extraction contracts and the target deployment architecture are approved.

## Alternatives considered

- **Run only the modular `demo-api`:** preserves the accepted baseline but does not exercise the extracted service APIs together.
- **Remove `demo-api` immediately:** rejected because routes are still migrating and unextracted paths need a compatibility owner.
- **Publish every backend port to the host:** rejected because browser access should go through the same-origin gateway and internal services do not need public host ports for this workflow.
- **Start growth analysis by default:** rejected because it is optional advisory functionality and is not required for the core workspace.

## Consequences

- Developers can build and start the integration topology with one Compose command.
- The database initialization script creates service-owned databases and roles only when the PostgreSQL data volume is initialized.
- Local credentials are provided through an ignored `.env` file based on `.env.example`.
- The local Compose stack can expose integration and startup issues; it is not evidence that APIs, FHIR profiles, authorization, migrations, or operational controls are production complete.

## Security impact

Use synthetic data only. Keep credentials out of source control, publish only the web port on loopback, and keep internal dependencies on private Compose networks. Service-side authorization and patient-scope checks remain required; network isolation and gateway authentication do not replace them.

## Operational impact

The root `compose.yaml` owns the local stack and health checks. CI validates the Compose configuration and publishes multi-architecture images to GHCR after required checks pass. `docs/development/run-guide.md` documents startup, environment configuration, published image tags, logs, volume reset, and the optional advisory profile. `docker compose down` preserves named volumes; `docker compose down -v` removes local data.

## Related issues

- KODEGAS/Aadhya#72 — F21 appointments, medication, and CHDR service extraction.
