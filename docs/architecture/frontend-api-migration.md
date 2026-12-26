# Frontend API migration

The Next.js gateway registers allowed method and path pairs in
`apps/web/src/app/api/v1/routes.ts`. All browser calls use `/api/v1`.
The production gateway requires the configured URL for the owning service and
returns a safe 503 when that service is unavailable. Unmapped routes return 404.
The loopback preview uses separate services, credentials and cookies, and is
available only with the development server.

| Caller | Method and gateway path | Request and response | Owner and scope |
| --- | --- | --- | --- |
| Sign-in and account forms, server session bootstrap | POST auth/login, auth/password, auth/logout; GET auth/session | Credentials or session cookie; identity | IAM; caller's session |
| Admin users and audit | GET/POST admin/users; PATCH admin/users/{id}; GET admin/iam-audit | Account changes and audit rows | IAM; administrator |
| Portal workspace | GET portal/summary | Scoped maternal data, clinical records and CHDR forecasts | Maternal Clinical; patient link or staff clinic |
| Portal workspace | GET alerts, appointments, medication-collections, notifications/reminders | Authorized operational records and acknowledgements | Care Operations; affected patient or staff clinic |
| Clinical portal | GET/POST patients/mothers; GET patients/mothers/{id}; POST patients/mothers/{id}/pregnancies; GET pregnancies and pregnancies/{id} | Maternal and pregnancy DTOs | Maternal Clinical; clinical creation or authorized reads |
| Clinical portal | GET/POST pregnancies/{id}/observations, ultrasounds, delivery, postpartum-visits | Typed encounter and findings data | Maternal Clinical; clinical actor and pregnancy scope |
| Midwife and Family CHDR | GET/POST children; GET children/{id}/overview; GET/POST children/{id}/{section} | Child identity or section record | Maternal Clinical; authorized clinic, linked caregiver for reads and draft assessment answers |
| CHDR record review | PATCH children/{id}/{section}/{recordId}; PATCH assessments and dental records with /verify | Version, correction reason, changed values or review decision | Maternal Clinical; midwife correction, PHM or doctor verification |
| CHDR forecast | GET/POST children/{id}/vaccine-forecast | Calculated forecast; POST publishes a FHIR snapshot | Maternal Clinical; scoped read, staff publication, configured policy required |
| Notifications and triage | GET alerts, notifications, notifications/stream; POST alerts/{id}/acknowledge; POST children/{id}/reminders/acknowledge or appointments/{id}/reminders/acknowledge | Operational alerts, SSE, or reminder key | Care Operations; current visible reminder and midwife for reminder acknowledgements |
| Clinical scheduling | POST appointments; POST appointments/{id}/cancel, complete, no-show or reschedule | FHIR patient ID, date-time range, status response | Care Operations; authorized staff |
| Medication forms | GET/POST patients/{id}/medication-requests | Prescription with canonical subject | Maternal Clinical; authorized clinical actor for prescribing |
| Collection forms | GET/POST medication-collections; POST medication-collections/{id}/collect | Validated prescription reference and slot; collection state | Care Operations; patient may book their own slot; staff mark dispensing |
| Clinical export | GET fhir/Patient/{id} or fhir/Patient/{id}/$everything?page={page} | Patient or patient-scoped FHIR Bundle | Maternal Clinical; in-scope provider or caregiver |
| Platform admin and clinical dashboard | POST admin/clinics; GET admin/health, admin/audit-logs, reports/clinic-summary | Clinic data, health, audit or counts | Clinical owns clinics, health and clinic counts; Care Operations owns operational audit |

The browser composes the authorized clinical snapshot and Care Operations lists
in parallel. Writes refresh the snapshot. A required dependency failure displays
a retryable error and leaves the previous snapshot available. Empty successful
responses remain empty. New writes carry an idempotency key. The gateway assigns
a request ID and forwards only the session cookie needed by the selected service.
The internal child reminder read forwards that request ID and the caller session.

The clinical identifier index contains scope and FHIR references. FHIR contains
clinical facts and version history. Care Operations stores appointment and
collection workflow, event-derived alerts, and reminder delivery and
acknowledgement. Reminders are evaluated on read from the latest scoped records
or bookings. An in-app reminder delivery is recorded when it is returned to the
caller. There is no external message channel in this workflow.

Use the extracted services in the root Compose setup. For staged rollout, run
the synthetic gateway checks on the candidate deployment before sending user
traffic. Retain the prior images and service configuration for rollback. Avoid
parallel writers for the same clinical records. Keep databases and FHIR history
intact during rollback and reconcile pending writes before switching writers.
See [the run guide](../development/run-guide.md) for startup and verification.
