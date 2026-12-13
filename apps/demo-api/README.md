# Adhya clinical and care operations API

This Spring Boot application hosts maternal clinical, care operations, and event-processing modules. IAM runs as a separate process. The Next.js gateway is the authenticated browser entry point.

Clinical projections and FHIR commands use the clinical database. Care operations and event projections use the operations database. WSO2 FHIR is the clinical resource store. Refer to the [local workspace guide](../../docs/development/local-workspace.md) for configuration and startup.
