# API Gateway / BFF (`api-gateway`)

**Stack:** Go (`net/http` or Chi/Fiber)

## Purpose
Single entry point for the TanStack Start frontend (`/api/v1/*`). Handles authentication enforcement, request routing, **API composition** (joining FHIR + MongoDB + ML responses), and real-time SSE alert streaming.

## How to Implement
1. **Initialize Go module:** `go mod init adhya/api-gateway`.
2. **JWT Middleware:**
   - Fetch public keys from `auth-service` JWKS endpoint (`/.well-known/jwks.json`).
   - Validate `Authorization: Bearer <token>` on all protected routes.
   - Inject `X-User-Id`, `X-User-Role`, `X-Clinic`, and `X-Fhir-Patient-Id` headers when forwarding downstream.
3. **Proxy & Aggregation Routes:**
   - `/api/v1/auth/*`, `/api/v1/admin/users/*` → `auth-service`
   - `/api/v1/patients/*`, `/api/v1/pregnancies/*`, `/api/v1/fhir/*` → `clinical-service`
   - `/api/v1/appointments/*`, `/api/v1/chdr/*`, `/api/v1/alerts/*`, `/api/v1/events` → `care-ops-service`
   - `/api/v1/ml/*` → `ml-service`
   - **Composed Endpoints** (e.g., `GET /api/v1/portal/summary`, `GET /api/v1/clinical/patients/{id}/full`): Call `clinical-service` and `care-ops-service` in parallel (`errgroup`) and merge by `fhirPatientId`.
4. **Real-Time Alerts (SSE):**
   - Expose `GET /api/v1/events/stream` consuming `incidents.critical` from Kafka and pushing updates to connected `clinical` / `midwife` clients.
5. **Health Aggregation:**
   - Expose `GET /healthz` checking Auth, Clinical, WSO2 FHIR (`/fhir/r4/metadata`), Care Ops, and ML.
6. **Containerization:** Add a multi-stage `Dockerfile` and wire it into root `docker-compose.yml`.
