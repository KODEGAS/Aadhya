# Applications

Each child directory is one independently buildable/deployable application. It owns its runtime configuration, tests, and persistence migrations. Use documented HTTP/event contracts for communication; do not share database tables.

- `web/`: existing frontend.
- `iam/`: identity and access management; see PR #50 (`security/F14-custom-iam-spring-boot`).
- `maternal-clinical/`: planned maternal clinical service and FHIR adapter.
- `care-ops/`: planned child health records and non-clinical workflows.
- `event-processor/`: planned event rules and derived alerts.
- `growth-ml/`: planned growth analysis service.

The planned service directories are documentation placeholders, not implemented services. See [repository structure](../docs/architecture/repository-structure.md).
