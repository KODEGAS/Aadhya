# Local Docker Compose run guide

The root `compose.yaml` builds and runs the local Adhya workspace. It uses synthetic data only. The Compose topology is a local integration setup for the active service extraction; it does not by itself change the accepted architecture baseline or make these services production-ready.

## Prerequisites

- Docker Engine with Docker Compose v2 (Docker Desktop on macOS/Windows)
- At least 8 GB of memory available to Docker is recommended
- `make` is optional

## Configure credentials

From the repository root:

```bash
cp .env.example .env
```

Replace every `replace-with-...` value in `.env` with a unique random value. Use URL-safe secrets; for example, `openssl rand -hex 32` generates a 64-character hexadecimal value. Keep `.env` private and never commit it. The bootstrap email and password create the initial local administrator account.

## Start the complete workspace

```bash
docker compose up --build -d
docker compose ps
```

Or use `make run` to build and start the same stack. Open `http://localhost:3000/login` (or the configured `WEB_PORT`) and sign in with `ADHYA_BOOTSTRAP_EMAIL` and `ADHYA_BOOTSTRAP_PASSWORD` from `.env`.

The default stack includes:

| Service | Purpose |
|---|---|
| `web` | Next.js app and same-origin API gateway; the only published default port |
| `iam` | Identity and access management |
| `maternal-clinical` | Maternal clinical API and FHIR adapter |
| `care-ops` | Care-operations workflows |
| `event-processor` | Event processing |
| `postgres` | Separate application databases and roles, initialized on first start |
| `fhir-postgres`, `fhir-server` | Private FHIR R4 persistence and server |
| `kafka` | Private event broker |

Backend, database, broker, and FHIR ports are private to the Compose networks. Only the web app is published on loopback. The gateway sends each route to IAM, maternal clinical, or care operations. Clinical and derived incident events use the Kafka topic `adhya.workspace.clinical.v1`. An existing PostgreSQL volume created before this change still contains the unused `adhya_demo_clinical` and `adhya_demo_ops` databases; `docker compose down -v` recreates the volume without them. Do not copy `record_projection` into a service database.

### Verify the extracted workspace

Run `node apps/web/scripts/check-extracted-workspace.mjs` against a disposable
local stack. Set `ADHYA_TEST_WEB_URL`, `ADHYA_TEST_ADMIN_EMAIL`, and
`ADHYA_TEST_ADMIN_PASSWORD_FILE`. The script creates synthetic clinics,
accounts and records, and updates its private password file on the test
administrator's first sign-in.

Maternal Clinical reads `ADHYA_CHDR_SCHEDULE_FILE` when a schedule is supplied.
For Compose, mount the policy read-only in the maternal-clinical service and
point that service's environment variable at the mounted path. The versioned
fixture in `apps/web/scripts/fixtures/member-3-schedule.json` is only for the
synthetic check. Without a configured policy, vaccination forecasts and
schedule-based reminders stay empty. Appointment and recorded follow-up
reminders remain available.

Growth analysis is an optional advisory component and is not included in the default workspace:

```bash
docker compose --profile advisory up --build -d
```

## Use CI-published GHCR images

Pull requests build all service images without publishing them. Pushes to branches publish branch and `sha-...` tags; the default branch also publishes `latest`, and `v*` tags publish version tags. Images target both `linux/amd64` and `linux/arm64`. GHCR packages are private by default.

After authenticating to GHCR with an account that can read the packages, select a published tag and start without rebuilding:

```bash
docker login ghcr.io
ADHYA_IMAGE_TAG=latest docker compose pull
ADHYA_IMAGE_TAG=latest docker compose up -d --no-build
```

The local default remains `ADHYA_IMAGE_TAG=local`, which builds from the checked-out source with `docker compose up --build -d`.

## Useful commands

```bash
docker compose logs -f --tail=100  # Follow service logs
docker compose ps                  # Check service health
docker compose down                # Stop containers; preserve volumes
docker compose down -v             # Remove containers and local data volumes
```

Equivalent Make targets are listed by `make help`. Use `make compose-config` to validate the Compose file after `.env` is configured.

## Reset local data

The first PostgreSQL container start creates separate service databases and roles. Initialization scripts only run when the data volume is empty. To reinitialize this local synthetic environment, stop the stack and remove its volumes:

```bash
docker compose down -v
docker compose up --build -d
```

This permanently removes the local Compose database and Kafka data. Do not use `-v` if you need to preserve local records.

## Troubleshooting

- **Missing Compose variables:** Ensure `.env` exists and all required password/key values are set. Keep the `.env.example` template as placeholders.
- **Port 3000 is already in use:** Set `WEB_PORT` in `.env` to an available local port, then restart the stack.
- **Services are still starting:** Run `docker compose ps` and `docker compose logs <service>`; dependent APIs wait for healthy PostgreSQL, Kafka, FHIR, and IAM services.
- **Database credentials or schema changed:** Existing volumes retain their initialized roles and databases. Recreate volumes only if it is safe to discard local data.
- **Container build fails:** Review the build output for the failing application. Java services use JDK/JRE 21 in their images; the web image uses Node.js 22.

All local records must be synthetic. This stack is for development and integration testing, not production deployment or real patient data.
