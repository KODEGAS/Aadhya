# Adhya frontend ↔ Go API integration

Status: frontend runs on deterministic synthetic fixtures (`src/lib/demo/fixtures.ts`). No call reaches a backend; every screen shows a "Demo mode" badge.

## Documented baseline endpoints (from brief — not yet verified against handlers)
| Method | Path | Frontend use |
|---|---|---|
| GET | /healthz | Admin API status |
| POST | /api/v1/patients/mothers | Patient registration |
| GET | /api/v1/patients/mothers/{id} | Clinical patient profile |
| POST | /api/v1/patients/mothers/{id}/pregnancies | Pregnancy registration |
| POST | /api/v1/pregnancies/{id}/observations | Record observation |
| POST | /api/v1/pregnancies/{id}/delivery | Delivery record |
| GET | /api/v1/fhir/Patient/{id} | FHIR export |
| GET | /api/v1/events | Audit/event feed |

## Missing backend capabilities required by the UI
- Authentication & sessions (login, roles claim, refresh) — none exists.
- Patient search/list with pagination and risk filter.
- Appointments CRUD, medications & collection status.
- Children, vaccinations, growth measurements.
- Alerts (list, acknowledge), notifications.
- Users/roles/clinics administration; queryable audit log.

## Next steps
1. Inspect github.com/KODEGAS/Aadhya handlers to confirm request/response shapes.
2. Add a typed API client with configurable base URL and swap fixtures for TanStack Query calls per module.
