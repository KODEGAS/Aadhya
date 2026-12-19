# Microservices implementation plan

## Status

Proposed implementation plan for extracting the current `apps/demo-api` modular
monolith into the service directories defined by the repository structure.

This plan is intentionally staged. It preserves the current working workspace while
separating ownership and deployable boundaries one service at a time.

## 1. Target architecture

```text
Browser
  |
  v
apps/web
  |
  +--> same-origin session gateway / approved API gateway
  |
  +--> apps/iam
  +--> apps/maternal-clinical ----> WSO2 FHIR R4
  +--> apps/care-ops
  +--> apps/event-processor
  +--> apps/growth-ml (later, reviewed predictions only)

All asynchronous communication --> Kafka
All public interfaces         --> contracts/openapi, contracts/events, contracts/fhir
```

The initial extraction uses Spring Boot and Java 25 for IAM, maternal clinical,
care operations, and event processing because IAM and the current backend already
use that stack. `growth-ml` may use Python/FastAPI when its research scope is
approved. WSO2 FHIR remains an external clinical resource server, not a library
embedded in each service.

Do not introduce a second gateway, FHIR server, database technology, or event
processor merely to match the historical companion proposal. The older Go,
MongoDB, Node.js, and separate BFF proposal requires an explicit ADR before adoption.

## 2. Service ownership and boundaries

| Service | Owns | Must not own |
|---|---|---|
| `apps/iam` | Accounts, credentials, sessions, roles, permissions, clinic grants, IAM audit events | Patient records, FHIR resources, clinical facts |
| `apps/maternal-clinical` | Maternal workflows, pregnancy, delivery, child Patient creation command, FHIR adapter, clinical journal, clinical outbox | IAM tables, care-operation status, ML decisions |
| `apps/care-ops` | Appointments, reminders, collection workflow, follow-ups, alert acknowledgement, operational projections, operational audit | Editable copies of clinical facts or direct FHIR writes |
| `apps/event-processor` | Versioned event consumers, rule evaluation, derived alert/event output, retry and dead-letter handling | Direct clinical database writes, diagnosis, prescription, autonomous treatment |
| `apps/growth-ml` | Versioned growth analysis and reviewed predictions using minimized authorized input | Clinical record updates, unrestricted patient retrieval, autonomous decisions |
| WSO2 FHIR | Canonical FHIR resources and history | IAM accounts and operational workflow state |
| `apps/web` | Presentation and server-side gateway/session integration | Authorization decisions based only on UI state; direct unrestricted FHIR access |

The longitudinal identity chain remains:

```text
Mother Patient -> Pregnancy reference -> Delivery -> Child Patient
```

The child Patient is created or maintained by the clinical service through the
approved FHIR adapter. Care Operations stores the FHIR reference and projections
only.

## 3. Target repository layout

```text
apps/
  web/                    Next.js frontend and same-origin gateway
  iam/                    Existing Spring Boot IAM service
  maternal-clinical/      Spring Boot clinical service and FHIR adapter
  care-ops/               Spring Boot operational workflow service
  event-processor/        Spring Boot Kafka consumers and derived rules
  growth-ml/              Future Python/FastAPI reviewed prediction service

contracts/
  openapi/
    iam-v1.yaml
    maternal-clinical-v1.yaml
    care-ops-v1.yaml
    event-processor-v1.yaml
  events/kafka/
    envelope-v1.schema.json
    clinical-patient-upserted-v1.schema.json
    clinical-observation-recorded-v1.schema.json
    clinical-delivery-recorded-v1.schema.json
    incidents-critical-v1.schema.json
    audit-event-v1.schema.json
  fhir/
    profiles-and-mappings.md
    extensions/

infra/
  local/                  Service-specific local Compose configuration
  gateway/                Approved gateway configuration
  fhir/                   WSO2 FHIR configuration
  deploy/                 Kubernetes manifests, probes and policies
```

`apps/demo-api` remains during migration as a compatibility facade. It is retired
only after all required routes have moved, consumers have switched to the new
contracts, and the migration verification suite passes.

## 4. Extraction strategy

Use a strangler migration with one authoritative writer per fact.

1. Freeze the current route and event behavior with contract and integration tests.
2. Publish versioned contracts before moving implementation.
3. Extract one bounded context behind the existing route shape.
4. Switch the frontend/gateway to the new service.
5. Reconcile old and new persistence and events.
6. Remove the old module only after a defined observation period and rollback point.

Do not run two independent writers for the same clinical fact. During transition,
`demo-api` may proxy or delegate to the extracted service, but it must not maintain
a competing clinical database.

## 5. Phased implementation

### Phase 0 — Baseline and contracts

### Deliverables

- Accept this plan through an ADR or issue decision.
- Inventory every `demo-api` route, table, event, FHIR resource, and authorization rule.
- Add contract tests for the current OpenAPI behavior.
- Split the current combined event schema into versioned event schemas.
- Define the FHIR CapabilityStatement, profiles, identifiers, references, and search
  parameters required by the clinical service.
- Define request IDs, correlation IDs, idempotency keys, error format, pagination,
  and authorization claims for every service.

### Phase 0 exit criteria

- Each route has an owning service.
- Each database table has an owning service.
- Each event has a producer, consumer, schema version, partition key, retry policy,
  and idempotency key.
- No unresolved FHIR mapping is silently treated as final.

### Phase 1 — Clinical service extraction

Create `apps/maternal-clinical` as an independently buildable Spring Boot service.

Move or reimplement:

- Mother registration and search
- Pregnancy creation and retrieval
- Observation and ultrasound commands
- Delivery recording
- Child Patient creation/linking
- Postpartum records
- Clinical FHIR export with explicit patient scope
- Clinical command journal, FHIR retry state, clinical audit, and transactional outbox

Use the existing clinical migration as the starting point, but create service-owned
versioned migrations rather than sharing the `demo-api` schema. Preserve stable IDs,
FHIR logical IDs, request hashes, version history, and correction history.

The service must perform:

```text
authenticate -> authorize patient/clinic scope -> validate input
-> write idempotent command journal -> write/confirm FHIR resource
-> persist projection/outbox -> publish after durable commit
```

### Phase 1 exit criteria

- Clinical endpoints pass unit, API, FHIR adapter, and negative authorization tests.
- Delivery creates exactly one linked child Patient for an idempotent command.
- FHIR partial failure is recoverable by retry/reconciliation.
- `apps/demo-api` no longer writes clinical facts directly.

### Phase 2 — Care Operations extraction

Create `apps/care-ops` as an independently buildable Spring Boot service.

Move or reimplement:

- Appointments and follow-up workflow
- Medication collection status
- Reminder acknowledgements
- Operational alerts and acknowledgement
- Read projections keyed by FHIR logical ID
- Operational audit records

Care Operations consumes clinical events and rebuilds projections from those events or
documented APIs. It must not copy editable prescription, observation, vaccination,
or delivery facts into its own authoritative tables.

The existing operations tables become service-owned migrations. `processed_event`
must enforce idempotent consumption using the event ID and schema version.

### Phase 2 exit criteria

- Care Operations can rebuild projections from a clean database and replayed events.
- Wrong-clinic, wrong-patient, wrong-role, and unauthenticated requests are denied.
- Alert acknowledgement remains operational state and retains actor/time/audit data.

### Phase 3 — Event processor extraction

Create `apps/event-processor` as a separate Kafka consumer service.

Move or reimplement:

- Consumer group management
- Rule evaluation for documented monitoring signals
- Derived incident/alert event publication
- Retry, dead-letter, replay, and idempotency handling
- Metrics for lag, failures, retries, and dead-letter messages

Use Java/Spring Kafka for the first implementation. Siddhi remains an optional
approved rule engine integration; it must not be added as a second competing event
processor. Any clinical threshold must identify its approved clinical or local-policy
source. Demo rules must be labelled as demo rules.

### Phase 3 exit criteria

- A duplicate event does not create duplicate alerts.
- Ordering and partition-key assumptions are tested.
- Failed messages reach a documented dead-letter path.
- Rule outputs retain source event/resource references and are not diagnoses.

### Phase 4 — Frontend and gateway cutover

- Replace combined `demo-api` calls with typed clients generated or maintained from
  the service OpenAPI contracts.
- Keep the browser session cookie at the same-origin gateway boundary.
- Keep IAM token exchange and refresh flows inside the trusted server boundary.
- Do not expose unrestricted FHIR endpoints to the browser.
- Switch portal workflows incrementally: clinical first, then care operations,
  then admin/audit views.

### Phase 4 exit criteria

- All protected workflows use the extracted services.
- The frontend has no fixture-only path for the migrated workflows.
- Browser, API, and service-to-service authorization tests pass.

### Phase 5 — Growth ML service

Implement `apps/growth-ml` only after the clinical/event contracts are stable.

- Define the research question, dataset characteristics, model version, and metrics.
- Consume only authorized, minimized synthetic or approved production input.
- Return reviewed predictions with model version, confidence, timestamp, and source IDs.
- Store predictions as non-authoritative outputs.
- Never write diagnoses, prescriptions, or clinical facts directly.

### Phase 5 exit criteria

- Reproducible evaluation and limitations are documented.
- Cross-patient context isolation and authorization tests pass.
- Clinical UI labels predictions as advisory and reviewed.

### Phase 6 — Remove the compatibility monolith

After a defined stability period:

- Stop `demo-api` writes.
- Export and reconcile remaining records.
- Remove migrated modules and old routes.
- Retain migration history and rollback documentation.
- Update local Compose, Kubernetes, run guides, dashboards, and alerts.

Do not delete the old service until production-like synthetic verification and recovery
tests demonstrate that each new service can operate independently.

## 6. Initial contracts

The first contract set should include:

| Contract | Producer | Consumer |
|---|---|---|
| `clinical.patient.upserted.v1` | Maternal Clinical | Care Operations, audit projections |
| `clinical.observation.recorded.v1` | Maternal Clinical | Event Processor, Care Operations projections |
| `clinical.delivery.recorded.v1` | Maternal Clinical | Care Operations, Event Processor |
| `clinical.child.linked.v1` | Maternal Clinical | Care Operations, audit projections |
| `incidents.critical.v1` | Event Processor | Care Operations, authorized UI stream |
| `audit.event.v1` | Each service | Approved audit projection |

Every event must include `eventId`, `eventType`, `schemaVersion`, `occurredAt`,
`correlationId`, actor metadata where appropriate, and the minimum necessary stable
FHIR patient/child reference. Use the FHIR patient logical ID as the partition key
where per-patient ordering is required.

## 7. Database and migration plan

- IAM owns its database and Flyway migrations.
- Maternal Clinical owns its clinical database and FHIR command/outbox tables.
- Care Operations owns its operations database.
- Event Processor owns only its consumer/rule state if persistence is required.
- ML owns model metadata and prediction metadata only if an approved persistence
  design requires it.
- No service reads another service's tables.
- Migrations must be additive first, support rollback/recovery, and preserve clinical
  history. OPD numbers are never primary keys.

During migration, copy records through an explicit migration tool or API. Do not use
cross-database foreign keys or ad-hoc SQL joins between service databases.

## 8. Security and verification gates

Every extracted service requires:

- Authentication validation and service-to-service trust configuration
- Role, clinic, caseload, patient, and mother-child authorization checks
- Negative tests for unauthenticated, wrong-role, wrong-patient, and wrong-clinic access
- Input validation, bounded pagination, generic error responses, and request IDs
- Audit of denied access and clinical changes without sensitive payload logging
- Synthetic deterministic seed data only
- Secret/configuration review before deployment
- Health, readiness, metrics, and dependency-failure tests

The clinical service must validate FHIR references through the FHIR server or a
documented trusted contract. Care Operations and ML must never trust a client-supplied
patient identifier without server-side scope validation.

## 9. Work breakdown and suggested issue order

1. Architecture decision: approve target service boundaries and runtime choices.
2. Contract inventory: route/table/event/FHIR ownership matrix.
3. Clinical service skeleton and health/security baseline.
4. Clinical FHIR adapter and command journal extraction.
5. Clinical API cutover and lifecycle integration tests.
6. Care Operations service and projection replay.
7. Event Processor service and dead-letter/replay flow.
8. Frontend typed clients and portal cutover.
9. Growth ML research service, if approved.
10. Compatibility monolith retirement and deployment update.

Each issue should have a single service owner, explicit API/database/FHIR/event impact,
synthetic test data, and a rollback plan.

## 10. Known decisions still required

- Whether WSO2 API Manager is introduced before or after service extraction.
- Exact FHIR profiles and final Pregnancy representation in R4.
- Whether Siddhi is retained inside `event-processor` or replaced by Java rules.
- The production event broker and deployment topology.
- The approval and scope of the growth ML service.
- The observation period and rollback criteria for retiring `apps/demo-api`.
