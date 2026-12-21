# SkyRoute

A flight comparison and booking platform built with Java/Spring Boot microservices and an Angular frontend, deployable to AWS.

SkyRoute queries several flight providers in parallel (real and simulated), normalizes and compares their offers, and supports end-to-end booking on its simulated airline, **SkyRoute Air**: seat selection, temporary seat hold, simulated payment and confirmation. For real airlines, it redirects the user to the provider's checkout, as a metasearch engine does.

> Personal portfolio project. It does not sell real tickets or process real payments.

## Status

**Phase 0 - Definition.** The repository currently contains documentation only. Code is added phase by phase (see the [Backlog](docs/07-backlog.md)).

## Documentation

| Document | Contents |
| --- | --- |
| [01 - Vision and scope](docs/01-vision-and-scope.md) | What the product is, who it is for, what is in and out of scope |
| [02 - Architecture](docs/02-architecture.md) | Context, containers, services, data and communication |
| [03 - Providers](docs/03-providers.md) | Ignav, SerpApi, Duffel and SkyRoute Air; quotas and caching |
| [04 - API contracts](docs/04-api-contracts.md) | Public API, internal provider contract and events |
| [05 - Flows](docs/05-flows.md) | Search, booking saga, state machine and concurrency |
| [06 - Non-functional requirements](docs/06-non-functional-requirements.md) | Performance, resilience, security, observability and testing |
| [07 - Backlog](docs/07-backlog.md) | Phases, user stories (backend and frontend) and definition of done |
| [08 - Infrastructure](docs/08-infrastructure.md) | Local environment, AWS, CI/CD and cost control |
| [09 - Conventions](docs/09-conventions.md) | Repository layout, Git workflow, code style and AI-assisted development |
| [Architecture Decision Records](docs/adr/) | Recorded architecture decisions |

## Tech stack

- **Backend:** Java 25 (LTS), Spring Boot 4, Spring Cloud Gateway, Resilience4j, Spring Data JPA, Flyway
- **Frontend:** Angular (latest stable), Angular Material
- **Data:** PostgreSQL (one database per service), Redis
- **Messaging:** Amazon SNS and SQS (LocalStack locally)
- **Security:** OAuth 2.0 / OpenID Connect with Keycloak (local) and Amazon Cognito (AWS)
- **Observability:** Micrometer, OpenTelemetry, Prometheus, Grafana and Jaeger (local); CloudWatch and X-Ray (AWS)
- **Testing:** JUnit 5, Mockito, Testcontainers, WireMock, Playwright
- **Infrastructure:** Docker Compose (local), Terraform, AWS ECS Fargate, RDS, ElastiCache, S3 and CloudFront
- **CI/CD:** GitHub Actions

Exact versions are pinned when each service is scaffolded (see [ADR 0005](docs/adr/0005-tech-stack.md)).

## Architecture overview

```mermaid
flowchart LR
  U[User] --> FE[Angular SPA]
  FE --> GW[api-gateway]
  GW --> SS[search-service]
  GW --> BS[booking-service]
  GW --> PA[price-alert-service]
  SS --> IG[provider-ignav]
  SS --> SP[provider-serpapi]
  SS --> DU[provider-duffel]
  SS --> SA[skyroute-air]
  BS --> SA
  BS --> PS[payment-service]
  BS -- events --> BUS[(SNS/SQS)]
  PS -- events --> BUS
  PA -- events --> BUS
  BUS --> NS[notification-service]
  IG --> X1((Ignav API))
  SP --> X2((SerpApi - Google Flights))
  DU --> X3((Duffel - test mode))
```

See [Architecture](docs/02-architecture.md) for the full design.

## Author

Henry Santiago Antolinez Gentil - [LinkedIn](https://www.linkedin.com/in/santiago-antolinez-gentil-7b4342289)
