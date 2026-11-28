# Architecture decisions

Next.js App Router renders the storefront. Its server proxies same-origin API calls and exchanges Keycloak authorization codes using PKCE. Sessions use a short-lived, encrypted HttpOnly cookie and never expose the access token to client JavaScript. Spring Boot 3.5.11 is pinned alongside Springdoc 2.8.16 on Java 21. Spring Boot owns business rules and PostgreSQL owns durable state. Use Spring JDBC for explicit transactional SQL, ordered inventory locks and conditional row updates. Spring Security validates issuer, expiry, audience and role claims.

Demo data and a local signed payment adapter allow offline commercial workflow testing. Redis is unnecessary for correctness. Eventual AWS topology is an ALB with web and API services on ECS, private RDS and object storage on S3. Use Secrets Manager and managed TLS. This repository does not provision resources.
