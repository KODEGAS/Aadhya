# Maternal Clinical Service

Spring Boot service boundary for maternal clinical workflows and the approved FHIR
adapter. Clinical facts represented by FHIR resources remain canonical in WSO2 FHIR;
local journal and projection data must be documented, rebuildable, and keyed by FHIR
logical IDs.

This first slice provides an independently buildable service and a liveness endpoint.
Clinical routes, persistence migrations, FHIR profiles, and authorization filters are
introduced in subsequent extraction steps. Until then, `apps/demo-api` remains the
authoritative implementation for the integrated workspace.

## Run

```sh
mvn -f apps/maternal-clinical/pom.xml spring-boot:run
```

The default port is `8082`. Configure `ADHYA_CLINICAL_PORT` and `ADHYA_FHIR_URL`
through the environment. Do not place credentials or real healthcare data in local
configuration or fixtures.

## Boundary

- Owns maternal, pregnancy, delivery, and child-linking clinical commands.
- Writes canonical clinical facts through the FHIR adapter.
- Publishes versioned events through a transactional outbox.
- Enforces patient, clinic, role, and mother-child authorization server-side.
- Does not own IAM tables or care-operations workflow state.
