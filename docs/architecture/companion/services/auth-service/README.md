# Auth Service (`auth-service`)

**Stack:** Spring Boot 3 + Spring Security + Spring Data JPA + PostgreSQL (`auth_db`)

## Purpose
Owns user identities, credentials, role-based access control (`PATIENT`, `DOCTOR`, `NURSE`, `MIDWIFE`, `ADMIN`), clinic assignments, and JWT issuance.

## How to Implement
1. **Bootstrap Project:** Generate a Spring Boot project (Maven `pom.xml`) with `spring-boot-starter-web`, `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server` (or `jjwt`), `spring-boot-starter-data-jpa`, `postgresql`, and `spring-kafka`.
2. **Database (`auth_db`):**
   - Create `users` table: `id`, `email`, `phone`, `password_hash`, `role`, `clinic`, `status` (`ACTIVE` | `SUSPENDED` | `PENDING_PROFILE`), `fhir_patient_id` (nullable, indexed), `last_login_at`.
   - Create `refresh_tokens` and `outbox_events` tables.
3. **Endpoints:**
   - `POST /auth/login` → Returns access JWT (`sub`, `role`, `clinic`, `fhirPatientId`) + refresh token.
   - `POST /auth/refresh` → Issues a new access JWT.
   - `GET /.well-known/jwks.json` → Exposes RSA public key for `api-gateway`.
   - `GET/POST/PATCH /admin/users` → Admin user management (emits `audit.events` via outbox).
4. **Zero-Orphan Linking:**
   - Consume `clinical.patient.upserted` from Kafka (or accept link from saga) to set `fhir_patient_id` and transition `PENDING_PROFILE` → `ACTIVE`.
5. **Containerization:** Add `Dockerfile` (Eclipse Temurin JDK/JRE) and wire into `docker-compose.yml`.
