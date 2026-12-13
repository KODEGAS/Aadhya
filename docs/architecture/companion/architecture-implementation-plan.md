# Adhya Mother & Child Companion — Microservice Architecture & Implementation Plan

> **Status:** Greenfield backend — **no backend service (including Auth) is implemented yet**. Currently only the TanStack Start frontend (`src/`) and the WSO2 FHIR + Postgres `docker-compose.yml` exist.
>
> **Goal:** Build a minimal, loosely coupled microservice backend using **Spring Boot (Auth)**, **Go (API Gateway/BFF & Clinical FHIR Service)**, **WSO2 FHIR Server + PostgreSQL**, **Node.js + Mongoose (MongoDB)**, **Python (ML Weight & Growth Prediction)**, **WSO2 Siddhi (Fast Incident CEP)**, and **Apache Kafka**, while keeping the **TanStack Start** frontend clean and Lovable-compatible.

---

## 1. Core Architectural Principles (Industrial Standards)

1. **Loosely Coupled Services (Database-per-Service):**
   - No service reads or writes another service's database directly.
   - Every service communicates only via **REST/gRPC** (through the BFF/Gateway for reads & commands) or **Apache Kafka** (for asynchronous events).
2. **Single Source of Truth per Domain:**
   - **Auth & Roles** → Spring Boot + PostgreSQL (`auth_db`)
   - **Clinical & EHR (FHIR R4)** → WSO2 FHIR Server + PostgreSQL (`fhirdb`)
   - **Care Operations, CHDR, Alerts, Audit Logs** → Node.js (Mongoose) + MongoDB (`adhya_ops`)
   - **ML Predictions** → Python (FastAPI) + model artifacts
   - **Real-Time Incident Detection** → WSO2 Siddhi CEP (in-memory stream windows)
3. **Zero Orphan Records Guarantee:**
   - **Canonical ID (`fhirPatientId`):** Every Mother and Child is registered in WSO2 FHIR first to receive a `fhirPatientId` (alongside `opd` / `regNo`). All other DBs store `fhirPatientId` as their correlation key.
   - **Transactional Outbox:** Services write their DB record and an `outbox_events` entry in the **same local transaction**, so Kafka never misses an event if a broker hiccups.
   - **Saga Rollback:** Multi-step user/patient onboarding uses compensating rollbacks if any step fails.
   - **Soft-Delete Only:** Records are deactivated (`active: false` / `SUSPENDED` / `archived: true`), never hard-deleted.

---

## 2. High-Level System Architecture

```mermaid
flowchart LR
    FE["Frontend (TanStack Start)"] --> BFF["API Gateway / BFF (Go)"]

    BFF --> AUTH["Auth Service (Spring Boot)"]
    BFF --> CLIN["Clinical Service (Go)"]
    BFF --> OPS["Care Ops Service (Node + Mongoose)"]
    BFF --> ML["ML Weight Service (Python FastAPI)"]

    AUTH --> AUTHDB[("PostgreSQL (auth_db)")]
    CLIN --> FHIR["WSO2 FHIR Server (R4)"]
    FHIR --> FHIRDB[("PostgreSQL (fhirdb)")]
    OPS --> MONGO[("MongoDB (adhya_ops)")]

    CLIN -- "Outbox -> Kafka" --> KAFKA["Apache Kafka"]
    OPS -- "Outbox -> Kafka" --> KAFKA
    AUTH -- "Outbox -> Kafka" --> KAFKA

    KAFKA --> SIDDHI["WSO2 Siddhi CEP"]
    KAFKA --> ML

    SIDDHI -- "incidents.critical" --> KAFKA
    ML -- "ml.predictions.weight" --> KAFKA
    KAFKA -- "alerts, summaries & audit" --> OPS
    BFF -. "SSE Real-Time Alerts" .-> FE
```

---

## 3. Minimal Microservice Repository Structure

To keep **Lovable** sync working (which expects `package.json`, `vite.config.ts`, and `src/` at the root) while keeping the backend as minimal as possible, place only `services/`, `contracts/`, and `docker-compose.yml` alongside `src/`:

```text
adhya-mother-child-companion/
├── src/                          # Existing TanStack Start frontend (root for Lovable)
├── docs/
│   ├── api-integration.md        # Frontend <-> API contract tracker
│   └── architecture-implementation-plan.md
├── contracts/                    # Minimal shared Kafka event & API schemas
│   └── kafka/                    # JSON schemas for Kafka topics
├── services/
│   ├── api-gateway/              # Go BFF: JWT check, API composition, SSE alerts
│   │   ├── Dockerfile
│   │   ├── go.mod
│   │   └── main.go
│   ├── auth-service/             # Spring Boot (greenfield): Auth, JWT/JWKS, roles, users
│   │   ├── Dockerfile
│   │   ├── pom.xml
│   │   └── src/
│   ├── clinical-service/         # Go: WSO2 FHIR R4 facade + Outbox/Kafka producer
│   │   ├── Dockerfile
│   │   ├── go.mod
│   │   └── main.go
│   ├── care-ops-service/         # Node.js + Mongoose: Appointments, CHDR, Alerts, Audit Logs
│   │   ├── Dockerfile
│   │   ├── package.json
│   │   └── src/                  # models/, routes/, consumers/
│   ├── ml-service/               # Python FastAPI: Weight & WHO growth prediction
│   │   ├── Dockerfile
│   │   ├── requirements.txt
│   │   └── app.py
│   └── siddhi-cep/               # WSO2 Siddhi: Fast incident rules (.siddhi)
│       ├── Dockerfile
│       └── apps/
│           └── incidents.siddhi
└── docker-compose.yml            # WSO2 FHIR, Postgres, MongoDB, Kafka + all 6 services
```

> **Why 6 services?** Merging audit-log consumption into `care-ops-service` (which already owns MongoDB + Mongoose) eliminates an extra microservice while keeping clinical, auth, operational, ML, and CEP domains cleanly separated.

---

## 4. All User Flows (Explained Simply)

### Flow 1: Login & Role Routing (All Users)
1. User enters email/phone + password on the frontend.
2. **Go BFF** forwards `POST /api/v1/auth/login` to **Spring Boot Auth Service**.
3. **Auth Service** verifies credentials in `auth_db`, returns a **JWT** containing `{ sub, role, clinic, fhirPatientId }` and a refresh token.
4. Frontend stores the session and routes the user based on `role`:
   - `PATIENT` → `/portal`
   - `MIDWIFE` → `/midwife`
   - `DOCTOR` / `NURSE` → `/clinical`
   - `ADMIN` → `/admin`

---

### Flow 2: Mother / Patient Portal (`/portal/*`)
**Goal:** View pregnancy progress, weight chart, upcoming appointments, medications, and child CHDR/vaccinations.

1. **Dashboard Load (`/portal`):**
   - Frontend calls `GET /api/v1/portal/summary`.
   - **Go BFF** verifies JWT (`role = PATIENT`, `fhirPatientId`), then fetches **in parallel**:
     - Mother + active Pregnancy + Observations from **Go Clinical Service (WSO2 FHIR)**.
     - Next Appointments + Medication collection status + latest ML weight insight from **Care Ops (MongoDB)**.
   - BFF returns one combined JSON payload—no frontend waterfall.
2. **Child Health & CHDR (`/portal/children/$id`):**
   - Frontend calls `GET /api/v1/children/{fhirChildId}/overview`.
   - BFF joins **FHIR `Immunization`** records with **MongoDB CHDR** (`visits`, `feeding`, `assessments`, `supplements`) + **WHO z-scores**.
   - Parent submits a developmental checklist (`POST /api/v1/children/{id}/chdr/assessments`) → saved in MongoDB with append-only `history[]` → published to Kafka (`ops.chdr.submitted`).

---

### Flow 3: Midwife / PHM Workflow (`/midwife`)
**Goal:** Track assigned mothers, follow up on missed visits, record field observations, and act on urgent alerts.

1. **Worklist Load (`/midwife`):**
   - Frontend calls `GET /api/v1/patients/summaries?midwifeId=...`.
   - **Care Ops (MongoDB)** returns the fast `patient_summaries` projection (risk badge, latest BP/weight, open alerts, missed visits) in a single query.
2. **Field Visit / Recording Weight & BP:**
   - Midwife submits weight (`64.1 kg`) and BP (`148/96 mmHg`).
   - **Go Clinical Service** writes `Observation` to **WSO2 FHIR** → outbox publishes `clinical.observations.recorded` to **Kafka**.
   - **WSO2 Siddhi** detects `systolic >= 140` or sudden weight jump within milliseconds → publishes `incidents.critical` to **Kafka**.
   - **Care Ops** saves the `Alert` in MongoDB, and **Go BFF** pushes an **SSE notification** straight to the Midwife & Clinician UI.
   - **Python ML Service** consumes the weight observation, predicts gestational weight trajectory, and publishes `ml.predictions.weight`.

---

### Flow 4: Clinician / Doctor / Nurse Workflow (`/clinical/*`)
**Goal:** Register mothers/pregnancies, review full clinical profiles, record ultrasounds/deliveries/postpartum care, manage alerts, and export FHIR data.

1. **Register New Mother (Zero-Orphan Saga):**
   - Clinician submits registration (`/clinical/patients`).
   - **Go Clinical Service** creates `Patient` in **WSO2 FHIR** → gets `fhirPatientId` → publishes `clinical.patient.upserted` via Outbox.
   - **Care Ops (MongoDB)** creates `patient_summaries` document; **Spring Boot Auth** links/creates portal account if requested.
   - If FHIR creation fails, nothing is written to MongoDB or Auth.
2. **Clinical Profile & ML Risk View (`/clinical/patients/$id`):**
   - **Go BFF** merges live FHIR resources (`Patient`, `Condition`, `Observation`) with MongoDB (`alerts`, `appointments`, `ml_predictions`) by `fhirPatientId`.
3. **Ultrasound, Delivery & Postpartum (`/clinical/pregnancies/$id/*`):**
   - Writes `DiagnosticReport` / `Observation` / `Encounter` to **WSO2 FHIR** via Go Clinical Service → emits Kafka events to update pregnancy status (`ACTIVE` → `DELIVERED`) and create linked Child `Patient` in FHIR.
4. **Alerts & Triage (`/clinical/alerts`):**
   - Displays Siddhi-generated critical incidents from MongoDB.
   - Clinician clicks **Acknowledge** (`PATCH /api/v1/alerts/{id}/ack`) → updates MongoDB + emits `audit.events` to Kafka.
5. **FHIR Export (`/api/v1/fhir/Patient/{id}`):**
   - Proxied directly to **WSO2 FHIR Server** (`$everything` or `Patient/{id}`) by Go Clinical Service.

---

### Flow 5: Admin Workflow (`/admin/*`)
**Goal:** Manage users/roles/clinics, monitor service health, and inspect audit logs.

1. **System Health (`/admin`):**
   - **Go BFF** aggregates `/healthz` from Auth, Clinical, WSO2 FHIR (`/fhir/r4/metadata`), Care Ops (MongoDB), ML Service, Siddhi, and Kafka consumer lag.
2. **User & Role Management (`/admin/users`):**
   - Calls **Spring Boot Auth Service** (`GET/POST/PATCH /api/v1/admin/users`) to create clinicians/midwives or suspend accounts.
   - Auth emits `audit.events` + `user.status.changed` to Kafka.
3. **Audit Logs (`/admin/audit-logs`):**
   - Reads immutable records from **MongoDB `audit_logs`** populated by **Care Ops Service** from Kafka (`audit.events`).

---

## 5. Kafka Topics & Event Contracts

All events use `fhirPatientId` as the Kafka partition key to guarantee per-patient ordering.

| Topic | Producer | Consumers | Key Payload Fields |
|---|---|---|---|
| `clinical.patient.upserted` | Go Clinical | Care Ops, Auth | `eventId`, `fhirPatientId`, `opd`, `name`, `clinic`, `midwife`, `risk` |
| `clinical.observations.recorded` | Go Clinical | Siddhi, ML, Care Ops | `eventId`, `fhirPatientId`, `fhirPregnancyId`, `loinc`, `value`, `unit`, `recordedAt` |
| `ops.chdr.submitted` | Care Ops | Siddhi, Care Ops (Audit) | `eventId`, `fhirChildId`, `collection`, `recordId`, `riskFlags` |
| `incidents.critical` | WSO2 Siddhi | Care Ops, BFF (SSE) | `eventId`, `fhirPatientId`, `severity`, `ruleName`, `title`, `detail` |
| `ml.predictions.weight` | Python ML | Care Ops, Siddhi | `eventId`, `fhirPatientId`, `predictedWeightKg`, `riskLevel`, `confidence` |
| `audit.events` | All Services | Care Ops (Audit) | `eventId`, `actorId`, `role`, `action`, `resource`, `outcome`, `timestamp` |

---

## 6. Phased Implementation Roadmap

### Phase 1 — Infrastructure & Shared Contracts
- Expand `docker-compose.yml` with `mongodb` and `kafka` (KRaft), plus `auth_db` in Postgres.
- Define Kafka JSON schemas in `contracts/kafka/`.

### Phase 2 — Auth & Core Clinical Services
- Build **Spring Boot Auth Service** (`auth_db`, JWT/JWKS, `/auth/login`, `/auth/refresh`, `/admin/users`).
- Build **Go Clinical Service** with WSO2 FHIR R4 client, Outbox table, and Kafka publisher.
- Build **Go API Gateway / BFF** with JWT middleware and `/healthz` aggregation.

### Phase 3 — Care Ops (Mongoose) & Audit Consumer
- Build **Node.js + Mongoose Care Ops Service** (`PatientSummary`, `Appointment`, `ChdrRecord`, `Alert`, `AuditLog`).

### Phase 4 — Real-Time Intelligence (Siddhi CEP + Python ML)
- Deploy **WSO2 Siddhi** `.siddhi` apps consuming `clinical.observations.recorded` & `ops.chdr.submitted` → emitting `incidents.critical`.
- Deploy **Python FastAPI ML Service** for maternal gestational weight & child WHO growth predictions (`POST /predict/weight` + Kafka consumer).

### Phase 5 — Frontend Cutover
- Add `AuthProvider` + TanStack Router role guards (`beforeLoad`).
- Replace `src/lib/demo/fixtures.ts` and `localStorage` (`src/lib/chdr/store.ts`) module-by-module with typed TanStack Query hooks + SSE alert stream.
