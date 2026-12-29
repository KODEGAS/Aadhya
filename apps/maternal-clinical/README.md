# Maternal Clinical Service

Spring Boot service boundary for maternal clinical workflows and the approved FHIR
adapter. Clinical facts represented by FHIR resources remain canonical in WSO2 FHIR;
local journal and projection data must be documented, rebuildable, and keyed by FHIR
logical IDs.

The service includes maternal and pregnancy workflows, clinical observations, and
delivery/child-linking routes. Clinical facts remain canonical in FHIR; the local
command journal, identifier index, and outbox contain operational metadata rather than
a second editable copy of clinical records.

## Run

```sh
mvn -f apps/maternal-clinical/pom.xml spring-boot:run
```

The default port is `8082`. Configure `ADHYA_CLINICAL_PORT` and `ADHYA_FHIR_URL`
through the environment. Do not place credentials or real healthcare data in local
configuration or fixtures.

## Boundary

- Owns maternal, pregnancy, delivery, and child-linking clinical commands.
- Writes canonical clinical facts through the FHIR adapter.
- Publishes versioned events through a transactional outbox.
- Enforces patient, clinic, role, and mother-child authorization server-side.
- Does not own IAM tables or care-operations workflow state.

### Pregnancy creation

- `POST /api/v1/patients/mothers/{id}/pregnancies` requires `lmp`, `gravida`, and `para`. LMP must be a valid ISO date and cannot be in the future. `para` cannot be greater than `gravida`.
- `edd` is optional. When omitted, it is calculated as LMP plus 280 days. A supplied EDD cannot be before LMP.
- `riskFactors` is an optional list of at most 10 short text values (100 characters or fewer). Each value maps to a FHIR `Condition` resource linked from the pregnancy `EpisodeOfCare.diagnosis`.
- Gestational age and trimester are calculated when the pregnancy is read. Gestational age is based on elapsed days from LMP: trimester 1 ends at 13 weeks 6 days, trimester 2 ends at 27 weeks 6 days, and trimester 3 follows. They are not stored as clinical facts.
- Pregnancy reads and writes remain restricted to providers or admins from the mother's clinic. Wrong-clinic access returns 403.
The maternal clinical service calls WSO2 FHIR Server as the canonical FHIR R4 store and enforces clinic and patient scope in its API handlers.

### Pregnancy observations

- `POST /api/v1/pregnancies/{id}/observations` requires a LOINC `code`, numeric `value`, allowed UCUM `unit`, and ISO `date`. `display` and boolean `abnormal` are optional. Codes must use the `digits-checkDigit` form (for example `8480-6`); dates cannot be in the future.
- Accepted units are `mm[Hg]`, `Cel`, `kg`, `g`, `cm`, `[degF]`, `/min`, `%`, `g/dL`, `mg/dL`, and `mmol/L`.
- For compatibility, requests may use `loinc` in place of `code` and `type` in place of `display`. Responses include both the new fields and those legacy aliases. A LOINC code is still required.
- A clinical provider assigned to the mother's clinic may create an observation. Each reading is written with a finished ambulatory Encounter linked to `EpisodeOfCare/pregnancy-{id}`; the Encounter and Observation are sent in one FHIR transaction. Observations reference the mother Patient and the Encounter, not the pregnancy directly.
- The signed-in IAM user is recorded as a Reference identifier, not as a FHIR Patient or Practitioner ID. The event outbox carries record identifiers and clinic metadata, not the clinical reading.
- `GET /api/v1/pregnancies/{id}/observations` preserves the existing JSON array response. It accepts `page` (default `0`), `size` (default `20`, maximum `50`), and optional LOINC `code`. The service reads each returned clinical record from FHIR; PostgreSQL keeps only identifiers and lookup metadata. Mothers may read their own records, and providers/midwives may read records for their clinic.

### Pregnancy ultrasounds

- `POST /api/v1/pregnancies/{id}/ultrasounds` accepts `type` (`dating`, `anatomy`, `growth`, `doppler`, or `other`) and a required ISO `date` that cannot be in the future.
- Fetal heart rate `fhr` is an optional measurement from 50-250 bpm, estimated fetal weight `efw` is optional and from 50-6000 grams, and amniotic fluid index `afi` is optional and from 0-40 cm. `presentation` accepts `cephalic`, `breech`, `transverse`, or `oblique`; `placenta` accepts `anterior`, `posterior`, `fundal`, `lateral`, `low-lying`, or `previa`. `findings` is optional text limited to 2000 characters.
- At least one findings or measurement field is required. Clinical providers may create a report only for a pregnancy in their clinic.
- FHIR mapping uses one final `DiagnosticReport` with category diagnostic service section `US`, obstetric ultrasound text, optional conclusion, and references to measurement Observations. FHR, EFW, and AFI use UCUM quantities (`/min`, `g`, and `cm`); presentation and placenta use `valueString`. No uncertain LOINC coding is invented; measurement names are represented as text until verified codes are approved.
- A finished ambulatory Encounter links the report and all measurement Observations to `EpisodeOfCare/pregnancy-{id}`. The signed-in IAM user is represented by an identifier in Reference performer fields, not as a FHIR Patient or Practitioner ID.
- `GET /api/v1/pregnancies/{id}/ultrasounds` supports `page` (default `0`) and `size` (default `20`, maximum `50`) and preserves the existing JSON array shape. Mothers may read their own pregnancy reports; right-clinic providers and midwives may also read them. Wrong-clinic access returns 403.

- **Runtime:** Java 21, Spring Boot 3.
- **FHIR client:** HAPI FHIR R4 client calling the private WSO2 FHIR Server endpoint. HAPI is a client library here, not a server.
- **Ownership:** FHIR owns Patient demographics and clinical facts. The service database may own OPD sequence/idempotency metadata and an event outbox, but not a second editable patient record.
- **Security:** Validate IAM-issued JWTs and enforce role plus clinic scope in this service. The exact IAM claims must be agreed with the IAM owner before end-to-end integration.

See [the implementation plan](../../docs/architecture/maternal-clinical-implementation-plan.md) and [ADR-0002](../../docs/architecture/ADR/ADR-0002-wso2-fhir-server.md). The API is not production-ready until the IAM contract, Organization resources, and OPD identifier system are approved.
