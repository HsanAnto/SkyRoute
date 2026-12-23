# Build Instructions - phase 1 (U1 to U4)

Scope of this run: the phase 1 review, a single Build and Test pass over the four Units built so far (`u1-walking-skeleton`, `u2-search-service`, `u3-provider-ignav`, `u4-search-ui`), on `main` at `4745e94`. Units 5 to 12 are not built yet; the full Build and Test runs again after all of them.

Inputs: `code-generation-plan.md`, `unit-test-instructions.md` and `code-summary.md` of each built Unit, under `construction/<unit>/code-generation/`.

## Prerequisites

| Tool | Version used | Notes |
| --- | --- | --- |
| JDK | Temurin 25 | Each service has its own Maven Wrapper |
| Node.js | 26 | `frontend/package-lock.json` pins every package |
| Docker | Docker Desktop | About 5 GB of memory for containers (limits sum to 4,864 MB). Testcontainers also needs it |
| Browsers | Chromium and Firefox of Playwright | Once: `npm --prefix frontend exec -- playwright install chromium firefox` |
| Bash | Git Bash on Windows | `scripts/*.sh` |

No environment variable and no provider key is needed: real Ignav calls are off by default and the WireMock stand-in answers. `infra/docker-compose/README.md` lists the optional settings. `IGNAV_API_KEY` belongs only in `infra/docker-compose/.env`, which Git ignores.

## Build commands

Run from the repository root.

1. Backend (format check, compile, all tests, JaCoCo floors). The first two can run at the same time; `search-service` starts Redis containers and is better run alone:
   - `services/api-gateway/mvnw -f services/api-gateway/pom.xml spotless:check verify`
   - `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml spotless:check verify`
   - `services/search-service/mvnw -f services/search-service/pom.xml spotless:check verify`
2. Frontend:
   - `npm --prefix frontend ci`
   - `npm --prefix frontend run lint`
   - `npm --prefix frontend run format:check`
   - `npm --prefix frontend run test:coverage`
   - `npm --prefix frontend run build`
   - `node frontend/scripts/check-index.mjs`
3. Images and the local stack: `bash scripts/verify.sh` (see `integration-test-instructions.md`).

## Build verification

- Each Maven build ends with exit code 0 and `All coverage checks have been met.`
- The frontend build writes `frontend/dist/skyroute-frontend/` and fails when the start files pass 1 MB.
- `docker images` lists the four `skyroute/<name>:local` images.

There is no infrastructure as code to check yet; Terraform arrives in phase 5.

## Troubleshooting

| Symptom | Cause | Fix |
| --- | --- | --- |
| Port 8080, 4200 or 5432 already in use | Another program on the host | Stop it, or set `GATEWAY_PORT` / `POSTGRES_PORT` |
| "Airport suggestions unavailable" in the browser | A page opened on an address the gateway does not accept. `127.0.0.1:4200` now goes to `localhost:4200` by itself | Open `http://localhost:4200` |
| `verify.sh`, `measure-search.sh` or the browser tests stop at once | Real Ignav calls are on, or the mode cannot be read | "Turn them off" in `providers/provider-ignav/README.md` |
| Ignav shows as skipped although nothing real was called | Failed simulated calls count towards 30 failed calls a day, by design | Wait for the next UTC day, or see "See or set a counter" in `services/search-service/README.md` |
| `Failed to export spans` in Maven output | Tests point the exporter at an unused port on purpose | None needed |
