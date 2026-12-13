# AGENTS.md — Adhya Engineering Agent Guide

## 1. Purpose

This file defines the project-wide rules for AI coding agents and automated development assistants working on **Adhya — Maternal & Child Longitudinal Healthcare Platform**.

Agents must treat this document together with the repository documentation as the source of truth for implementation decisions.

Before changing code, an agent must inspect the relevant issue, architecture, requirements, API/FHIR design, security requirements, and existing implementation.

---

## 2. Product Context

Adhya is a longitudinal healthcare platform connecting:

`Mother → Pregnancy → Delivery → Child`

The platform is intended to support maternal care from pre-pregnancy through pregnancy and postpartum stages, and child healthcare from birth through age five.

Core capabilities include:

- User registration and identity
- OPD number assignment
- Mother profiles
- Pregnancy lifecycle
- Clinical encounters and observations
- Medication and medicine collection
- Appointments and reminders
- Doctor connection and clinical dashboards
- Child profiles
- Vaccination management
- Growth and development monitoring
- FHIR-based clinical data
- Event-driven alerts
- API security
- Secure LLM access to authorized healthcare context
- Post-quantum cryptography research
- Kubernetes-based deployment and observability

The platform must use **synthetic healthcare data only** during development, testing, research, and demonstration.

---

## 3. Source-of-Truth Hierarchy

When documents disagree, agents should not silently choose a solution.

Use this order of authority:

1. Approved requirements / SRS
2. Approved architecture documentation
3. Accepted ADRs
4. Security requirements and threat model
5. FHIR/API/data-model specifications
6. GitHub Issue acceptance criteria
7. Existing implementation
8. General engineering conventions

If a conflict cannot be resolved from these sources:

- stop the affected implementation,
- identify the conflict,
- propose alternatives,
- request a decision or create an ADR when appropriate.

Do not silently rewrite requirements to fit an implementation.

---

## 4. Task Execution Model

Every implementation task follows:

`GitHub Issue → Branch → Understand → Design → Implement → Test → Security Check → Documentation → PR → Review → Merge → Trello Done`

An agent must not start implementation merely because an issue exists.

Before coding:

- Read the GitHub Issue and any relevant sub-issues/subtasks.
- Check its dependencies.
- If an implementation plan, approach, or task-specific design exists, review it before implementation.
- Inspect related code.
- Inspect relevant documentation.
- Identify API, database, FHIR and security impact.
- Confirm the task's Definition of Done.

---

## 5. Git Branching Rules

Never develop directly on `main`.

Use short-lived branches.

### Branch types

| Prefix | Purpose | Example |
|---|---|---|
| `feature/` | Product functionality | `feature/F04-pregnancy-lifecycle` |
| `fix/` | Normal defect correction | `fix/F04-edd-validation` |
| `security/` | Security controls or remediation | `security/F14-rbac-enforcement` |
| `docs/` | Documentation | `docs/F01-fhir-design` |
| `chore/` | Tooling/maintenance | `chore/F01-ci-baseline` |
| `research/` | Research experiments/benchmarks | `research/F19-pqc-benchmarking` |

Prefer:

`<type>/Fxx-short-kebab-description`

Agents must create branches from the latest appropriate `main` baseline unless the issue explicitly requires another base.

---

## 6. GitHub Issue Discipline

One issue should represent one coherent engineering outcome.

Agents must:

- implement only the requested issue scope,
- avoid unrelated refactoring,
- preserve existing behavior unless the issue requires change,
- update the issue when scope changes,
- reference the issue in the PR.

If implementation reveals that another task is needed, create or recommend a separate issue instead of silently expanding scope.

---

## 7. Pull Request Requirements

Every implementation PR must include:

- Related GitHub Issue
- Summary of changes
- Design decisions
- Tests performed
- Security impact
- Database impact
- API impact
- FHIR impact
- Documentation impact
- Known limitations

PR title format:

`[Fxx] Short description`

Documentation-only changes should still use the same review discipline.

---

## 8. Definition of Done

A task is not complete merely because the code works locally.

Where applicable, the agent must ensure:

- [ ] Implementation completed
- [ ] Unit tests added/updated
- [ ] Integration/API tests added/updated
- [ ] Security checks completed
- [ ] Database migrations included
- [ ] API/OpenAPI documentation updated
- [ ] FHIR mapping updated
- [ ] Architecture/ADR updated if required
- [ ] Configuration documented
- [ ] Synthetic test data used
- [ ] CI passes
- [ ] PR review completed
- [ ] GitHub Issue acceptance criteria satisfied
- [ ] Trello Definition of Done satisfied

Only then should the Trello card move to **Done**.

---

## 9. Healthcare Data Rules

Healthcare data is sensitive.

Agents must:

- use synthetic data only,
- never introduce real patient information,
- avoid exposing unnecessary clinical information in logs,
- avoid placing clinical data in source-code comments,
- protect patient identifiers,
- preserve patient-to-record relationships,
- maintain auditability of clinical changes.

The internal immutable patient identifier must remain distinct from the operational OPD number.

OPD numbers must not be used as database primary keys.

---

## 10. Longitudinal Domain Integrity

Agents must preserve the core relationship:

`Mother → Pregnancy → Delivery → Child`

Changes involving pregnancy, delivery, or child creation must preserve referential integrity and historical traceability.

A child created from a delivery event must remain correctly linked to the mother and the corresponding pregnancy.

Agents must not redesign this lifecycle without an approved architectural decision.

---

## 11. FHIR Rules

FHIR is an interoperability layer and must not be treated as an afterthought.

Agents must read the relevant official FHIR documentation/specification before implementing or modifying FHIR resources, profiles, mappings, validation, or FHIR-facing APIs. Repository FHIR design documents define Adhya-specific decisions; official FHIR documentation is the external technical reference.

Current baseline mappings include:

| Adhya concept | FHIR resource |
|---|---|
| Mother | Patient |
| Child | Patient |
| Doctor | Practitioner |
| Provider relationship | CareTeam / PractitionerRole |
| Pregnancy | Condition / EpisodeOfCare — final mapping requires design decision |
| Clinic visit | Encounter |
| Clinical observation | Observation |
| Medication | MedicationRequest |
| Vaccination | Immunization |
| Appointment | Appointment |
| Clinical documentation | DocumentReference / clinical documentation |
| Alert | Communication / DetectedIssue |

Where the exact mapping is not finalized, agents must not invent a definitive mapping. Propose the mapping through the appropriate design document or ADR.

---

## 12. API Security Rules

Security is part of implementation, not a final-stage activity.

Agents must:

- validate untrusted input,
- enforce authentication where required,
- enforce authorization server-side,
- apply least privilege,
- validate patient/provider scope,
- prevent cross-patient access,
- avoid leaking sensitive information through errors,
- avoid logging secrets or tokens,
- add negative authorization tests for protected operations.

Authentication does not equal authorization.

A valid authenticated user must still be checked against the requested clinical resource.

---

## 13. Secrets and Configuration

Never commit:

- passwords,
- API keys,
- OAuth client secrets,
- private keys,
- tokens,
- production credentials,
- real patient information.

Use environment variables or the project's designated secret-management mechanism.

Example configuration files must contain placeholders only.

If an agent discovers a committed secret:

1. Treat it as compromised.
2. Recommend immediate rotation.
3. Stop propagating the secret.
4. Follow the security incident process.
5. Do not simply hide the secret in a subsequent commit.

---

## 14. AI / LLM Rules

The LLM subsystem is an information-support component, not an autonomous clinical decision-maker.

Agents must not implement functionality that:

- diagnoses patients,
- autonomously prescribes treatment,
- autonomously changes clinical records,
- bypasses authorization,
- retrieves unrestricted patient data,
- exposes another patient's context.

The secure LLM gateway must enforce:

`User Authorization → Context Authorization → Data Minimization → De-identification where applicable → Prompt/Tool Security → LLM → Audit`

Potential threats to consider include:

- prompt injection,
- sensitive-data leakage,
- excessive data exposure,
- unauthorized patient context,
- cross-patient contamination,
- insecure tool access,
- insufficient auditability.

---

## 15. PQC Research Rules

PQC functionality is part of the security/research layer.

The current research direction includes:

- ML-KEM for key establishment
- ML-DSA for signatures
- Classical cryptography
- PQC cryptography
- Hybrid approaches

Agents must distinguish:

- production security controls,
- experimental implementations,
- benchmark results,
- research assumptions.

Do not claim that an implementation is universally quantum-secure.

Benchmark claims must be supported by measured evidence.

Important metrics include:

- key generation time
- signing time
- verification time
- key sizes
- signature sizes
- ciphertext sizes
- CPU usage
- memory usage
- network overhead
- request latency

---

## 16. Database Rules

Database changes must use migrations.

Agents must consider:

- foreign-key relationships,
- uniqueness,
- nullability,
- indexes,
- auditability,
- migration rollback/recovery,
- backward compatibility,
- clinical-history preservation.

Avoid destructive schema changes without an explicit migration strategy.

---

## 17. Event-Driven Architecture

Event processing must preserve reliable clinical state.

Relevant event-driven components include:

- clinical observations,
- appointments,
- vaccination events,
- growth measurements,
- alerts,
- audit events.

Agents introducing an event must document:

- event name,
- producer,
- consumer,
- payload/schema,
- delivery expectations,
- retry behavior,
- failure behavior,
- idempotency requirements.

Siddhi rules must be testable with synthetic event streams.

---

## 18. Kubernetes and Platform Rules

Deployment changes must consider:

- Deployments
- Services
- Ingress
- ConfigMaps
- Secrets
- health probes
- resource requests/limits
- HPA
- Network Policies
- logging
- metrics
- tracing

Agents must avoid introducing unnecessary infrastructure complexity.

The platform should remain understandable and reproducible for the project team.

---

## 19. Testing Strategy

Testing should occur at the appropriate level:

`Unit → Integration → API → Security → End-to-End`

Security-sensitive features should include negative tests.

Examples:

- unauthenticated request
- wrong-role request
- wrong-patient request
- expired/invalid token
- malformed input
- excessive request rate
- unauthorized LLM context
- cross-patient access attempt

Do not test only successful paths.

---

## 20. Documentation Rules

When behavior changes, determine whether documentation must also change.

Potentially affected documentation:

- SRS
- architecture
- ADR
- database design
- FHIR design
- OpenAPI
- security architecture
- threat model
- deployment documentation
- runbooks
- research methodology

Do not create an ADR for every implementation detail. Use ADRs for decisions with meaningful architectural, security, interoperability, operational or research consequences.

---

## 21. Agent Behavior

Agents should:

- inspect before modifying,
- make the smallest coherent change,
- preserve existing architecture,
- explain assumptions,
- identify uncertainty,
- avoid speculative features,
- avoid unnecessary dependencies,
- avoid large unrelated refactors,
- test changes,
- update documentation,
- report incomplete work honestly.

Agents must never claim a test, deployment, review, benchmark, or security validation was performed when it was not.

---

## 22. Scope Control

The following are outside the current core scope unless explicitly approved:

- full hospital management
- billing
- insurance
- pharmacy management
- autonomous diagnosis
- autonomous treatment
- unrestricted medical AI
- real patient data
- unnecessary mobile-app expansion
- large-scale ML systems unrelated to the research objectives

If an implementation request expands scope, identify it before proceeding.

---

## 23. Research Reproducibility

Research-related changes must record:

- objective,
- hypothesis/research question,
- environment,
- software/library versions,
- configuration,
- dataset characteristics,
- experiment procedure,
- metrics,
- results,
- limitations.

Performance comparisons must use controlled and repeatable conditions.

---

## 24. Final Agent Checklist

Before creating a PR, the agent should verify:

- [ ] I read the issue and dependencies.
- [ ] I checked the relevant architecture/design documents.
- [ ] I stayed within issue scope.
- [ ] I used the correct branch type.
- [ ] I did not introduce secrets or real healthcare data.
- [ ] I considered authorization and data exposure.
- [ ] I added/updated appropriate tests.
- [ ] I updated affected documentation.
- [ ] I checked database/API/FHIR impacts.
- [ ] I recorded significant architectural decisions.
- [ ] I ran the available validation commands.
- [ ] I reported anything I could not validate.
- [ ] The PR references the GitHub Issue.

## 25. Related Documentation

- `docs/architecture/ARCHITECTURE.md`
- `docs/development/git-workflow.md`
- `docs/development/development-guide.md`
- `docs/development/coding-standards.md`
- `docs/development/environment-strategy.md`
- `docs/architecture/ADR/README.md`
- `docs/requirements/phase1-foundation.md`

This file should evolve as the project architecture and engineering process mature.

## 26. Backend Service Rules

These rules apply to backend APIs, database schemas, FHIR integration, asynchronous processing, and backend deployment. The approved requirements, architecture, ADRs, security design, FHIR/API specifications, and issue criteria remain governed by the source-of-truth hierarchy in Section 3. The backend scope and four-member allocation document prepared 09 December 2026 is a target proposal; do not treat it as proof that any service or API exists. If it conflicts with a higher-authority or existing architecture document, identify the conflict and resolve it through an approved decision before implementing the affected design.

### 26.1 Service and ownership boundaries

- IAM owns accounts, credentials, sessions, roles, permissions, clinic assignments, and identity/security audit events. Keep account IDs distinct from FHIR logical IDs and patient identifiers.
- The clinical service owns maternal clinical workflows and the FHIR adapter for canonical maternal resources. The FHIR server is authoritative for clinical facts represented as FHIR resources.
- Care Operations owns non-clinical workflow state such as assignment, collection workflow, reminder delivery, and operational task status. It may keep documented read projections keyed by FHIR logical IDs, but must not become a competing clinical source of truth.
- Child registration must create or maintain a canonical FHIR Patient through the designated FHIR adapter. Care Operations stores and validates the FHIR reference; it must not create a second authoritative child identity record. Preserve the mother → pregnancy → delivery → child links.
- ML and event processors consume only authorized, minimized events. They do not write clinical facts directly into another service's database or autonomously diagnose, prescribe, or modify records.
- Each service owns its schema and migrations. No service may read or write another service’s tables directly. Share data through documented APIs, events, or explicitly owned projections.

### 26.2 FHIR mapping and duplicate-data controls

Use the approved FHIR design and profiles as the implementation contract. The following baseline from the backend scope is provisional wherever the repository marks a mapping as undecided:

| Domain concept | FHIR representation | Ownership / duplicate-data rule |
|---|---|---|
| Mother or child | Patient; RelatedPerson for caregiver relationships where applicable | FHIR owns clinical identity. IAM account IDs and operational identifiers remain separate references. |
| Pregnancy | EpisodeOfCare for the care episode; coded Observation for LMP/EDD/gestational measures; Condition for pregnancy problems or risks | R4 has no standalone Pregnancy resource. Confirm profiles and exact representation before schema/API implementation. Preserve source, effective time, author, and reason for clinician-entered values. |
| Clinical measurements | Observation | FHIR owns measurements. Local latest-value fields are cache/projection only and must be rebuildable. |
| Ultrasound | DiagnosticReport with result Observations; ImagingStudy when image-study details are needed | Keep report interpretation distinct from atomic measurements. |
| Booking and delivered care | Appointment for booking; Encounter for care delivered; Procedure for performed interventions | Do not represent an appointment as a completed visit. |
| Birth and child | Newborn has its own Patient; delivery facts use suitable Encounter/Observation resources | Store each birth fact once and link views by stable references. |
| Vaccines | Immunization for administered doses; ImmunizationRecommendation for forecasts | Due/overdue is derived from schedule and administration dates, not a separately authoritative status. |
| Medicines | MedicationRequest for prescription; MedicationDispense for collection; MedicationAdministration only when administration is recorded | Do not copy prescription details into collection workflow records. |
| Screening and follow-up | QuestionnaireResponse for answers; Observation for structured findings; Condition for concerns; Task/CarePlan/ServiceRequest as appropriate | Keep clinical answers/findings separate from operational task assignment/status. Final mappings require approved design. |
| Home visits, feeding, supplements, dental | Encounter plus QuestionnaireResponse/Observation as appropriate; MedicationDispense/Administration for supplements when dispensed/administered | Separate clinical findings from reminders and task state. Confirm profiles before implementation. |
| Audit and provenance | AuditEvent for access/action audit; Provenance and FHIR history for clinical authorship/change history where supported | Each service produces its own events. A central audit projection is a read model, not the source of the originating audit record. |
| Clinics and care team | Organization, Location, Practitioner, PractitionerRole, CareTeam as applicable | Link FHIR actor/location IDs to IAM grants; do not merge the identifiers or ownership. |

Before implementing a mapping, verify the deployed FHIR server’s CapabilityStatement for required resource types, profiles, search parameters, operations (including Patient/$everything when required), version, and authorization behavior. Use coded concepts and UCUM units where applicable. Define validation and profile/extension decisions before database migrations.

Avoid storing the same fact as independently editable values in multiple services. Derived values such as gestational age, trimester, child age, vaccine due/overdue, and reminder status should be calculated from dated source records. If a clinician explicitly records a value that differs from a calculation, preserve the recorded value with author, timestamp, source, and reason; do not silently overwrite it with a derived value. Keep recommendation/schedule, administered event, follow-up task, and notification as separate concepts. Every projection must document its source resource, selected fields, refresh/event strategy, staleness behavior, and rebuild path.

### 26.3 Persistence and cross-service consistency

- Use PostgreSQL for transactional service data unless an approved ADR selects another store. Any alternative must name its owner, consistency model, migration/backup strategy, and reason.
- All schema changes require versioned, reviewable migrations with foreign keys, uniqueness, nullability, indexes, rollback/recovery notes, and preservation of clinical history considered explicitly. Never use OPD numbers as primary keys.
- Do not claim a single ACID transaction across a service database and the external FHIR server. For FHIR writes, use an idempotent command journal, stable request/correlation IDs, retry rules, and reconciliation for partial failure.
- Use transactional outboxes for events emitted from a service database. Consumers must be idempotent, validate event schema/version, and document retry, dead-letter/failure handling, and ordering assumptions.
- Cross-service references must be validated through the owning service or a documented trusted event contract; do not rely on unverified client-supplied identifiers.

### 26.4 API, authorization, and audit

- Publish versioned OpenAPI contracts for service APIs. Validate inputs, pagination, error responses, request IDs, and compatibility. Gateway authentication does not replace service-side authorization.
- Enforce authorization on every resource operation using role, clinic/caseload, parent-child relationship, and patient scope as applicable. Include negative tests for cross-patient, wrong-role, and unauthenticated access on protected endpoints.
- FHIR export and Patient/$everything access must be explicitly authorized, scoped to the requested patient, and respect server-supported pagination and search behavior. Do not expose unrestricted FHIR-server access through the browser.
- Record sensitive access, denied access, and clinical changes with actor, action, resource, outcome, and timestamp while minimizing identifiers and clinical detail in logs. Preserve clinical record history and correction reason.
- Keep Member 1 responsibilities (gateway transport, authentication/authorization enforcement) separate from Care Operations ownership of notification/reminder records and delivery workflow.

### 26.5 Events, reminders, and clinical rules

For every event, document its name, producer, consumer, schema/version, identifiers, minimum necessary payload, delivery/retry behavior, failure path, and idempotency key. Publish clinical changes only after durable persistence or through an outbox. Derived alerts must preserve source references and distinguish rule output from clinician assessment. Clinical thresholds and schedules require an approved clinical/local-policy source; demo assumptions must be labeled and must not silently become production rules.

### 26.6 Backend stack and implementation allocation

Use the backend stack in the approved architecture/ADR. The 09 December 2026 scope proposes Java/Spring Boot for IAM, clinical, and care-operations services; a designated FHIR R4 server and adapter; Kafka for events; Python/FastAPI for ML; and a Java event processor. This proposal does not supersede a higher-authority repository decision. In particular, reconcile the existing run-guide reference to a Go clinical backend and architecture references to HAPI FHIR, WSO2 mediation, and Siddhi before selecting or changing runtime components. Do not add duplicate gateways, FHIR servers, databases, or event processors to make the docs appear consistent.

Treat the four-member allocation as ownership guidance, not as a reason to create service boundaries that duplicate domain ownership: Member 1 IAM/security/gateway; Member 2 maternal clinical and FHIR adapter including canonical child Patient creation; Member 3 CHDR/care operations and workflow projections; Member 4 ML/event processing/reporting. Document API/event contracts between owners before parallel implementation.

### 26.7 Synthetic data and readiness

Use synthetic healthcare data only in development, testing, research, and demonstrations. Seed data must be deterministic, clearly labeled, and structurally representative without containing real patient data. Do not describe frontend fixtures or session-only UI state as a backend record, persisted clinical data, or a completed API. Before claiming a backend capability is implemented, point to its service/API, migration or FHIR profile, authorization path, tests, and operational configuration.

## 27. UI workspace

- Follow [DESIGN.md](DESIGN.md) for the portal visual system.
- The Next.js App Router entry points and Tailwind theme live in `apps/web/src/app/`. Shared UI, portal screens, and authenticated workspace state live in `apps/web/src/ui/`.
- `apps/web/src/app/page.tsx` serves the public landing page. Keep its sections, language and portal previews, onboarding walkthrough, and scoped styles in `apps/web/src/ui/landing/`. Use fictional landing fixtures and route Get started to `/login`.
- The Next.js workspace loads scoped records from its API and starts without fixture records. Reuse CHDR utilities in `apps/web/src/lib/chdr/`. The legacy Vite preview and tests can use synthetic fixtures in `apps/web/src/lib/demo/`. Use synthetic healthcare data for local verification.
- Place custom illustrations and avatars in `apps/web/public/assets/`, the frontend’s `public/assets/` directory. Use `@phosphor-icons/react` for navigation, status, and actions. Give icon-only controls accessible names.
- Whenever you can execute commands, start the dev server, or inspect the UI in a browser directly, do so autonomously without asking first. Run the Next.js frontend and verify the affected workflows at desktop and mobile widths.
