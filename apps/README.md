# Applications

Each child directory is one independently buildable/deployable application. It owns its runtime configuration, tests, and persistence migrations. Use documented HTTP/event contracts for communication; do not share database tables.

- `web/`: existing frontend.
- `iam/`: identity and access management; see PR #50 (`security/F14-custom-iam-spring-boot`).
- `maternal-clinical/`: first clinic-scoped Patient API and WSO2 FHIR adapter (implementation in PR #55).
- `care-ops/`: planned child health records and non-clinical workflows.
- `event-processor/`: planned event rules and derived alerts.
- `growth-ml/`: planned growth analysis service.

The other planned service directories remain documentation placeholders. The maternal service is being introduced as a separately deployable Java service under ADR-0002; the broader Go-to-microservice migration remains a team architecture decision. See [repository structure](../docs/architecture/repository-structure.md).
