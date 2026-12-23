# 01 - Vision and scope

## Vision

SkyRoute is a flight comparison platform that queries several providers at the same time, presents their offers in a unified view and supports booking. It combines two real-world business models:

- **Metasearch** (similar to Skyscanner): searches real airlines and travel agencies and redirects the user to complete the purchase.
- **Booking engine** (similar to an airline reservation system): on the simulated airline **SkyRoute Air**, the user selects a seat, holds it, pays (simulated) and receives a confirmation.

## Project goals

1. Design and implement a **microservices** system end to end with Java and Spring Boot.
2. Solve real distributed-systems problems: parallel calls, partial failures, caching, concurrency, eventual consistency and sagas.
3. Build **backend and frontend in parallel**, delivering a usable product at the end of every phase.
4. Deploy to **AWS** with infrastructure as code and CI/CD.
5. Follow an AI-assisted development process (AI-DLC) with explicit human review and documented decisions.

## Users

| User | Goal |
| --- | --- |
| Anonymous traveler | Search flights, compare prices across providers, go to checkout |
| Registered traveler | Book on SkyRoute Air, manage bookings, create price alerts |
| Administrator (after the MVP) | Monitor provider status, quota usage and metrics |

The MVP has no administrator view: provider status is shown to travelers in the search results, and quota usage is visible in the Grafana dashboards.

## Scope

### In scope - MVP (phases 0 to 3)

Phase 0 is the foundation and a walking skeleton (frontend, gateway, a stub `search-service` and a stub `provider-ignav` running end to end with one trace). Phases 1 to 3 deliver the product:

- One-way and round-trip search with passenger mix (adults, children, infants) and cabin class; prices in USD, EUR or COP.
- Airport autocomplete.
- Parallel queries to multiple providers, returning partial results when a provider fails.
- Offer normalization, de-duplication and cross-provider price comparison.
- Filters (stops, airline, departure time, price, duration) and sorting (price, duration, best).
- Redirect to checkout for real providers.
- Full booking on SkyRoute Air: seat map, 10-minute seat hold, simulated payment, confirmation and cancellation.
- Sign-up and sign-in.
- "My bookings".
- Booking events published through a transactional outbox to one SNS topic (no consumers until phase 4).

The MVP uses three providers: Ignav, SerpApi Google Flights and SkyRoute Air. Duffel joins in phase 4.

### In scope - after the MVP (phases 4 and 5)

- Event consumers (SQS queues with dead-letter queues) and payment events.
- Email notifications (booking confirmed, cancelled, about to expire).
- Booking integration with Duffel in test mode.
- Price alerts.
- AWS deployment with Terraform and CI/CD.
- Provider administration dashboard.

### Out of scope

- Real ticket sales and real payments.
- Hotels, car rentals or other travel products.
- Native mobile applications.
- Loyalty programs, real ticket changes and refunds.

## Success criteria

- Search across the 3 MVP providers responds in under 5 seconds for one way and under 10 seconds for a round trip (p95), even when one provider fails (4 providers once Duffel joins in phase 4).
- Zero double bookings of the same seat under concurrent load tests.
- Test coverage of at least 80% of the domain layer and at least 70% of the whole of every service.
- The MVP is built at zero spend: no paid provider plan and no cloud resource before phase 5.
- Public demo deployed on AWS, with a README that includes the architecture diagram, key decisions and a getting-started guide.
