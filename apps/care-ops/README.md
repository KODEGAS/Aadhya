# Care Operations Service

Spring Boot service boundary for child health record workflows, appointments,
collection status, reminders, follow-ups, alerts, and operational projections.
Store references to canonical FHIR resources instead of editable copies of clinical
facts. Child Patient creation remains owned by the maternal clinical service.

The local Compose stack routes appointments, medication collection, alerts, and reminders to this service.
Workflow rows store assignment and slots. Appointment and MedicationDispense facts are written to FHIR with Provenance.

## Run

```sh
mvn -f apps/care-ops/pom.xml spring-boot:run
```

The default port is `8083`. Configure `ADHYA_CARE_OPS_PORT` through the environment.

## Boundary

- Owns operational workflow state and rebuildable projections.
- Consumes documented clinical events and validates FHIR references.
- Does not write clinical facts or access the clinical service database directly.
- Enforces role, clinic, patient, and mother-child scope server-side.
