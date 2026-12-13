# Adhya demo API

This Spring Boot application hosts the maternal clinical, care operations, and event-processing modules for the synthetic demo. IAM runs as a separate process. The Next.js gateway is the browser entry point.

Clinical projections and FHIR commands use the clinical database. Care operations and event projections use the operations database. WSO2 FHIR is the clinical resource store. Refer to the [demo run guide](../../docs/development/integrated-demo.md) for configuration and local startup.
