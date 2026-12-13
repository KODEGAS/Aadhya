# ADR-0002 Current implementation baseline

## Status

Accepted for the current development workspace.

## Context

The repository contains both an older companion architecture proposal and a newer
integrated workspace implementation. The companion proposal describes separate Go,
Node.js, MongoDB, BFF, Siddhi, and Python services. Those directories and services
are not the current implementation baseline.

The current branch already provides an authenticated workspace and a Spring Boot
application at `apps/demo-api`. Its name can be misleading: it is not a browser-only
fixture server. It is the local integrated backend used to exercise synthetic clinical,
care-operations, event, audit, and FHIR workflows.

## Decision

For the current development and demonstration phase, use this architecture baseline:

```text
Next.js web application
        |
        v
Same-origin session gateway
        |
        +--> IAM service (apps/iam)
        |
        +--> Demo API / modular backend (apps/demo-api)
                  |
                  +--> Clinical module + FHIR adapter --> WSO2 FHIR R4
                  +--> Clinical database (PostgreSQL)
                  +--> Care-operations module --> operations database (PostgreSQL)
                  +--> Event worker / outbox --> Kafka
```

`apps/demo-api` remains a modular monolith for this phase. Its modules are:

- `ClinicalRecords`: maternal, pregnancy, delivery, child, and clinical projection workflows.
- `FhirAdapter`: canonical FHIR resource creation, lookup, and export integration.
- `CareOperations`: operational records such as alerts, reminders, acknowledgements,
  and audit projections.
- `DemoEventWorker`: durable event delivery and event-driven processing for the local workspace.
- `DemoApi`: authenticated HTTP endpoints that apply validation and object-level scope checks.

Clinical facts are canonical in FHIR where represented by FHIR resources. Local
clinical data is a journal or rebuildable projection. Care-operations data is owned
by the operations module and must not become a second editable source of clinical truth.
IAM remains a separate service and owns identity, credentials, roles, sessions,
permissions, and IAM security events.

The planned `maternal-clinical`, `care-ops`, `event-processor`, and `growth-ml`
directories remain future service boundaries and placeholders. They must not be
implemented as duplicate services until their contracts, ownership, and extraction
criteria are approved.

The companion architecture documents remain useful as historical proposals, but the
current repository structure and this ADR take precedence for implementation on the
current branch.

## Alternatives considered

- **Immediately split every planned service:** rejected because it would create
  distributed transactions and deployment complexity before the domain contracts and
  FHIR mappings are stable.
- **Use browser fixtures only:** rejected because the current workspace must exercise
  authentication, authorization, persistence, FHIR integration, events, and audit.
- **Adopt the companion Go/MongoDB architecture now:** deferred because it conflicts
  with the current Spring Boot/PostgreSQL implementation and would require a new
  approved architecture decision.

## Consequences

- The current workspace has one clear backend process for clinical, care-operations,
  and event modules while preserving ownership boundaries in code and databases.
- New work should begin with API, event, and FHIR contracts rather than new service
  directories.
- The modular backend can later be extracted service by service without changing the
  domain ownership model, provided contracts and migration/reconciliation plans are
  added first.
- The `demo-api` name remains for compatibility with the existing workspace; its
  README and documentation should describe it as the integrated synthetic backend.

## Security impact

IAM authenticates users and manages sessions. The API must still enforce server-side
authorization for role, clinic, patient, and mother-child scope. A valid session or
token is not sufficient to access a clinical record. Development, test, and demo data
must remain synthetic, and sensitive details must not be placed in logs or events
beyond the minimum necessary fields.

## Operational impact

The current integrated workspace requires IAM, the demo API, PostgreSQL, WSO2 FHIR R4,
Kafka, and the Next.js application. Local startup and verification are documented in
`docs/development/local-workspace.md`. Separate deployment of the future service
placeholders is not part of this decision.

## Related issues

No issue number was supplied for this architecture clarification. This ADR should be
linked from the implementation issue that adopts the current backend baseline.
