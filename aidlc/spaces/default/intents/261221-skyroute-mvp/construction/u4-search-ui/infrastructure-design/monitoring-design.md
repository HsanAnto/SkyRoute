# Monitoring Design - u4-search-ui

Inputs: `construction/u4-search-ui/nfr-design/performance-design.md`, `security-design.md` and `logical-components.md`, `infrastructure-specification.md`. A `ui` Unit has no observability design, so the rules come from the security requirements (NFR11.1 to NFR11.3, NFR15.2).

The frontend has no measurements in Prometheus, and this Unit adds none: a page in a browser cannot be read by Prometheus, and one person uses the local stack. What the page does is seen in Jaeger and in the measurements of the services behind it.

## Metrics & KPIs

| Metric | Source | Threshold | Why it matters |
| --- | --- | --- | --- |
| Health of the container | Compose health check on `/` | Healthy | nginx started, so both addresses were accepted |
| Answer to 20 cards, 200 offers | Playwright | 1 s | NFR1.1 |
| "Show more" | Playwright | 200 ms | NFR1.2 |
| First opening, compressed | Playwright | 500 kB | NFR1.5 |
| Start files, not compressed | Build | 1 MB | NFR1.6 |
| Searches and link presses, with result and time | Existing metrics of `search-service` | As in U2 and U3 | What travelers get, seen from the server |

Playwright prints the measured values in every run, also when they are within the limit, so a slow change is visible before it fails.

## Alerts

| Alert | Condition | Severity | Routes to |
| --- | --- | --- | --- |
| None in this intent | - | - | The stack runs on demand on a laptop. A failing check in CI is the signal |

## SLIs / SLOs

| SLI | SLO target | Measurement window |
| --- | --- | --- |
| Browser tests that pass | 100%, with no repeats | One `e2e.yml` run |
| Resources blocked by the content policy | 0 | One Playwright run |
| Requests to an address outside the stack | 0 | One Playwright run |
| Errors in the browser console, except the failures a test makes itself | 0 | One Playwright run |
| Serious or critical axe findings | 0, light and dark | One Playwright run |

## Logs & Tracing

| Topic | Configuration |
| --- | --- |
| Web server log | Requests on standard output, errors on standard error, as today. `docker compose logs frontend` |
| A refused address | One line on standard error with the name of the setting |
| Page errors | An "unexpected" outcome shows its message and, after a call, a reference. Nothing is sent to a server log |
| Traces | One span for each call of the page, through the Collector to Jaeger, as today. All are kept |
| From a page to its trace | The reference on the page is the value of `correlation.id`. In Jaeger, search the service `api-gateway` with the tag `correlation.id=<reference>` |
| Hidden values | Offer IDs and typed airport text, in the page and in the gateway |
| Collector or Jaeger stopped | The page works; its spans are lost |

## Dashboard

None is added. U7 brings the provider dashboard. The README of the frontend explains how to go from a reference to its trace.
