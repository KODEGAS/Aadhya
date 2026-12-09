# Repository Structure

Adhya uses a monorepo with independently buildable and deployable applications. Keep the web frontend and backend services in this repository, while keeping service code, schemas, configuration, and data ownership inside clear boundaries.

## Layout

```text
apps/
  web/                 Existing frontend
  iam/                 IAM service introduced by PR #50
  maternal-clinical/   Maternal clinical APIs and FHIR adapter
  care-ops/            CHDR and operational workflows
  event-processor/     Event processing and derived alerts
  growth-ml/           Growth analysis and reviewed predictions
contracts/
  openapi/             HTTP API contracts
  events/              Event schemas and compatibility notes
  fhir/                FHIR profiles, extensions, and mappings
infra/
  local/               Local development dependencies
  gateway/             WSO2 API Manager configuration
  fhir/                FHIR server configuration
  deploy/              Kubernetes and observability configuration
docs/
  architecture/        System design and decisions
```

The service directories added with this document are placeholders, not runnable implementations. PR #50 is the current IAM implementation branch; do not create a duplicate IAM service while that work is in progress.

## Ownership boundaries

- Each directory in `apps/` owns its build, runtime configuration, tests, and migrations. Add a service README before implementing a new service.
- `apps/web` is a client. It must call backend APIs through the approved gateway/BFF boundary and must not import backend implementation code.
- IAM owns accounts, credentials, roles, permissions, sessions, and IAM security events. It does not own clinical patient records.
- Clinical services own clinical workflows and write canonical clinical facts through the approved FHIR adapter. A FHIR logical ID is a reference, not a second copy of a record.
- Care Operations owns workflow state and documented projections; it must not create a competing source for clinical facts.
- No service reads or writes another service's database tables. Use documented APIs or versioned events.
- Share interface contracts in `contracts/`; do not put shared domain logic or authoritative clinical entities there.

## Build and deployment

Build and test each application independently in CI, with path-based triggers where practical. Local orchestration belongs under `infra/local`; gateway, FHIR, and deployment configuration have separate owners and directories. Do not add a second database, gateway, FHIR server, or event processor until an approved architecture decision requires it.

These folders define placement only. Select service frameworks, FHIR profiles, event formats, and deployment details through the approved architecture/ADR hierarchy before implementation.
