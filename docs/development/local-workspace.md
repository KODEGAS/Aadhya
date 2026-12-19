# Run the authenticated Adhya workspace locally

The local workspace starts without fixture accounts or patient records. It uses PostgreSQL for identity and clinical projections, WSO2 FHIR R4 for clinical resources, and Kafka for durable event delivery. Development and verification use synthetic data.

## Start on Windows

Install Java 21, Maven, and Node.js 22.18 or later. Provision local PostgreSQL databases for IAM, clinical records, and care operations. Give each service a separate database owner. Start WSO2 FHIR R4 with its own database and start a Kafka broker. Use loopback addresses for all local services.

Supply these environment variables to PowerShell from your private local configuration.
Use dedicated databases for the extracted services. Keep any databases from the
previous integrated demo available for separate synthetic verification.

| Service | Settings |
| --- | --- |
| IAM database | `IAM_DB_URL`, `IAM_DB_USERNAME`, `IAM_DB_PASSWORD` |
| Clinical database | `ADHYA_CLINICAL_DB`, `ADHYA_CLINICAL_DB_USER`, `ADHYA_CLINICAL_DB_PASSWORD` |
| Care operations database | `ADHYA_OPS_DB`, `ADHYA_OPS_DB_USER`, `ADHYA_OPS_DB_PASSWORD` |
| WSO2 FHIR R4 | `ADHYA_FHIR_URL` |
| Kafka | `ADHYA_KAFKA` |

From the repository root, run:

```powershell
.\infra\local\start-workspace.ps1 -AdminEmail 'admin@adhya.local'
```

Open [the sign-in page](http://localhost:3000/login). On a fresh IAM database the launcher provisions one administrator. Its temporary password is in `%LOCALAPPDATA%\Adhya\workspace\initial-admin-password.txt`. Replace it at the first sign-in. The launcher retains local configuration in that directory between restarts.

## Provision the four portals

1. In **Admin → Platform overview**, add a clinic. Use **Users & roles** to provision a doctor, nurse, or midwife with that clinic and a unique temporary password.
2. The clinician signs in, replaces the temporary password, and registers a maternal record with an OPD number.
3. In **Users & roles**, provision a Patient account for that clinic and OPD number. Verify the account holder's identity using the clinic's approved process before sharing credentials.
4. The midwife registers a child and selects the corresponding maternal record. The Patient account can view the linked child in Family CHDR.

The administrator can suspend or reactivate accounts, assign roles and clinics, and issue a new temporary password. Suspending an account or updating its access or credentials invalidates existing sessions. Account holders can change their password or sign out in the account menu.

## Temporary local role sign-in

When the separate synthetic demo services are already running on loopback ports 8080 and 8081, pass their private gateway key file to the launcher with `-PreviewGatewayKeyFile`. The sign-in page then offers one-click access to the four sample workspaces. Sign out to choose another role. **Sign in with an account** opens the credential form for the authenticated workspace.

Role selection is available only on the loopback Next.js development server. It uses the synthetic services and their separate session cookie. Omit the preview key to restore the credential-only page.

## Verify with synthetic records

Run `npm run typecheck:ui` and `npm test` in `apps/web`, and `mvn test` in each Spring Boot service.

The [verification script](../../apps/web/scripts/check-extracted-workspace.mjs)
exercises the gateway and extracted services with synthetic records. From the
repository root, set `ADHYA_TEST_WEB_URL`, `ADHYA_TEST_ADMIN_EMAIL`, and
`ADHYA_TEST_ADMIN_PASSWORD_FILE`, then run
`node apps/web/scripts/check-extracted-workspace.mjs`. Use a disposable
workspace. The script creates test clinics and records and updates its private
test password file on first sign-in.

## Security and clinical boundaries

The browser uses a server-backed session cookie. The same-origin gateway checks the configured origin for writes. IAM enforces credential and account state, and the clinical API checks permissions and clinic or family scope on protected operations. The login flow uses Argon2id, per-account throttling, session rotation, and server-side logout. The [OWASP authentication guidance](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html) and [session-management guidance](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html) inform these controls.

Trusted local integrations can use IAM's signed access tokens and rotating refresh tokens through the private service interface. The browser gateway exposes only the session-based authentication endpoints.

Vaccinations and home visits show recorded care. Reminders use follow-up dates recorded by care staff. The workspace does not apply the unapproved booklet schedule as live clinical policy. Growth indicators are advisory review flags. The workspace excludes ML.

This loopback setup is for development. A deployment that handles real records requires institution-approved clinical schedules and FHIR profiles, HTTPS with secure session cookies, reviewed account recovery and MFA, backups with tested recovery, and a privacy and security review. Workspace summaries are limited to 500 records per record type after authorization.
