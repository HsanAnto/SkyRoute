# Infrastructure Specification - u4-search-ui

Inputs: `construction/u4-search-ui/nfr-design/` (performance-design.md, security-design.md, logical-components.md), `inception/domain-design/components.md`, `construction/u4-search-ui/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C8), `infrastructure-design-questions.md`, `docs/08-infrastructure.md`.

Only what this Unit adds or changes is listed. The rest of the local stack stays as U3 left it.

## Deployment

| Facet | Choice | Rationale |
| --- | --- | --- |
| Compute model | The existing container `frontend` (nginx, not root), one of it, `apps` profile. `api-gateway` gets a new image for its trace rule | Local only in this intent (NFR13.1) |
| Networking | Unchanged: 4200 on `127.0.0.1` to 8080 in the container, network `skyroute` | No new port |
| Ingress | The browser opens the frontend, and calls the gateway and the Collector itself | C1, C8 |
| Egress | None from the container. The browser opens the provider's site only after a press | NFR9.10 |
| Storage | No volume. The two files written at start are in `/tmp` and end with the container | NFR9.3 |
| Environments | `local`, also used in CI. The same image works elsewhere with two other addresses | Team Code Style |
| IaC approach | The Compose file, with no edit; no cloud resource | Team Deployment practice |
| Sizing | 64 MB, as today. Compression works on one small file at a time | NFR16.1 |

### Settings

No new variable. Compose already gives both to the container.

| Variable | Default | Change |
| --- | --- | --- |
| `API_BASE_URL` | `http://localhost:8080`, or the port in `GATEWAY_PORT` | Stricter check; its origin also goes in the content policy |
| `OTLP_TRACES_URL` | `http://localhost:4318/v1/traces` | Same |

### Start of the container

1. Check both addresses against the accepted form (NFR9.3).
2. Write `/tmp/skyroute/config.json` and `/tmp/skyroute/headers.conf`.
3. Start nginx, which reads `headers.conf` in its server block and again in every block that sets a header of its own.

On a bad address the container ends with an error before step 2. Its policy is `unless-stopped`, so it keeps restarting: `docker compose ps` shows it as not healthy, and its log repeats which setting is wrong, without the value. The README says where to look.

An excerpt of the web server's settings:

```nginx
location ~* -[A-Z0-9]{8}\.(js|css|woff2)$ {
  include /tmp/skyroute/headers.conf;
  add_header Cache-Control "public, max-age=31536000, immutable";
  try_files $uri =404;
}
```

The other addresses have their own rule, because without a cache header a browser may keep a page for as long as it likes:

| Address | `Cache-Control` |
| --- | --- |
| `/`, `/index.html` and every address that opens the page | `no-cache`: kept, but asked again each time |
| `config.json` | `no-store`, as today |
| Files without a hash (`favicon.ico`, `licenses/`) | `no-cache` |
| Any name that ends in a file extension and does not exist, with or without a hash | `404` with `no-store` |

A stale `index.html` would ask for files that no longer exist after a new version or a rollback. This is why it is always asked again.

The one-year rule has no `always`, so a "not found" answer does not get it. The pattern is checked against the names of the real build by the container check in `cicd-pipeline.md`.

### Image

| Topic | Choice |
| --- | --- |
| Base images | Unchanged and pinned; Dependabot proposes patches |
| Content | Only the built files, with `licenses/`. `config.json` of development is removed, as today |
| Build context | `.dockerignore` also leaves out `e2e/`, `scripts/` and the reports of Playwright, so a change in a test does not rebuild the image |
| Rights | User `nginx`, port 8080, writes only in `/tmp`, as today |

## Infrastructure Services

| Service | Role | Configuration | Notes |
| --- | --- | --- | --- |
| nginx | Web server | Compression, cache rules, `404` for missing files, four security headers | `performance-design.md`, `security-design.md` |
| api-gateway | Entry point | Same routes and limits | Only the content of its traces changes |
| `ignav-wiremock` | Simulated Ignav | Unchanged answers | BOG to GRU, BOG to EZE and the default route are used by the browser tests |
| Redis | Stored results and counters | Unchanged | Not used by the frontend |
| Load balancer, CDN, DNS, queues | - | Not used | CloudFront replaces nginx in phase 5 and will need the same headers and cache rules |

## Shared Infrastructure

| Shared Resource | Owner Unit | Consumer Units | Access Boundary |
| --- | --- | --- | --- |
| `frontend` image and web server | U1, U4 from this Unit on | U4 and later pages | The headers are written in one place only: the start script |
| `infra/docker-compose/wiremock/ignav/` | U3 | U3, U4 | Read only for this Unit |
| `scripts/require-stand-in.sh` | U3 | U3, U4 | Called, not changed |
| `scripts/verify.sh` | U1 | All | One new step |
| `frontend/e2e/` | U4 | U4, then phases 2 and 3 | New pages add their tests here |
| `api-gateway` trace rule | U2 | U2, U4 | Extended in the same class, with its test |

## Security of the change

- Nothing is opened: no port, volume, right or secret is added. No existing control is removed.
- The content policy is new and can block something that works today. The browser tests run against the container and fail on any blocked resource.
- The start script writes into the web server's settings. This is why the addresses are checked with a list of allowed characters: with a free text, someone who controls the setting could add rules to nginx.
- The access log of nginx shows the addresses of the pages, with route, dates and passenger numbers. It never has typed text or an offer ID, because neither is in an address. It stays on the machine.

## Undoing the change

Revert the squash commit, then rebuild and restart: `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d --build`. There is no data to move back. A browser can keep the one-year files, but the earlier `index.html` asks for its own file names, so they are not used.

## Documentation

| File | What changes |
| --- | --- |
| `frontend/README.md` | The pages, the accepted addresses, a refused start, headers, tests in the browser |
| `infra/docker-compose/README.md` | Where the browser tests start, and a frontend that keeps restarting |
| `services/api-gateway/README.md` | What its traces leave out |
| `docs/02-architecture.md`, `docs/06-non-functional-requirements.md`, `docs/08-infrastructure.md` | Text left out of traces; Playwright and axe; the new checks of both workflows |
| `docs/learning/` | Notes of the three spikes |
