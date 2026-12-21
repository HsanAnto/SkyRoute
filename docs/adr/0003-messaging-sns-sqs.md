# ADR 0003 - Messaging with SNS and SQS

**Status:** Accepted
**Date:** 2026-12-20

## Context
Asynchronous communication is needed for notifications, alerts and payment events. Options considered: Kafka (or Amazon MSK), RabbitMQ (or Amazon MQ), and SNS with SQS.

## Decision
Use **SNS** for publishing and **SQS** for consuming (one queue per consumer, with a dead-letter queue). Use **LocalStack** locally. Integrate through Spring Cloud AWS.

## Consequences
- Positive: managed, low-cost services on AWS with no cluster to operate.
- Positive: aligned with the AWS Certified Developer - Associate exam scope.
- Negative: no event replay or global ordering as in Kafka; neither is required for this domain.
- Negative: at-least-once delivery, so consumers must be idempotent.
