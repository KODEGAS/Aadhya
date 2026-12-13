# Companion repository import

The web additions come from the [companion repository at commit 18630b9](https://github.com/Maleesha101/adhya-mother-child-companion/tree/18630b9624a76176def4bc9ea461647287358e54). The companion repo uses a standalone TanStack Start project. This monorepo hosts the imported pages in [apps/web](../../../apps/web/README.md) alongside the existing clinical and pregnancy workflows.

The [architecture plan](architecture-implementation-plan.md), [service notes](services), [API integration notes](api-integration.md), [roadmap](roadmap.md), and [Kafka event proposal](../../../contracts/events/kafka/README.md) describe work in the companion repository. Paths and service names in those documents refer to its proposed layout. Follow the [monorepo architecture](../ARCHITECTURE.md) and [repository structure](../repository-structure.md) for implementation here.

## Optional infrastructure preview

The [companion Compose file](../../../infra/local/companion.compose.yml) contains PostgreSQL, Adminer and WSO2 FHIR. It uses loopback ports 5433, 8082 and 9090 and gets its database password from `COMPANION_DB_PASSWORD`. Set that variable in your shell to a URL-safe password for the local preview, then use the following command from the repository root if you want to run the stack.

```sh
docker compose -f infra/local/companion.compose.yml -p adhya-companion up -d
```

The legacy Vite preview runs with `npm run dev:legacy` from `apps/web` and stores synthetic CHDR edits in the browser. The [integrated Next.js demo](../../development/integrated-demo.md) uses demo accounts, shared records, and live local services.
