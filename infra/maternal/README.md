# Maternal service operational database

The maternal service stores only operational registration metadata here: annual OPD sequence values, hashed idempotency keys, request digests, FHIR Patient logical IDs, command status, and audit events. Patient demographics stay in WSO2 FHIR Server.

Start the local database from the repository root with `make maternal-db-up`. The PostgreSQL port is bound to `127.0.0.1:5433`. The database volume persists across `make maternal-db-down`; remove it explicitly only when you intend to delete local data.
