# 08 - Infrastructure and deployment

## Local environment

Everything runs with Docker Compose (in `infra/docker-compose/`):

```
docker compose up -d                 # infrastructure (databases, Redis, Keycloak, LocalStack, observability)
docker compose --profile apps up -d  # plus every microservice
```

| Local component | AWS equivalent |
| --- | --- |
| PostgreSQL (container) | Amazon RDS for PostgreSQL |
| Redis (container) | Amazon ElastiCache (Redis/Valkey) |
| LocalStack (SNS, SQS, Secrets Manager) | SNS, SQS, Secrets Manager |
| Keycloak | Amazon Cognito |
| Mailpit | Amazon SES |
| Prometheus, Grafana and Jaeger | CloudWatch and X-Ray |
| `docker compose` | ECS Fargate and an Application Load Balancer |
| `ng serve` | S3 and CloudFront |

Provider API keys live in a local `.env` file (excluded by `.gitignore`); the repository only contains `.env.example`.

## AWS

```mermaid
flowchart LR
  U[User] --> CF[CloudFront]
  CF --> S3[(S3<br/>Angular)]
  CF --> ALB[Application Load Balancer]
  ALB --> GW[ECS Fargate<br/>api-gateway]
  GW --> SVC[ECS Fargate<br/>other services<br/>Service Connect]
  SVC --> RDS[(RDS PostgreSQL)]
  SVC --> EC[(ElastiCache)]
  SVC --> SNS[[SNS]] --> SQS[[SQS + DLQ]]
  SVC --> SM[Secrets Manager]
  U -. sign-in .-> COG[Cognito]
  SVC --> CW[CloudWatch / X-Ray]
```

- Infrastructure as code with **Terraform** (`infra/terraform/`), one module per component and a `demo` environment.
- Container images in **ECR**, one per service.
- Service-to-service communication through **ECS Service Connect**.

## Cost control

A personal project does not need to run around the clock.

- **AWS Budgets** alert configured from day one.
- The `demo` environment can be stopped: `desired_count = 0` on ECS services and RDS stopped when not in use.
- Avoid NAT Gateways (high fixed cost): use VPC endpoints, or public subnets with strict security groups for the demo environment.
- A single small RDS instance hosting several databases, and a single ElastiCache node.
- `terraform destroy` after each test session when the demo does not need to stay up.

## CI/CD (GitHub Actions)

| Workflow | Trigger | Steps |
| --- | --- | --- |
| `ci-<service>.yml` | Pull requests and pushes that touch `services/<service>/**` | Build, tests, coverage, static analysis, secret scanning |
| `ci-frontend.yml` | Changes under `frontend/**` | Lint, tests, build |
| `e2e.yml` | Pull requests to `main` | Starts the stack with Compose and runs Playwright |
| `deploy.yml` | `v*` tags or manual dispatch | Images to ECR, `terraform apply`, deployment to ECS and S3 |

AWS credentials in GitHub Actions use **OIDC** (no long-lived access keys).
