# External Dependency Map - SkyRoute MVP

A Bolt is one build pass over one Unit of Work that ends in something that runs and is checked. This map lists what comes from outside the project and which Bolt needs it.

Inputs: `docs/03-providers.md`, `docs/08-infrastructure.md`, `bolt-plan.md`, answer Q4.

| Item | Owner | Lead time | Needed by | Needed for | If it slips |
| --- | --- | --- | --- | --- | --- |
| Ignav API key and lifetime quota | Ignav (sign-up by the project owner) | Minutes to days | B3 | Real-price demo of phase 1 only | Bolt finishes against WireMock with tests green; real demo pending (Q4) |
| SerpApi key and monthly quota | SerpApi (sign-up by the project owner) | Minutes | B7 | Three-provider demo of phase 2 only | Same as above (Q4) |
| Open airport dataset | Public dataset, copied into the repository | Hours | B2 | Airport suggestions | Use a small seeded list of airports |
| Docker images (PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, Prometheus, Grafana, Jaeger, WireMock) | Public registries | None | B1 onward | Local stack and Testcontainers | Pin versions; pull ahead of time |
| GitHub Actions, SonarCloud, Dependabot, Trivy, gitleaks | GitHub and SonarCloud (free tiers) | Hours (SonarCloud project setup) | B1 | CI checks | CI runs without SonarCloud until the project is set up; recorded in the pull request |

Keys live only in environment variables (project rule); automated tests never call real provider APIs. No AWS account or cloud resource is needed in this intent (phase 5 is out of scope).
