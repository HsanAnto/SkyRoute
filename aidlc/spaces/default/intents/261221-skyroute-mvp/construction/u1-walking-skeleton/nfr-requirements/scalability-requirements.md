# Scalability Requirements - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/requirements-analysis/requirements.md` (NFR16, NFR17), team Deployment practices.

| ID | Requirement | Target |
| --- | --- | --- |
| NFR16.3 | One instance of each service on one laptop | The skeleton serves a single local user; no scaling of instances in this intent |
| NFR16.4 | Memory budget of the full phase 0 stack with the observability profile | Fits a 16 GB machine with the owner's IDE and browser open: Spring Boot heaps capped at 384 MB each, Jaeger at 512 MB |
| NFR16.5 | Services stay stateless | Gateway, search stub and adapter hold no state between requests, so later phases can run more instances without design change |
| NFR17.1 | Zero spend | No paid plan, cloud resource or hosted service is used by the skeleton |

No load projection, growth plan or scaling trigger applies in phase 0; the first load test is the phase 2 search test in `docs/06-non-functional-requirements.md`.
