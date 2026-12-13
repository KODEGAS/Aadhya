# Run the integrated Adhya demo

This guide describes the earlier `feature/integrated-adhya-demo` branch. Use the [local workspace guide](local-workspace.md) for the authenticated system on the current branch.

The four Next.js portals use synthetic records with PostgreSQL, WSO2 FHIR R4, and Kafka. The browser role picker opens one of four fixed demo accounts through IAM. All demo services bind to loopback.

## Start on Windows

Install Java 21, Maven, Node.js 22.18 or newer, and Docker Compose. From the repository root, run:

```powershell
.\infra\local\start-demo.ps1 -WithCompose
```

Open the [demo](http://127.0.0.1:3000/) and use the role switcher. The IAM, API and web process IDs and log directory appear when startup succeeds. The script creates a private runtime directory for generated local credentials, fixture export and logs. Preserve that directory between runs against the same data volumes.

For native services, start PostgreSQL on loopback port 55432 with databases `adhya_iam`, `adhya_clinical`, and `adhya_ops`; run a separate FHIR database and WSO2 FHIR on port 9090; and run Kafka on port 19092. Use the matching database owner and runtime credentials. Run the launcher without `-WithCompose` against that runtime directory. The service configuration also accepts overrides documented in [application.yml](../../apps/demo-api/src/main/resources/application.yml).

## Verify a synthetic workflow

```powershell
node apps/web/scripts/check-integrated-demo.mjs
```

The check verifies authorization and creates labeled synthetic demo records to test persistence, FHIR, event delivery, and audit. It leaves records in the configured demo databases. Set `ADHYA_DEMO_PASSWORD` from the private runtime file if you also want to exercise signed-token login and refresh rotation.

- As Clinical, register a fictional mother, record a pregnancy and observation, and preview the authorized FHIR export.
- As Midwife, register a fictional child, link the child to the demo mother, record growth and a correction, and inspect the previous values and audit trail.
- As Mother, open Family CHDR. The linked record is shared through the backend and appears in another browser session using the same demo account.
- As Admin, view the live service checks, inspect the audit log and create or suspend demo accounts.

The [OpenAPI contract](../../contracts/openapi/demo-v1.json) and [demo architecture decision](../architecture/ADR/ADR-0001-integrated-synthetic-demo.md) describe the interfaces and deployment boundaries. The FHIR export is limited to the selected mother under an authorized account. The local WSO2 implementation returns a bounded patient compartment bundle. Pagination and conformance for an arbitrary FHIR server are outside the demo.

## Demo boundaries

This configuration assumes synthetic data and a private host. The role picker allows choosing the seeded demo accounts. The gateway checks the browser origin on writes. Deployed TLS, federated OAuth/OIDC clients, inter-service deployment isolation, reviewed clinical profiles, clinical translation review, ML, and production hardening remain outside this setup.

The API exposes live metrics at `http://127.0.0.1:8080/actuator/prometheus`. Use request IDs to correlate errors with service logs and audit entries. Kafka outbox and failed-delivery counts are available in Admin. See the [event contract](../../contracts/events/kafka/README.md) for retry behavior.
