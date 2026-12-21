# frontend

SkyRoute web application: Angular 22 (standalone components, signals, zoneless) with Angular Material 3.

In phase 0 (walking skeleton) it shows the skeleton check page S0: the "Search flights" button sends a fixed stub
search (BOG to MAD, today plus 30 days, 1 adult, economy, USD) through `api-gateway`, then shows the stub offers
and the correlation ID of the call, which finds the trace in Jaeger. The search page S1 replaces it in phase 1.

- Every API call carries a new lowercase `X-Correlation-Id` and the W3C trace context (sent to the gateway origin
  only); the browser gives up after 10 s.
- Browser spans are exported in batches (at most 512 queued) over OTLP HTTP to the Collector; telemetry failures
  never affect the page.
- Light and dark theme follow the system setting. The footer always reads "Demo project. Test data only. No real
  tickets or payments."

## Start

With the whole stack, from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

Then open http://localhost:4200.

For development, from this folder (needs `api-gateway` on `http://localhost:8080`):

```bash
npm ci
npm start      # ng serve on http://localhost:4200, reads public/config.json
```

## Configure

The app reads `/config.json` at start. In development it is `public/config.json`; in the container the entrypoint
writes it from these environment variables:

| Environment variable | Meaning | Default |
| --- | --- | --- |
| `API_BASE_URL` | Origin of `api-gateway` as the browser reaches it | `http://localhost:8080` |
| `OTLP_TRACES_URL` | OTLP HTTP traces endpoint of the Collector as the browser reaches it | `http://localhost:4318/v1/traces` |

Only `http` and `https` URLs are accepted. The gateway must allow this app's origin (`FRONTEND_ORIGIN`) and so
must the Collector's CORS setting.

The container serves the production build with nginx as a non-root user on port 8080 (published as 4200 in
Compose).

## Test

```bash
npm test -- --run          # Vitest with Angular Testing Library, once
npm run test:coverage      # the same with a coverage report in coverage/
npm run lint               # ESLint (angular-eslint)
npm run format:check       # Prettier
npm run build              # production build in dist/
```

Accessibility is checked with axe against the built app in the frontend CI workflow.
