# Feasibility & Constraints - Questions

Inputs read: `ideation/intent-capture/intent-statement.md`, `docs/02-architecture.md`, `docs/03-providers.md`, `docs/08-infrastructure.md`, ADRs 0001 to 0006, and the project rules. The questions below cover only what those documents leave open. Already settled there and not asked again: the tech stack (ADR 0005), the provider list (ADR 0002), the local Docker Compose environment, and the fact that no real tickets or payments are involved.

## Q1. [Product owner] Access to the real provider APIs

Phase 1's demo needs real prices from Ignav, and phase 2 adds SerpApi. `docs/03-providers.md` lists Ignav at 1,000 free requests and SerpApi at 250 searches per month. Do you already have working API keys for both?

A. Yes, both keys exist and work
B. Only Ignav so far
C. Neither yet; I will sign up before the phase that needs each one
D. Not yet defined
X. Other (please specify)

[Answer]: C. Neither yet; I will sign up before the phase that needs each one

## Q2. [Product owner] Money for provider usage beyond the free tiers

Ignav charges per use after its 1,000 free requests. Development and demos may use them up. What is the budget for paid provider calls?

A. Zero: stay within the free tiers, rely on caching, WireMock stubs and the quota cut-off, and stop real calls when the free allowance runs out
B. A small monthly amount is fine (say how much)
C. Not yet defined
X. Other (please specify)

[Answer]: A. Zero. Stay within free tiers with caching, WireMock stubs and the quota cut-off. Note that Ignav's 1,000 free requests are a one-time allowance, not monthly: its quota guard must track a lifetime total, while SerpApi's 250 searches reset every month. Revisit only if demos run out.

## Q3. [Developer] The development machine

The full local stack runs about ten Spring Boot services plus PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, Prometheus, Grafana and Jaeger, all in Docker. How much memory does the machine you develop on have?

A. 32 GB or more
B. 16 GB
C. 8 GB or less
D. Not yet defined
X. Other (please specify)

[Answer]: B. 16 GB. Use Compose profiles so I can run only the services a phase or a demo needs, cap each Spring Boot container's memory (for example -Xmx384m), and keep Prometheus, Grafana and Jaeger in an optional observability profile.

## Q4. [Developer] Your experience with the stack

Where you are less experienced, I should plan more learning time and keep the design simpler. How comfortable are you with the main parts? (select all that apply)

A. Comfortable with Java and Spring Boot (including Spring Cloud and Resilience4j)
B. Comfortable with Angular (standalone components and signals)
C. Comfortable with Docker Compose, Keycloak and the observability tools (OpenTelemetry, Jaeger, Prometheus)
D. New to most of these; this project is how I learn them
X. Other (please specify)

[Answer]: X. Comfortable: Java, Spring Boot, Angular/TypeScript, SQL, Docker basics, JUnit/Mockito, CI with Jenkins and SonarQube.
Less experienced: resilience patterns (Resilience4j, circuit breakers), sagas, transactional outbox, idempotency, Redis, SNS/SQS, OAuth2/OIDC with Keycloak, Testcontainers, observability (OpenTelemetry, Prometheus, Grafana, Jaeger), Terraform and AWS.
Do not simplify the target architecture: learning these is the purpose of the project. Instead, include a learning plan in every phase: for each new concept, a short learning note in docs/learning/ (what it is, why it is used here, how it is implemented, how it is tested), a small spike before using it in production code, and the key decisions explained in the pull request.

## Q5. [Developer] Repository visibility and CI minutes

CI runs on GitHub Actions. Public repositories get unlimited free minutes; private ones have a monthly cap that ten services with Testcontainers can use up. Will the repository be public?

A. Public from the start
B. Private during the MVP, public later
C. Not yet defined
X. Other (please specify)

[Answer]: A. Public from the start

## Q6. [Compliance] Personal data and regulation

No real tickets or payments are processed, and the project rules forbid storing full card numbers. Bookings still hold passenger names, dates of birth and email addresses. How should regulation be treated?

A. Not applicable beyond the project rules: it is a demo with test data only, and no real personal data is entered
B. Apply basic data-protection practice anyway (minimal fields, no personal data in logs, a way to delete an account)
C. Not yet defined
X. Other (please specify)

[Answer]: B. Basic data protection: collect only the fields a booking needs, never write personal data (names, emails, birth dates, document numbers) to logs or traces, and label the demo as test data only. A delete-my-data endpoint for bookings is a trim candidate in phase 3, not a must.

## Q7. [Product owner] Other commitments that limit the schedule

The budget assumes 10 to 12 hours a week for about 8 weeks. Is anything known that would interrupt that (exams, a job change, holidays)?

A. Nothing known
B. Yes, there are known gaps (say when)
C. Not yet defined
X. Other (please specify)

[Answer]: A. Nothing known

## Q8. [Product owner] Fitting the learning plan into the 8-week budget

Your Q4 answer adds a learning note and a spike for every new concept (about a dozen across phases 0 to 3: resilience, sagas, outbox, idempotency, Redis, OAuth2/OIDC, Testcontainers, observability and more). The intent keeps the budget at about 8 weeks at 10 to 12 hours a week, and a phase runs over at more than one week past its estimate. How should the learning work fit?

A. Time-box it inside the existing estimates: each spike at most about 2 hours, each note about one page; overruns go through the phase-review trim rule
B. Add the learning time on top: raise the phase estimates (say by how much) and keep the overrun rule against the new figures
C. Learning notes are protected, spikes are optional when the concept is simple
D. Not yet defined
X. Other (please specify)

[Answer]: B. Add the learning time on top: raise the phase estimates and keep the overrun rule against the new figures

## Q9. [Product owner] How much learning time to add

You chose to add the learning time on top of the estimates (Q8) without saying how much. Current estimates: phase 0, 1 week; phase 1, 2 weeks; phase 2, 2 weeks; phase 3, 3 weeks (8 in total). Phase 0 has few new concepts (Testcontainers, OpenTelemetry), phases 2 and 3 have the most (resilience; sagas, outbox, idempotency, OAuth2/OIDC).

A. Half a week for phase 0 and one week each for phases 1 to 3: 1.5 / 3 / 3 / 4, 11.5 weeks in total
B. One week per phase: 2 / 3 / 3 / 4, 12 weeks in total
C. Weighted by new concepts: phase 0 +0.5, phase 1 +0.5, phase 2 +1, phase 3 +1.5: 1.5 / 2.5 / 3 / 4.5, 11.5 weeks in total
D. Not yet defined
X. Other (please specify)

[Answer]: C. Weighted by new concepts: phase 0 +0.5, phase 1 +0.5, phase 2 +1, phase 3 +1.5: 1.5 / 2.5 / 3 / 4.5, 11.5 weeks in total

## Consolidated Summary Confirmation

- Neither provider key exists yet; you sign up for Ignav before phase 1 and SerpApi before phase 2.
- Zero spend on providers: stay in the free tiers with caching, WireMock stubs and the quota cut-off. Ignav's 1,000 free requests are a one-time lifetime allowance (its quota guard tracks a lifetime total); SerpApi's 250 searches reset monthly. Revisit only if demos run out.
- 16 GB development machine: Compose profiles per phase or demo, capped memory per Spring Boot container (for example -Xmx384m), and Prometheus, Grafana and Jaeger in an optional observability profile.
- Comfortable with Java, Spring Boot, Angular/TypeScript, SQL, Docker basics, JUnit/Mockito, Jenkins and SonarQube. Less experienced with resilience, sagas, outbox, idempotency, Redis, SNS/SQS, OAuth2/OIDC with Keycloak, Testcontainers, observability, Terraform and AWS.
- The target architecture is not simplified. Every phase has a learning plan: per new concept, a note in docs/learning/ (what, why here, how implemented, how tested), a spike before production code, and key decisions explained in the pull request.
- The repository is public from the start.
- Basic data protection: only the fields a booking needs, no personal data in logs or traces, the demo labelled as test data only; a delete-my-data endpoint is a phase 3 trim candidate.
- No known schedule interruptions.
- Learning time is added on top, weighted by new concepts: phase estimates become 1.5 / 2.5 / 3 / 4.5 weeks (11.5 in total), and the overrun rule (more than one week past the estimate) applies to these new figures.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct
