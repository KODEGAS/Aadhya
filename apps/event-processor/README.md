# Event Processor

Spring Boot Kafka consumer boundary for documented, versioned events and derived
alerts or workflow triggers. Consumers must be idempotent and define retry,
dead-letter, replay, and failure behavior.

This first slice provides an independently buildable service and a liveness endpoint.
Clinical rules and consumers are introduced only after the event schemas and approved
threshold sources are finalized. Until then, `apps/demo-api` remains the authoritative
event implementation for the integrated workspace.

## Run

```sh
mvn -f apps/event-processor/pom.xml spring-boot:run
```

The default port is `8084`. Configure `ADHYA_EVENT_PROCESSOR_PORT` and
`ADHYA_KAFKA` through the environment.

## Boundary

- Consumes versioned Kafka events with idempotent handlers.
- Produces derived incidents with source references.
- Owns consumer offsets/rule state if persistence is required.
- Does not write clinical facts or diagnose, prescribe, or autonomously treat.
