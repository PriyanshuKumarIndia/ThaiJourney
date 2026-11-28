# AWS deployment outline

Production deployment requires an explicit approval and a separate production configuration. Use ECS/Fargate with a Next.js task and a Spring Boot task, an HTTPS ALB, private RDS PostgreSQL, S3 for assets and vouchers when storage adapters are implemented, and CloudFront for public media. Route browser origin traffic through Next.js and the signed Razorpay provider webhook directly to Spring. Use ACM for certificates, Secrets Manager for environment secrets, private database subnets, a task execution role and a narrower application role.

Run Flyway as a one-off task before switching service traffic. Require migration tests on a production-like copy, a snapshot, an application rollback procedure and forward repair migrations for incompatible schema changes. Export and restore a test database before launch. Use CloudWatch for structured app logs and alerts on health, payment review, expired holds and supplier queues. Production costs depend on region, RDS size, NAT design, task minimums and traffic. Estimate with the AWS Pricing Calculator before approval.

## Staging rehearsal

Use a dedicated TLS PostgreSQL database and HTTPS Keycloak realm. Configure a public `thaijourney-web` PKCE client with the staging callback URL and an access-token audience of `thaijourney-api`. Assign staff roles through the realm and enforce staff MFA there. Keep all staging and future production databases and provider accounts separate. The staging API refuses a database with recorded local demo seed history.

Copy `infra/deploy/staging.env.example` to a gitignored `.env.staging`. Fill it from your secret manager and configure TLS trust in the containers for the database and IdP certificates. Apply the SQL migrations from the API's `db/migration` resource directory in order using Flyway and a dedicated migration role. Keep the runtime role limited to application table access and read-only access to the Flyway history table.

```sh
docker compose --env-file .env.staging -f compose.staging.yaml config --quiet
docker compose --env-file .env.staging -f compose.staging.yaml up --build -d
```

Terminate TLS at a reverse proxy. Route the storefront to port 13000 and, for verified Razorpay sandbox integration, route only `POST /api/v1/webhooks/payments/razorpay` to port 18089. Limit webhook bodies to 32 KiB at ingress. Keep direct API and actuator access private. Check readiness with `curl -fsS http://127.0.0.1:18089/actuator/health/readiness` and run a signed webhook, order recovery and refund rehearsal in the sandbox.

Refund requests reserve the amount in PostgreSQL before contacting Razorpay. Retain the same UUID `Idempotency-Key` when retrying a staff request. If the provider request times out, use the stored receipt in the Razorpay dashboard and reconcile its result. The worker uses GET requests for pending refund and payment recovery, and an ambiguous refund is never submitted a second time automatically. Escalate aged pending entries to finance. Staging currently supports test keys only. Production profile allows payments to remain disabled while the infrastructure is rehearsed.

## Launch checklist

- Approve brand, media clearances, legal entity and published policies.
- Use verified inventory, supplier agreements and reviewed INR pricing with approved GST/TCS handling.
- Validate merchant eligibility, webhook routing and refund/reconciliation tests.
- Configure secure production OIDC, administrator MFA, rate limits, monitoring, audit retention and PII deletion.
- Verify clean container launch, backup/restore, dependency scanning, payment and security tests on staging.
- Obtain approval before any actual provisioning or charging.
