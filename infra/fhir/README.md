# Local WSO2 FHIR Server

This profile runs WSO2 FHIR Server **v2.2.0** with its own PostgreSQL database. The server is the canonical FHIR R4 store; it replaces the previous HAPI FHIR JPA plus WSO2 Micro Integrator preview. The HAPI FHIR library may still be used by Java services as a FHIR client.

## Start

From the repository root:

```sh
cp .env.example .env
# Set FHIR_DB_PASSWORD in .env to a local URL-safe password.
make fhir-up
```

The FHIR REST base is `http://localhost:9090/fhir/r4`; readiness is at `http://localhost:9090/health/ready`. The host port is bound to loopback. PostgreSQL is reachable only inside the Compose network and its data is stored in the `fhir_postgres_data` volume.

Check the server's advertised features before relying on a resource, search parameter, profile, or interaction:

```sh
curl -fsS http://localhost:9090/fhir/r4/metadata
```

The first-start schema creation setting is for local development only. Production deployments must provision the schema and runtime database role separately, store credentials in a secret manager, and place the FHIR server behind an authenticated, authorized TLS gateway or ingress. Never expose the FHIR server directly to a browser or public network.

## Stop and remove local data

```sh
make fhir-down
```

To delete the local FHIR database volume as well, run `docker compose --env-file .env -f infra/fhir/compose.yaml down --volumes`. This permanently removes local FHIR data.
