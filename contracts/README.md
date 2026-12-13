# Shared Contracts

Store versioned interface descriptions here: OpenAPI under `openapi/`, event schemas under `events/`, and FHIR profiles/extensions/mappings under `fhir/`. Contract owners review compatibility before changing published versions.

Do not place service implementations, shared persistence models, or authoritative clinical data here. The maternal Patient mapping and v1 API are proposed in `fhir/maternal-patient-mapping.md` and `openapi/maternal-clinical-v1.yaml`; review them with the F02, F03, and F12 owners before implementation.
