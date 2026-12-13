# Applications

The root `compose.yaml` builds and runs the local applications and their private dependencies. Each service owns its runtime configuration, tests, and migrations; communicate through documented HTTP/event contracts rather than shared database tables.

- `web/`: Next.js frontend and same-origin API gateway.
- `iam/`: identity and access management.
- `demo-api/`: compatibility backend for routes not yet served by extracted services.
- `maternal-clinical/`: maternal clinical API and FHIR adapter.
- `care-ops/`: care-operations workflows.
- `event-processor/`: event processing.
- `growth-ml/`: optional advisory growth analysis, enabled with the `advisory` Compose profile.

The Compose setup is a local integration topology and does not by itself establish production readiness or supersede accepted architecture decisions. See the [run guide](../docs/development/run-guide.md), [architecture decisions](../docs/architecture/ADR/README.md), and [repository structure](../docs/architecture/repository-structure.md).
