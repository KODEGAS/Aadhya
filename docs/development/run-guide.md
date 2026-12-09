# Execution & Run Guide for Aadhya (Docker Compose)

This guide provides instructions for setting up, running, testing, and validating the Aadhya platform locally using **Docker Compose** profiles.

---

## 1. Prerequisites

Ensure the following tools are installed on your workstation:

| Tool | Minimum Version | Purpose |
|---|---|---|
| **Git** | 2.38+ | Source control |
| **Docker Engine & Docker Compose** | 24.0+ (Compose v2) | Container runtime and local service orchestration |
| **Make** | 3.81+ | Automated command execution via Makefile |
| **Java** | 21 | Maternal clinical service runtime |
| **Maven** | 3.9+ | Build and run the maternal clinical service |

---

## 2. Developer Identity & Git Setup

Before committing or pushing to the repository, ensure your Git configuration complies with the project's identity and signing requirements:

```bash
# Configure local repository identity with your email and username
git config user.name "your-username"
git config user.email "your-email@example.com"

# Verify configuration
git config user.name
git config user.email
```

> [!IMPORTANT]
> **Commit Sign-Off Required:**
> All git commits must be signed off with `-s` (`--signoff`).
> Every commit message will include:
> `Signed-off-by: your-username <your-email>`

---

## 3. Environment Configuration

The repository uses placeholder configuration templates. Real credentials must never be committed.

```bash
# Copy example environment configuration
cp .env.example .env

# Review local variables if needed
cat .env
```

Ensure `.env` remains uncommitted (verified by `.gitignore` and CI checks).

---

## 4. Platform Services & Docker Compose Profiles

The compose stack establishes the **F01 Foundation Baseline** and provides modular profile blueprints for downstream feature milestones.

### 4.1 Feature Scope Alignment

To prevent F01 from absorbing responsibilities belonging to later deliverables, understand the boundaries:

* **F01 Foundation Baseline (Default / Active Scope):**
  * PostgreSQL Clinical Database (`adhya-postgres` storing the `adhya` application database).
  * This is the only service started by default when invoking `docker compose up -d` without a profile.
* **F12 Interoperability Layer (local profile in `infra/fhir/compose.yaml`):**
  * WSO2 FHIR Server v2.2.0 (`fhir-server`) persists FHIR R4 resources to its **dedicated PostgreSQL database** (`adhya_fhir`).
  * The server binds to loopback for local development; its PostgreSQL service has no host port.
  * WSO2 Micro Integrator is not part of the initial persistence path. HAPI FHIR may be used as a client library by Java services.
  * *Formal profile validation and production gateway configuration belong to F12.*
* **F13 Event Processing & Alerts (Preview Profile `siddhi`):**
  * Siddhi Stream Processor (`adhya-siddhi`) for in-memory CEP rule prototyping.
  * *Broker integration, persistent event streaming, and validated alert handlers belong to F13.*
* **Maternal Clinical Service (F03/F12):**
  * Spring Boot service at `apps/maternal-clinical` calls WSO2 FHIR Server for Patient resources.
  * Its operational database is separate from FHIR and stores only OPD sequence, idempotency, command, and audit metadata.
  * JWT issuer, audience, roles, and clinic scope must match the approved IAM contract before running the service.
* **F14 API Gateway & IAM (Preview Profile `wso2`):**
  * WSO2 API Manager (`adhya-wso2-apim`) & WSO2 Identity Server (`adhya-wso2-is`).
  * In this local preview, WSO2 services run in evaluation mode using self-contained embedded storage.
  * *Shared clustered PostgreSQL userstores, OAuth2 policy enforcement, and gateway routing belong to F14.*
* **F17 Platform Ingress & Deployment (Preview Profile `openchoreo`):**
  * OpenChoreo / Choreo Connect Router (`adhya-openchoreo-router`) stateless Envoy gateway.
  * *Kubernetes deployment manifests, routing ingress, and platform observability belong to F17.*

### 4.2 Service Inventory

| Service | Container | Image Version | Ports | Feature Mapping | Profile |
|---|---|---|---|---|---|
| **PostgreSQL (Clinical DB)** | `adhya-postgres` | `postgres:16-alpine` | `5432` | **F01 Foundation Baseline** | *(default)* |
| **Siddhi Stream Processor** | `adhya-siddhi` | `siddhiio/siddhi-runner-alpine:5.1.2` | `8006, 9091` | F13 Event Processing | `siddhi` |
| **WSO2 API Manager** | `adhya-wso2-apim` | `wso2/wso2am:4.3.0` | `9443, 8243, 8280` | F14 API Gateway | `wso2` |
| **WSO2 Identity Server** | `adhya-wso2-is` | `wso2/wso2is:7.0.0` | `9444` | F14 IAM & RBAC | `wso2` |
| **WSO2 FHIR Server** | `fhir-server` | `ghcr.io/wso2/fhir-server:v2.2.0` | `127.0.0.1:9090` | F12 Interoperability | `infra/fhir/compose.yaml` |
| **FHIR PostgreSQL** | `postgres` | `postgres:16-alpine` | private Compose network | F12 Interoperability | `infra/fhir/compose.yaml` |
| **Maternal PostgreSQL** | `postgres` | `postgres:16-alpine` | `127.0.0.1:5433` | F03 operational metadata | `infra/maternal/compose.yaml` |
| **OpenChoreo Router** | `adhya-openchoreo-router` | `wso2/choreo-connect-router:1.2.0` | `9095` | F17 Platform Routing | `openchoreo` |

### 4.3 Database Persistence Separation

The FHIR store and maternal service database have separate ownership and migrations. WSO2 FHIR Server uses the dedicated `adhya_fhir` database in its own Compose profile and volume. The maternal database stores only OPD sequence state, hashed idempotency keys, request digests, FHIR logical IDs, command state, and audit records. Patient demographics stay in FHIR. Local connection values are read from `.env`; do not commit real credentials.

---

## 5. Running Services via Makefile

```bash
# View all available Makefile commands with feature alignments
make help
```

### Core Database (F01 Foundation Baseline)
```bash
make db-up       # Start Postgres adhya database (background)
make db-ps       # Check health status
make db-logs     # Follow logs
make db-shell    # Interactive psql shell for adhya clinical DB
make db-down     # Stop Postgres
```

### Starting Feature Preview Profiles
```bash
# 1. Siddhi Stream Processing (F13 Preview - CEP & Rule Evaluation)
make siddhi-up
make siddhi-down

# 2. WSO2 API Manager + Identity Server (F14 Preview - Gateway & IAM with embedded storage)
make wso2-up
make wso2-down

# 3. WSO2 FHIR Server (F12 Preview - dedicated adhya_fhir PostgreSQL)
make fhir-up
curl -fsS http://localhost:9090/health/ready
curl -fsS http://localhost:9090/fhir/r4/metadata
make fhir-down

# 4. Maternal operational metadata database
make maternal-db-up
make maternal-db-down

# 5. OpenChoreo (F17 Preview - Choreo Connect Router)
make openchoreo-up
make openchoreo-down

# 6. Full Platform Preview (All services)
make platform-up
make platform-down
### Maternal Clinical Service

The first maternal Patient slice requires WSO2 FHIR Server, its dedicated database, the maternal operational database, provisioned FHIR Organization resources, and an approved IAM JWT issuer/claims contract. PR #50 does not yet provide JWT issuance, so the service cannot be exercised end to end until the IAM owner completes that work.

```bash
make fhir-up
make maternal-db-up
# Export configured values from .env in the current shell.
set -a; . ./.env; set +a
make maternal-compile
make maternal-run
```

The API listens on port 8081. Keep it on a private development network and use synthetic data only.

---

## 6. Validation, Linters & Quality Gates

Run the local quality checks before opening a pull request:

```bash
# 1. Validate repository structure, prohibited files & markdown linting
make validate

# 2. Validate Docker Compose service definitions
make compose-config
```

---

## 7. Troubleshooting

* **Port conflicts:**
  Adjust any conflicting port in `.env` (e.g. `FHIR_SERVER_PORT=8081`, `MATERNAL_DB_PORT=5434`).
* **FHIR database initialization:**
  Confirm `FHIR_DB_PASSWORD` is set in `.env`, then inspect the profile with `docker compose --env-file .env -f infra/fhir/compose.yaml logs -f`. The local server creates its schema on first start; this setting is for development only.
* **WSO2 evaluation storage:**
  WSO2 APIM and IS in this preview environment use embedded storage. Do not persist production credentials or state; formal shared external database schemas are provisioned under F14.
* **Memory considerations:**
  WSO2 APIM and IS require at least 2GB RAM allocated to Docker. When developing features focused strictly on the core clinical database or services, use `make db-up` to conserve memory.
