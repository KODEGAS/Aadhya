# Infrastructure

Keep local orchestration, gateway configuration, FHIR server configuration, and deployment manifests in separate subdirectories. Infrastructure configuration must reference externalized secrets and must not contain credentials or real patient data.

The [companion infrastructure preview](../docs/architecture/companion/README.md#optional-infrastructure-preview) is available in `local/companion.compose.yml`.

Use the [local workspace guide](../docs/development/local-workspace.md) and `local/start-workspace.ps1` to run the authenticated system.
