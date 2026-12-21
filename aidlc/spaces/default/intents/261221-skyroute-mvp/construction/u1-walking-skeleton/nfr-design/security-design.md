# Security Design - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-requirements/security-requirements.md` (NFR9.1 to NFR9.8, NFR10.1, NFR10.2, NFR11.1, NFR11.2, NFR15.1), `observability-requirements.md` (NFR15.2), `tech-stack-decisions.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C2, C8), `nfr-design-questions.md` Q3.

## Trust boundaries

```mermaid
flowchart LR
  subgraph Host["Developer machine (127.0.0.1 only)"]
    B[Browser S0]
  end
  subgraph Net["Compose network"]
    GW[Gateway]
    ST[Search stub]
    AD[provider-ignav]
    WM[WireMock stand-in]
    OC[OTel Collector]
    J[Jaeger]
  end
  B -- "HTTP, CORS checked" --> GW
  B -- "spans, CORS checked, 1 MB max" --> OC
  GW --> ST --> AD --> WM
  GW & ST & AD --> OC --> J
```

Text fallback: the browser on the developer machine is untrusted and reaches only the gateway and the Collector's span endpoint, both bound to 127.0.0.1 and both checking the origin. The gateway is the only entry to the services; the search stub, the adapter and WireMock are on the Compose network only.

## Authentication and authorization

None in phase 0: no route needs a token and no data belongs to a user. Keycloak runs in the core stack unused. The gateway routes only `/api/v1/searches`; it has no route to `/internal/v1/**` (C2), so internal endpoints are unreachable from the host.

## Correlation ID handling (Q3)

| Input | Gateway action |
| --- | --- |
| Missing | New UUID v4, lowercase |
| Valid UUID, any case (36 characters, 8-4-4-4-12 hexadecimal) | Kept as the same UUID value, normalized to lowercase |
| Anything else (wrong length, non-hex, control characters, over 36 characters) | Replaced by a new lowercase UUID; the rejected value is never logged, traced or echoed |

The lowercase value is the one forwarded downstream, written to logs and spans, echoed in `X-Correlation-Id` and shown on S0. This is the authoritative reading of BR2.2 ("kept" means the same UUID value) for this intent; it is listed for the documentation update. Validation is a fixed-length pattern match before any other processing, so oversized input is rejected without being copied.

`traceparent` is parsed by the tracing library; an invalid value starts a new trace and is not echoed (NFR11.2).

## Cross-origin design (NFR9.4 to NFR9.8)

| Setting | Gateway | Collector span endpoint |
| --- | --- | --- |
| Allowed origin | The configured frontend origin only (`local`: `http://localhost:4200`) | Same |
| Credentials | Not allowed | Not allowed |
| Methods | `GET`, `POST`, `OPTIONS` | `POST`, `OPTIONS` |
| Allowed request headers | `Content-Type`, `X-Correlation-Id`, `traceparent`, `tracestate` | `Content-Type`, `traceparent`, `tracestate` |
| Exposed response headers | `X-Correlation-Id` | none |
| Preflight cache | 10 minutes | 10 minutes |

The origin comes from configuration per profile, never a wildcard. Verification: gateway tests send a preflight from the frontend origin (allowed, headers present) and from another origin (no allow headers); an end-to-end check reads `X-Correlation-Id` from JavaScript.

## Collector exposure

The Collector's browser-facing receiver accepts only span uploads, rejects bodies over 1 MB, and has no authentication in phase 0. Because it is bound to 127.0.0.1 and checks the origin, only pages served from the frontend origin on this machine can post to it. This is accepted for a local-only stack and revisited before any cloud deployment (phase 5).

## Network exposure

Published to the host, bound to 127.0.0.1: frontend, gateway, Collector browser receiver, Jaeger UI, Prometheus UI, Grafana UI, Keycloak console. Not published: search stub, adapter, WireMock, PostgreSQL, Redis, LocalStack, Mailpit SMTP (its UI may be published on 127.0.0.1 for later phases).

## Secrets (NFR9.1 to NFR9.3)

- No secret is needed in phase 0. Keys that later phases need are read from environment variables whose names are listed in each service README and in `infra/docker-compose/.env.example`, which holds names only.
- `.env` files are git-ignored. gitleaks runs on every pull request and blocks the merge on a finding.
- Grafana and Keycloak admin passwords for local use come from environment variables with documented local defaults that only bind to 127.0.0.1.

## Supply chain (NFR10.1, NFR10.2)

- Every image in the Compose file is pinned to a version tag; no `latest`.
- Service images are built from pinned base images and run as a non-root user.
- Dependabot watches Maven, npm, Docker and GitHub Actions; Trivy scans built images in CI and fails on critical findings.

## Data protection (NFR15.1, NFR15.2)

No personal data exists in phase 0. Logs exclude request and response bodies; span attributes are limited to route, status, provider and `correlation.id`. The browser SDK is configured not to record URL query strings or request bodies.

## Input validation

The stub search request is validated against C1 at the gateway-facing controller of the search stub; invalid input answers `400` Problem Details. The frontend sends a fixed request, but the server does not trust that.
