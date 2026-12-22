# frontend

SkyRoute web application: Angular 22 (standalone components, signals, zoneless) with Angular Material 3.

| Page | What it does |
| --- | --- |
| `/` | Search form: trip type, airports with suggestions, dates, passengers, cabin and currency |
| `/results` | The flights of the search in the address, 20 at a time, each with "Book on Ignav", which opens the provider's site in a new tab |

Both pages keep the search in the address, so a search can be reloaded, shared and changed with "Change search":
`/results?from=BOG&to=MAD&depart=2027-03-10&return=2027-03-24&adults=1&children=0&infants=0&cabin=ECONOMY&currency=USD`.
Without `return` it is a one-way search. An address with a mistake opens the form, filled in, with the wrong fields
marked. Any other address opens the search page.

- Every API call carries a new lowercase `X-Correlation-Id` and the W3C trace context (sent to the gateway origin
  only); the browser gives up after 10 s.
- Browser spans are exported in batches (at most 512 queued) over OTLP HTTP to the Collector; telemetry failures
  never affect the page. The text typed in an airport field and offer IDs are left out of them.
- A failed call shows a message and a reference, and is never repeated by itself. The reference is the correlation ID:
  search Jaeger (http://localhost:16686) for the tag `correlation.id=<reference>` to see the trace of that call.
- Light and dark theme follow the system setting. The footer always reads "Demo project. Test data only. No real
  tickets or payments."

## Start

With the whole stack, from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

Then open http://localhost:4200. http://127.0.0.1:4200 goes to the same address, because the gateway and the Collector
accept calls only from `localhost`, which a browser treats as another site.

If the page stays blank after an update from a phase 0 version, reload it once with Ctrl+F5: that version set no cache
rule for the page, so a browser may still hold the old one. Later versions are checked again each time.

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

An accepted address is `http` or `https`, a host, an optional port and an optional path, made of letters, digits and
`.`, `_`, `-` only. With any other value the container stops and keeps restarting, and
`docker compose --profile apps logs frontend` names the setting. The gateway must allow this app's origin (`FRONTEND_ORIGIN`) and so
must the Collector's CORS setting.

The container serves the production build with nginx as a non-root user on port 8080 (published as 4200 in
Compose):

- every answer has a content policy, written at start from the two addresses above: scripts only from the app's own
  files, calls only to the app, the gateway and the Collector. It also has `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: no-referrer` and `X-Frame-Options: DENY`;
- files with a hash in their name are kept for a year, `config.json` is never stored, and everything else is checked
  again each time;
- text files are compressed, and a file that does not exist answers `404`.

## Test

```bash
npm test -- --run          # Vitest with Angular Testing Library, once
npm run test:coverage      # the same with a coverage report in coverage/
npm run lint               # ESLint (angular-eslint)
npm run format:check       # Prettier
npm run build              # production build in dist/
node scripts/check-index.mjs   # no script written inside the built page

docker build -t skyroute/frontend:check .
bash scripts/check-container.sh skyroute/frontend:check   # headers, compression, cache rules, refused addresses
```

The frontend CI workflow runs all of these, checks the built search page with axe and scans the packages.

### Tests in the browser

The Playwright tests in `e2e/` use the Compose stack that is already running on http://localhost:4200, with its
default ports. On Windows they need Git Bash.

```bash
npx playwright install chromium firefox   # once, and again after a new Playwright version
npm run e2e                # every flow in both browsers; accessibility, layout, sizes and times in Chromium
npm run e2e:types          # types of these tests
npm run e2e:check-start    # the start check below stops when it should; needs no stack
```

- They stop before the first page unless real Ignav calls are off.
- The provider's site is answered by the test, and a call to any other outside address fails the test.
- When a test fails, `playwright-report/` has its screenshot and recording: `npx playwright show-report`.
- Checked browsers: Chromium (the engine of Chrome and Edge) and Firefox. Safari is not checked.
