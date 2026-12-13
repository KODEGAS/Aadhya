# Adhya IAM Service

The integrated demo runs this service with the `demo` profile and the same-origin Next.js gateway. That profile supports the synthetic role picker, Argon2 password login, browser sessions, signed JWTs, refresh rotation, demo account administration, and IAM audit events. See the [integrated demo guide](../../docs/development/integrated-demo.md) for startup and verification.

Spring Boot identity and access management service. This service is the identity authority for Adhya; WSO2 API Manager remains the API gateway.

## MVP scope

- Password-based user authentication.
- Required roles: `DOCTOR`, `MOTHER_CAREGIVER`, `CLINIC_STAFF`, `MIDWIFE`, and `ADMIN`.
- OAuth 2.0 / OpenID Connect authorization using Authorization Code with PKCE for browser clients.
- Short-lived asymmetric JWT access tokens.
- Opaque, hashed, rotating refresh tokens with reuse detection.
- Persistent session listing and revocation.
- Database-managed roles and permissions.
- Security audit events for authentication and session/security operations.

MFA, social login, biometric login, external federation, and PQC-based token signing are not part of the password-authentication MVP.

## Responsibilities and trust boundaries

- IAM owns credentials, identity accounts, role/permission assignments, OAuth clients, sessions, refresh-token state, signing keys/JWKS, and IAM security events.
- WSO2 API Manager owns gateway routing, API policies, and rate limits. It validates tokens issued by IAM; it is not a second identity store.
- Clinical services enforce object-level authorization and patient/caregiver/provider relationships. A valid JWT or role does not by itself authorize access to a patient record.
- User identity IDs must remain distinct from patient, practitioner, and operational OPD identifiers.

## Directory layout

```text
apps/iam/
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/com/adhya/iam/
    │   └── resources/
    │       └── db/migration/
    └── test/
        └── java/com/adhya/iam/
```

## Prerequisites

- Java 21
- Maven 3.9+
- PostgreSQL 16+

## Configuration

The service uses externalized configuration. Set the following environment variables before running:

| Variable | Purpose |
|---|---|
| `IAM_DB_URL` | JDBC URL for the IAM database |
| `IAM_DB_USERNAME` | Least-privileged IAM database username |
| `IAM_DB_PASSWORD` | IAM database password |
| `IAM_ISSUER` | Public issuer URL advertised in tokens and discovery metadata |

Do not commit local environment files, database credentials, client secrets, or signing private keys. Production signing keys must be injected through the approved secret-management mechanism. The service must not generate a new signing key on every restart.

## Run

```bash
export IAM_DB_URL='jdbc:postgresql://localhost:5432/adhya_iam'
export IAM_DB_USERNAME='adhya_iam'
export IAM_DB_PASSWORD='<local-secret>'
export IAM_ISSUER='http://localhost:8081'
mvn -f apps/iam/pom.xml spring-boot:run
```

The database must exist and the configured account must have only the privileges required by this service. Flyway owns the IAM schema migrations.

## Security implementation sequence

1. Database schema and role/permission persistence.
2. Password credential lifecycle, Argon2id hashing, login throttling, and generic authentication errors.
3. Authorization Code + PKCE configuration and JWT/JWKS signing/validation.
4. Opaque refresh-token rotation, reuse detection, session listing, and revocation.
5. Permission evaluation and integration contract for gateway/resource services.
6. Audit event persistence, security tests, and operational hardening.

The initial commit establishes the service boundary and schema foundation; it does not claim that authentication endpoints or production token issuance are already complete.

## Data policy

Use synthetic accounts and identities only. Never place real patient information, credentials, access tokens, refresh tokens, or private keys in fixtures, logs, or source control.
