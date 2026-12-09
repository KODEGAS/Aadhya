# ADR-0001: Custom Spring Boot Identity and Access Management Service

- **Status:** Accepted
- **Date:** 2026-12-04
- **Related issue:** #15

## Context

The F14 baseline identifies WSO2 API Manager for API gateway responsibilities and OAuth2/OIDC identity integration. The initial local run guide also describes WSO2 Identity Server as the IAM preview component.

The project implementation decision is to own identity, authentication, session lifecycle, role/permission management, and security auditing in a dedicated Spring Boot microservice. The MVP authentication method is username/email and password. The required application roles are DOCTOR, MOTHER_CAREGIVER, CLINIC_STAFF, MIDWIFE, and ADMIN.

## Decision

1. Implement a dedicated IAM service in `apps/iam` using Java 21 and Spring Boot.
2. Keep WSO2 API Manager as the API gateway and policy/rate-limiting layer. Do not deploy WSO2 Identity Server as the identity provider for this design.
3. The IAM service owns user credentials, role and permission assignments, login/session lifecycle, refresh-token state, signing-key publication, and IAM security audit events.
4. Use Spring Security and standards-based OAuth 2.0 / OpenID Connect flows. Browser-based clients must use Authorization Code with PKCE. The deprecated Resource Owner Password Credentials grant must not be implemented.
5. Use short-lived, asymmetrically signed JWT access tokens. Validate issuer, audience, expiry, not-before, signature and allowed algorithm at resource services. Do not place clinical records, passwords, refresh tokens, or other secrets in JWT claims.
6. Use opaque, high-entropy refresh tokens stored only as hashes. Rotate refresh tokens on use, detect reuse, and revoke the affected token family/session.
7. Persist sessions so users can inspect and revoke active sessions. Access-token revocation is bounded by access-token expiry unless a resource service also checks session state or a revocation mechanism.
8. Store passwords using Argon2id through a vetted password encoder. Never store plaintext or reversibly encrypted passwords.
9. Model permissions as database-managed capabilities and enforce authorization server-side. Role membership alone does not replace patient/resource-level authorization in clinical services.
10. Record security-relevant events without recording passwords, access/refresh tokens, or unnecessary clinical content.
11. Seed the five required role identifiers. Permission grants must be reviewed against approved workflows before assigning a default role-permission matrix.

## Alternatives considered

- **WSO2 Identity Server:** already present in the initial preview documentation, but does not match the project decision to own IAM implementation and session/permission behavior in the Spring Boot service.
- **Custom JWT endpoints without OAuth2/OIDC:** simpler initially, but creates a bespoke authentication protocol and weakens interoperability.
- **External identity provider:** reduces implementation ownership but is outside the selected MVP direction.

## Consequences

- The project must operate and secure an additional stateful service and its database schema.
- OAuth2/OIDC configuration, client registration, signing-key rotation, session revocation, and recovery procedures become project responsibilities.
- WSO2 API Manager remains responsible for gateway concerns; it must trust only tokens issued by the IAM service and must not become a second source of identity truth.
- Clinical services remain responsible for object-level and patient-scope authorization.

## Security impact

This decision centralizes credential and session controls but makes the IAM service security-critical. It requires password hashing, login throttling, secure cookie/CSRF handling where browser cookies are used, refresh-token rotation and reuse detection, key protection/rotation, strict JWT validation, least privilege, audit protection, and negative authorization tests.

No production signing private key or database credential may be committed. Development and tests must use synthetic identities only.

## Operational impact

The service requires a dedicated database/schema, migrations, health checks, secret injection, backups, monitoring, and documented key-rotation/recovery procedures. The service must fail closed if signing configuration is invalid.

## Related issues

- #15 — [F14] API Gateway, OAuth2/OIDC & Authorization
