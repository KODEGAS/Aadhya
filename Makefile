.PHONY: help validate lint-md test build run stop logs ps compose-config db-up db-down db-logs db-ps db-shell fhir-up fhir-down

help:
	@echo "Local microservice stack:"
	@echo "  make run             - Build and start the Compose stack"
	@echo "  make build           - Build all default Compose images"
	@echo "  make stop            - Stop containers and preserve local volumes"
	@echo "  make logs            - Follow Compose logs"
	@echo "  make ps              - Show Compose service status"
	@echo "  make compose-config  - Validate Compose configuration"
	@echo "  make test            - Run web and Spring Boot tests"
	@echo "  make run-advisory    - Start the stack including optional growth analysis"
	@echo ""
	@echo "Database and FHIR:"
	@echo "  make db-up           - Start the service PostgreSQL container"
	@echo "  make db-down         - Stop the service PostgreSQL container"
	@echo "  make db-logs         - Follow PostgreSQL logs"
	@echo "  make db-ps           - Show PostgreSQL status"
	@echo "  make db-shell        - Open psql in the PostgreSQL container"
	@echo "  make fhir-up         - Start the private FHIR server and database"
	@echo "  make fhir-down       - Stop the FHIR server and database"

validate: lint-md test
	@test -f AGENTS.md
	@test -f docs/architecture/ARCHITECTURE.md
	@test -f docs/development/git-workflow.md
	@test -f docs/development/development-guide.md
	@test -f docs/development/coding-standards.md
	@test -f docs/development/environment-strategy.md
	@test -f docs/architecture/ADR/README.md
	@echo "Repository and test checks passed."

lint-md:
	@if command -v npx >/dev/null 2>&1; then \
		npx --yes markdownlint-cli2 "**/*.md"; \
	else \
		echo "npx not found, skipping local markdownlint (CI will validate)."; \
	fi

test:
	cd apps/web && npm test
	@set -e; for service in iam demo-api maternal-clinical care-ops event-processor; do \
		mvn -B -f apps/$$service/pom.xml test; \
	done

build:
	docker compose build

run:
	docker compose up -d --build

run-advisory:
	docker compose --profile advisory up -d --build

stop:
	docker compose down

logs:
	docker compose logs -f --tail=100

ps:
	docker compose ps

compose-config:
	docker compose config --quiet

db-up:
	docker compose up -d postgres

db-down:
	docker compose stop postgres

db-logs:
	docker compose logs -f postgres

db-ps:
	docker compose ps postgres

db-shell:
	docker compose exec postgres psql -U postgres -d postgres

fhir-up:
	docker compose up -d fhir-postgres fhir-server fhir-health

fhir-down:
	docker compose stop fhir-health fhir-server fhir-postgres
