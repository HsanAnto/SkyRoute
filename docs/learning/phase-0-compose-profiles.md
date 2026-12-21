# Phase 0 - Docker Compose profiles

## What it is

Docker Compose describes a set of containers, their network, ports, health checks and start order in one file. A *profile* is a label on a service: a service without a profile always starts, a service with a profile starts only when that profile is enabled (`--profile apps`, or `COMPOSE_PROFILES=apps,observability`).

## Why SkyRoute uses it

The whole platform runs on one laptop (team Deployment practice: local only in this intent). Profiles let the owner start only what a task needs:

| Profile | Services | Command |
| --- | --- | --- |
| none (core) | PostgreSQL, Redis, Keycloak, Mailpit | `docker compose up -d` |
| `apps` | WireMock Ignav stand-in, `api-gateway`, `search-service`, `provider-ignav`, `frontend` | `docker compose --profile apps up -d` |
| `observability` | OpenTelemetry Collector, Jaeger, Prometheus, Grafana | `docker compose --profile observability up -d` |

Every container has a memory limit; the sum (4,736 MB with every profile) must stay under 8,192 MB so the laptop keeps room for the IDE and the browser (NFR16.4).

## How it is implemented here

- `infra/docker-compose/docker-compose.yml` holds every service, one `skyroute` bridge network and host ports bound to `127.0.0.1` only.
- Images are pinned by version tag; repository-built images (three services and the frontend) are built from their own Dockerfiles.
- Health checks use each image's own tools (`pg_isready`, `redis-cli ping`, a plain HTTP probe on the Spring Boot health endpoint) and `depends_on: condition: service_healthy` orders the start: WireMock, then `provider-ignav`, then `search-service`, then `api-gateway`, then `frontend`.
- `restart: unless-stopped` restarts a crashed container; no state needs restoring in phase 0.
- `infra/docker-compose/.env.example` lists variable names with local defaults only. A real `.env` is git-ignored.

## How it is tested

- `scripts/verify.sh` reads `docker compose config`, checks that every service has a memory limit and that the sum is under 8,192 MB, starts `core` and times health against 180 s, then starts `apps` and `observability` and times health against 5 minutes, and names any container that is not healthy.
- `e2e.yml` runs the same script on every pull request to `main`.

## Spike

The spike checks, on a throwaway `spike/phase-0-compose-profiles` branch that is never merged:

1. A service with no profile starts with a bare `docker compose up -d`; a service under `apps` does not.
2. `depends_on: condition: service_healthy` across profiles: a service in `apps` may depend on a service with no profile, and `docker compose --profile apps up -d` waits for it.
3. `docker compose config` prints `mem_limit` in bytes, so `verify.sh` can sum the limits with `awk` and no YAML or JSON tool.
4. A plain HTTP probe written in bash (`/dev/tcp`) works as a health check in images that ship neither `curl` nor `wget` (the Java services, WireMock, Keycloak), and `wget` exists in the Jaeger, Prometheus and Grafana images.
5. LocalStack: the first skeleton run (2026-12-21) showed that `localstack/localstack:2026.12.0` exits with code 55 ("License activation failed") without `LOCALSTACK_AUTH_TOKEN`. LocalStack was therefore taken out of the phase 0 stack; it returns in phase 3 with a free account token read from the shell environment locally and a repository secret in CI. No older unmaintained image is pinned instead.

### Outcome (run 2026-12-21)

Run as a throwaway Compose project in a scratch folder inside the repository (deleted afterwards) rather than on a `spike/...` branch, because the phase 0 work was not yet committed. Docker Engine 29.10.2.

1. Holds. With one service without a profile and one under `apps`, a bare `docker compose up -d` started only the service without a profile.
2. Holds. From an empty project, `docker compose --profile apps up -d` created both services, waited for the service without a profile to report `Healthy`, then started the `apps` service.
3. Holds. `docker compose config` prints `mem_limit: "33554432"` for `32m`; `verify.sh` sums these with `awk` (4,736 MB for the phase 0 stack after LocalStack was removed).
4. Holds, with one correction. The Java service images and Keycloak ship `bash` but neither `curl` nor `wget`, and their `/dev/tcp` probes report `healthy`; Jaeger and Prometheus ship `wget` only, Grafana ships `curl` and `wget`. The WireMock image does ship `curl` and `wget`; its `/dev/tcp` probe works there too and was kept for consistency.
5. Confirmed as described above: LocalStack is out of phase 0.

A further finding from the skeleton runs: `docker compose ps --all` lists containers of every profile, including ones left in `created` state by an earlier failed run, so `verify.sh` now limits each health wait to `docker compose config --services` for the profiles it starts.
