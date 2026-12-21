# 09 - Conventions

## Repository layout (monorepo)

```
SkyRoute/
├── AGENTS.md                  # instructions for AI coding agents
├── README.md
├── docs/                      # this documentation and the ADRs
├── aidlc/                     # AI-DLC workflow records (generated)
├── .claude/                   # Claude Code agents, skills, hooks and permissions
├── contracts/
│   ├── openapi/               # one .yaml per API (public and internal)
│   └── events/                # JSON Schema for each event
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
│   ├── docker-compose/
│   ├── keycloak/              # exported realm
│   └── terraform/
└── .github/workflows/
```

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
- Semantic versioning with `vX.Y.Z` tags for deployments.

## Code style

- English for code, documentation, commits and pull requests.
- Java: formatted with Spotless (Google Java Format or Palantir Java Format).
- Angular: ESLint and Prettier, standalone components, signals for local state.
- API errors use RFC 9457 Problem Details.
- Configuration profiles: `local`, `test`, `aws`.

## AI-assisted development

The project follows the **AI-Driven Development Life Cycle (AI-DLC)** with **Claude Code** as the coding agent.

| Element | Location | Purpose |
| --- | --- | --- |
| `AGENTS.md` | Repository root | Project map for any coding agent: structure, commands, conventions and non-negotiable rules |
| AI-DLC records | `aidlc/` | Per-intent history: questions and answers, approved requirements, units of work, designs and audit trail |
| Agents | `.claude/agents/` | Project-specific roles with limited permissions |
| Skills | `.claude/skills/` | Reusable step-by-step procedures (for example, scaffolding a service or a provider adapter) |
| Hooks and permissions | `.claude/settings.json` | Automated checks and guardrails enforced by the tool |

Rules:

1. No generated code is merged without tests that cover it and a human review.
2. Every pull request states which parts were AI-generated and how they were validated.
3. Architecture decisions are made by the author and recorded as ADRs.
4. `docs/` describes the system as it is; `aidlc/` records how each part was decided and built. Once a decision in `aidlc/` is final, it is reflected in `docs/` or in an ADR.
5. Every recurring agent mistake becomes a permanent improvement to the harness: a rule in `AGENTS.md`, a skill, a hook or a test.
