# AWS deployment outline

Production deployment requires an explicit approval and a separate production configuration. Use ECS/Fargate with a Next.js task and a Spring Boot task, an HTTPS ALB, private RDS PostgreSQL, S3 for assets and vouchers when storage adapters are implemented, and CloudFront for public media. Route browser origin traffic through Next.js and the signed Razorpay provider webhook directly to Spring. Use ACM for certificates, Secrets Manager for environment secrets, private database subnets, a task execution role and a narrower application role.

Run Flyway as a one-off task before switching service traffic. Require migration tests on a production-like copy, a snapshot, an application rollback procedure and forward repair migrations for incompatible schema changes. Export and restore a test database before launch. Use CloudWatch for structured app logs and alerts on health, payment review, expired holds and supplier queues. Production costs depend on region, RDS size, NAT design, task minimums and traffic. Estimate with the AWS Pricing Calculator before approval.

## Launch checklist

- Approve brand, media clearances, legal entity and published policies.
- Use verified inventory, supplier agreements and reviewed INR pricing with approved GST/TCS handling.
- Validate merchant eligibility, webhook routing and refund/reconciliation tests.
- Configure secure production OIDC, administrator MFA, rate limits, monitoring, audit retention and PII deletion.
- Verify clean container launch, backup/restore, dependency scanning, payment and security tests on staging.
- Obtain approval before any actual provisioning or charging.
