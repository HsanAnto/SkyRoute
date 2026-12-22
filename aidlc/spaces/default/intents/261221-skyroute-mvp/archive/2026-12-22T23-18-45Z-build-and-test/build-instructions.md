# Build Instructions - phase 0 (u1-walking-skeleton)

Scope of this run: the phase 0 close, run as a single Build and Test pass over the one Unit built so far (`u1-walking-skeleton`). Units 2 to 12 are not built yet; the full Build and Test runs again after all per-unit stages.

## Prerequisites

| Tool | Version used | Notes |
| --- | --- | --- |
| JDK | Temurin 25 | Each service has its own Maven Wrapper (script-only, no wrapper jar) |
| Node.js | 26 | `frontend/package-lock.json` pins every package |
| Docker | Docker Desktop, engine 29.10 | About 5 GB of memory for containers (limits sum to 4,736 MB) |
| Bash | Git Bash on Windows | `scripts/*.sh` |

No environment variable is required for phase 0. Optional host ports: `GATEWAY_PORT` (default 8080) and `POSTGRES_PORT` (default 5432), in the shell or in `infra/docker-compose/.env` (see `infra/docker-compose/README.md`). No provider key is needed: `provider-ignav` talks only to its WireMock stand-in.

## Build commands

Run from the repository root.

1. Backend services (format check, compile, unit, integration, architecture and contract tests, JaCoCo floors):
   - `cd services/api-gateway && bash ./mvnw -B spotless:check verify`
   - `cd services/search-service && bash ./mvnw -B spotless:check verify`
   - `cd providers/provider-ignav && bash ./mvnw -B spotless:check verify`
2. Frontend:
   - `npm --prefix frontend ci`
   - `npm --prefix frontend run lint`
   - `npm --prefix frontend run format:check`
   - `npm --prefix frontend run test:coverage`
   - `npm --prefix frontend run build`
3. Images and the local stack: `bash scripts/verify.sh` builds the images, starts the core, `apps` and `observability` profiles and checks them (see `integration-test-instructions.md`).

## Build verification

- Each Maven build ends with `All coverage checks have been met.` and `BUILD SUCCESS`.
- The frontend build writes `frontend/dist/skyroute-frontend/browser/`.
- `docker images` lists `skyroute/api-gateway:local`, `skyroute/search-service:local`, `skyroute/provider-ignav:local` and `skyroute/frontend:local`.

## Troubleshooting

| Symptom | Cause | Fix |
| --- | --- | --- |
| Port 8080 or 5432 already in use | Another program on the host (for example an EDB PEM Apache or a local PostgreSQL service) | Stop it, or set `GATEWAY_PORT` / `POSTGRES_PORT` |
| A core container is reported unhealthy right after a profile change | Leftover `created` containers from another profile | `docker compose ... --profile apps --profile observability down`, then start again |
| `Failed to export spans` errors in Maven test output | Tests point the OTLP exporter at an unused port on purpose; export failures never fail a request | None needed; it is log noise only |
| LocalStack exits with code 55 | Current LocalStack releases need an auth token | LocalStack is not part of phase 0; it returns in phase 3 with `LOCALSTACK_AUTH_TOKEN` |
