# 08 - Infrastructure and deployment

## Local environment

Everything runs with Docker Compose (in `infra/docker-compose/`), split into profiles so the stack fits on a 16 GB machine:

```
docker compose up -d                                         # core: PostgreSQL, Redis, Keycloak, Mailpit
docker compose --profile apps up -d                          # plus the services and the frontend
docker compose --profile apps --profile observability up -d  # plus the Collector, Jaeger, Prometheus and Grafana
```

- Every image is pinned, every container has a memory limit (the sum stays under 8 GB; 6,336 MB since the first part of phase 2, 6,592 MB while a load test runs), and every published port is bound to `127.0.0.1`.
- Only the frontend (4200), the gateway (8080), PostgreSQL (5432) and the developer tools are published on the host. The gateway and PostgreSQL host ports are configurable with `GATEWAY_PORT` and `POSTGRES_PORT` (in the shell or in `infra/docker-compose/.env`), for machines where another program already uses them; inside the Compose network the services keep using `api-gateway:8080` and `postgres:5432`. The frontend's API address and the scripts follow `GATEWAY_PORT`.
- Each service has a Docker health check and starts only when the service it calls is healthy.
- Redis writes every change to the volume `redis-data` within a second, because the provider quota counters must survive a restart. It keeps at most 80 MB and, when full, removes only keys with an expiry (stored search results), never a counter. `docker compose down -v` deletes the volume and resets the counters.
- Prometheus keeps 90 days or 1 GB in the volume `prometheus-data`, because real searches are rare and their response times need weeks to add up. `docker compose down -v` deletes them too.
- Grafana loads its dashboards from `infra/docker-compose/grafana/dashboards/`: "Search across providers" (the whole search against its targets, and the sites beside each other: times, statuses, circuit, retries, allowance), "Ignav response times" (real and simulated calls apart) and "Walking skeleton". The first one mixes real and simulated calls. `verify.sh` asks Prometheus each of its queries.
- `provider-ignav` uses the WireMock stand-in unless `IGNAV_REAL_API=true`, with the key in `IGNAV_API_KEY`; both come from the shell or `.env` and no other container receives them. The time limits between the services are variables with defaults, listed in `infra/docker-compose/README.md`. `docker compose config` prints the key.
- `serpapi-wiremock` and `skyroute-air-wiremock` answer in place of the other two sites until their services exist, and publish no port. `PROVIDER_SERPAPI_ACTIVE` and `PROVIDER_SKYROUTE_AIR_ACTIVE` (default `true`) switch them off, which is the first step before real Ignav calls (`providers/provider-ignav/README.md`).
- `scripts/verify.sh` checks the whole local stack end to end: the order of the time limits, memory limits, start-up times (core within 180 s, the rest within 5 minutes), airports, a search through the gateway, its trace in Jaeger, the comparison of three sites with a call to each in one trace, the stored result, a round trip, booking links, the queries of the dashboard "Search across providers", a Redis restart, a partial answer with one site stopped, and no answer with every site stopped. `scripts/measure-search.sh` measures the latency of cached searches, airports, offer details and known links, large results, and 20 searches at once. Both stop at once when real Ignav calls are on, or when they cannot tell.
- `scripts/load-test.sh` runs the k6 load test of the search (`tests/load/README.md`). It starts the same Compose file as a second project, `skyroute-load`, with its own network, volumes and settings file, and removes it at the end. The normal stack must be stopped first, because both publish the same ports; the script says so and never stops it. It checks that no real call is possible before the first search. After each step it reads the memory of the containers, and it fails when `search-service`, `api-gateway` or `provider-ignav` had memory on disk (swap) or filled its container with its own memory.
- LocalStack joins in phase 3, when the booking events need SNS. Current LocalStack releases need an auth token: create a free LocalStack account and set `LOCALSTACK_AUTH_TOKEN` in your shell (never in a file); CI reads it from a repository secret.

| Local component | AWS equivalent |
| --- | --- |
| PostgreSQL (container) | Amazon RDS for PostgreSQL |
| Redis (container) | Amazon ElastiCache (Redis/Valkey) |
| LocalStack (SNS, SQS, Secrets Manager), from phase 3 | SNS, SQS, Secrets Manager |
| Keycloak | Amazon Cognito |
| Mailpit | Amazon SES |
| OpenTelemetry Collector | AWS Distro for OpenTelemetry (ADOT) Collector |
| Prometheus, Grafana and Jaeger | CloudWatch and X-Ray |
| `docker compose` | ECS Fargate and an Application Load Balancer |
| `frontend` container (nginx serving the build) | S3 and CloudFront |

Local settings live in `infra/docker-compose/.env` (excluded by `.gitignore`); the repository only contains `.env.example`, with local-only defaults. Provider API keys and tokens are set there or in the shell environment, never in a committed file.

## AWS

```mermaid
flowchart LR
  U[User] --> CF[CloudFront]
  CF --> S3[(S3<br/>Angular)]
  CF --> ALB[Application Load Balancer]
  ALB --> GW[ECS Fargate<br/>api-gateway]
  GW --> SVC[ECS Fargate<br/>other services<br/>Service Connect]
  SVC --> RDS[(RDS PostgreSQL)]
  SVC --> EC[(ElastiCache)]
  SVC --> SNS[[SNS]] --> SQS[[SQS + DLQ]]
  SVC --> SM[Secrets Manager]
  U -. sign-in .-> COG[Cognito]
  SVC --> CW[CloudWatch / X-Ray]
```

- Infrastructure as code with **Terraform** (`infra/terraform/`), one module per component and a `demo` environment.
- Container images in **ECR**, one per service.
- Service-to-service communication through **ECS Service Connect**.

## Cost control

A personal project does not need to run around the clock.

- **AWS Budgets** alert configured from day one.
- The `demo` environment can be stopped: `desired_count = 0` on ECS services and RDS stopped when not in use.
- Avoid NAT Gateways (high fixed cost): use VPC endpoints, or public subnets with strict security groups for the demo environment.
- A single small RDS instance hosting several databases, and a single ElastiCache node.
- `terraform destroy` after each test session when the demo does not need to stay up.

## CI/CD (GitHub Actions)

| Workflow | Trigger | Steps |
| --- | --- | --- |
| `ci-<service>.yml` | Every pull request and push to `main`; the work runs only when the service's folder, its contracts or the workflow changed | Spotless check, build, unit, architecture and integration tests, JaCoCo coverage floors, image build and Trivy scan (critical findings with a fix fail) |
| `ci-frontend.yml` | Same, for `frontend/**` | Trivy scan of the npm packages the app ships (critical findings with a fix fail), lint, tests with coverage, build, no script inside the built page, axe accessibility check, image build, check of the finished container (headers, compression, cache rules, refused addresses) and Trivy scan of the image |
| `secret-scan.yml` | Every pull request and push to `main` | `gitleaks` across the whole repository |
| `sonar.yml` | Every pull request and push to `main` | Runs the tests of every service and the frontend, then one SonarCloud analysis of the whole repository with all JaCoCo and frontend coverage reports. `.claude/`, `aidlc/` and `docs/` are excluded (framework files, workflow records and documentation, not project code) |
| `e2e.yml` | Pull requests to `main` | Starts the stack with Compose and runs `scripts/verify.sh`, then the Playwright tests of `frontend/e2e/` in Chromium and Firefox and the short load test (k6) on the same stack. When a browser test fails, its report is kept for 7 days; the results of the load test are always kept for 30 days |
| `image-scan.yml` | Weekly, or manual | Trivy report on the pinned third-party images of the Compose stack, read from the Compose file (report only) |
| `deploy.yml` | `v*` tags or manual dispatch (phase 5) | Images to ECR, `terraform apply`, deployment to ECS and S3 |

- Each workflow reports its result check on every pull request, also when its path filter skips the work, so the checks can be required on `main`. Required checks: `gateway-result`, `search-result`, `ignav-result`, `frontend-result`, `e2e-result`, `secret-scan` and `sonarcloud`; a new service adds its own `<service>-result`.
- Maven downloads: `ci-<service>.yml` caches Maven and the libraries of its service between runs. It builds the image from the jar it has just tested, so nothing is compiled or downloaded twice. `e2e.yml` reads the same caches and builds every image with the Dockerfile's own build stage, as `docker compose up` does; `.github/e2e-build.yml` hands it the cached downloads. A pull request that changes a `pom.xml` starts with an empty cache of libraries for that service.
- Retries: Maven retries its libraries by itself, also after a `429`, but the Maven Wrapper tries the download of Maven only once. `scripts/retry-download.sh` therefore repeats that download and the image builds, up to 3 times with waits of 10 s and 20 s. It is never used for tests.
- The SonarCloud analysis waits for the quality gate: a failed gate fails the `sonarcloud` check and blocks the merge.
- Dependabot proposes minor and patch updates monthly, in one grouped pull request per ecosystem (Maven, npm, Docker, Docker Compose, GitHub Actions). Major versions are ignored and only change through a deliberate decision and an ADR. nginx also ignores minor versions, to stay on its stable line. Security updates are not limited by these rules. Dependabot has no security updates for Docker and Docker Compose images, so Trivy covers those.
- SonarCloud uses one project for the repository, with Automatic Analysis disabled; the analysis needs the `SONAR_TOKEN` secret and the `SONAR_PROJECT_KEY` and `SONAR_ORGANIZATION` repository variables. When any of them is missing, the `sonarcloud` check fails on pull requests from this repository, and the analysis is skipped with a notice on pull requests from forks and on pushes to `main`. Settings are in `sonar-project.properties`.
- AWS credentials in GitHub Actions use **OIDC** (no long-lived access keys).
