# 09 - Conventions

## Repository layout (monorepo)

```
SkyRoute/
├── README.md
├── LICENSE                    # MIT
├── sonar-project.properties   # SonarCloud analysis of the whole repository
├── docs/                      # this documentation and the ADRs
│   └── learning/              # one note per new concept, with its spike outcome
├── aidlc/                     # AI-DLC rules (memory/) and workflow records (intents/)
├── .claude/                   # Claude Code configuration and the AI-DLC engine
├── contracts/
│   ├── openapi/               # one .yaml per API (public and internal)
│   ├── events/                # JSON Schema for each event
│   └── config/                # JSON Schema for shared configuration files (exchange rates)
├── frontend/                  # Angular
├── services/
│   ├── api-gateway/
│   ├── search-service/
│   ├── booking-service/
│   ├── payment-service/
│   ├── notification-service/
│   ├── price-alert-service/
│   └── skyroute-air/
├── providers/
│   ├── provider-ignav/
│   ├── provider-serpapi/
│   └── provider-duffel/
├── infra/
│   ├── config/                # shared configuration files mounted into services (exchange rates)
│   ├── docker-compose/        # Compose stack, with the Collector, Jaeger, Prometheus, Grafana and WireMock configuration
│   ├── keycloak/              # exported realm
│   └── terraform/
├── scripts/                   # verify.sh (end-to-end check of the local stack), measure-search.sh, load-test.sh
├── tests/
│   └── load/                  # k6 load test of the search: steps, settings, local results (ignored by Git)
└── .github/workflows/
```

Folders appear when the phase that needs them starts; the layout above is the target.

## Service structure (hexagonal)

```
src/main/java/com/skyroute/<service>/
├── domain/            # entities, value objects, business rules; no Spring dependencies
├── application/       # use cases and ports (interfaces)
├── adapters/
│   ├── in/web/        # REST controllers
│   ├── in/messaging/  # SQS consumers
│   ├── out/persistence/
│   ├── out/http/      # clients for other services and providers
│   └── out/messaging/ # SNS publishers and outbox
└── config/
```

Dependency rules are enforced with ArchUnit.

## Git workflow

- `main` is the protected default branch. Work happens on `feat/...`, `fix/...`, `docs/...` and `chore/...` branches.
- Commits follow **Conventional Commits**, scoped by service: `feat(search): add per-provider circuit breaker`.
- Small pull requests with a description, screenshots for frontend changes and the definition-of-done checklist.
- Pull requests are squash-merged, so each one lands on `main` as one Conventional Commit and the history stays linear.
- Semantic versioning with `vX.Y.Z` tags for deployments.
- Each phase has a learning plan: every new concept gets a note in `docs/learning/` (what it is, why it is used here, how it is implemented, how it is tested), a small spike before the production code that uses it, and its key decisions explained in the pull request.

## Code style

- English for code, documentation, commits and pull requests.
- Java: formatted with Palantir Java Format through Spotless; the Spotless check runs in CI and blocks the pull request.
- Angular: ESLint and Prettier, standalone components, signals for local state.
- API errors use RFC 9457 Problem Details.
- Configuration profiles: `local`, `test`, `aws`.

## AI-assisted development

The project follows the **AI-Driven Development Life Cycle (AI-DLC)** with **Claude Code** as the coding agent.

| Element | Location | Purpose |
| --- | --- | --- |
| Project rules | `aidlc/spaces/default/memory/project.md` | Single source of project instructions for the agent: context, stack, code style, decisions, forbidden and mandated behavior. Loaded in every Claude Code session |
| Team practices | `aidlc/spaces/default/memory/team.md` | Ways of working affirmed during the AI-DLC practices-discovery stage |
| AI-DLC records | `aidlc/spaces/default/intents/` | Per-intent history: questions and answers, approved requirements, units of work, designs and audit trail |
| AI-DLC engine | `.claude/` (agents, skills, hooks, sensors, tools, `CLAUDE.md`) | Installed and updated by the `aidlc` CLI. Not edited by hand |
| Project guardrails | `.claude/settings.json` (`permissions.deny`) | Blocks the agent from reading or editing secrets and environment files |

There is no `AGENTS.md` or root `CLAUDE.md`: Claude Code loads the AI-DLC onboarding from `.claude/CLAUDE.md`, which imports the rules in `aidlc/spaces/default/memory/`.

Rules:

1. No generated code is merged without tests that cover it and a human review.
2. Every pull request states which parts were AI-generated and how they were validated.
3. Architecture decisions are made by the author and recorded as ADRs.
4. `docs/` describes the system as it is; `aidlc/` records how each part was decided and built. Once a decision in `aidlc/` is final, it is reflected in `docs/` or in an ADR.
5. Project-specific agents and skills are added under `.claude/` only when a recurring need appears that the AI-DLC agents and skills do not cover.
6. Every recurring agent mistake becomes a permanent improvement to the harness: a correction in `project.md`, a skill, a guardrail or a test.
7. After upgrading AI-DLC, check that `.claude/settings.json` still contains the project's `permissions.deny` rules.
