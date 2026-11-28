# Progress and resume notes

The app is a working local demo. The full commercial acceptance checklist remains open. The seven-page PDF remains in the private task workspace. The companion Markdown file was not present in the attachment or initial workspace.

## Production hardening update

- GitHub Actions built the full Compose stack and passed the browser suite after pinning a runner supported by Playwright. The npm audit passed after updating Zod and Vitest. CI now checks future web dependency advisories.
- Razorpay sandbox orders can be recovered by receipt, and pending payments can be checked independently of webhooks. Staff can submit transactional, idempotent refund intents. The worker reconciles them without retrying an ambiguous write.
- Staging requires HTTPS identity endpoints, certificate-verified PostgreSQL, separate session and database credentials, and a database without local demo seed history. Its environment template and rehearsal instructions are in `infra/deploy`.
- The hardening pass passed 26 Java tests, the JaCoCo gates, and 10 web tests. A clean CI run exposed an intermittent Maven wrapper JAR bootstrap failure. The wrapper now downloads the pinned Maven distribution directly and verifies its checksum.
- A real Razorpay sandbox walkthrough, production merchant setup and AWS deployment remain unverified. The production profile currently keeps payments disabled.

## Milestones

| Phase | Implemented |
|---|---|
| Foundation | Java 21, Spring Boot, PostgreSQL, Flyway, Keycloak PKCE, Next.js, lockfiles, Maven wrapper, health, Compose and CI |
| Catalogue | Five destinations, eight packages, ten activities, six fictional hotels, five transfers, three demo suppliers, SSR lists and details, URL filters, staff editing and dated stock |
| Pricing and quotes | Integer minor-unit quotes, child bands, room nights, vehicle capacity, season priorities, supplier THB/INR rates and markup, FX snapshot, quote revisions, custom enquiries and account offers |
| Booking and payments | Quote acceptance, transactional dated holds with expiry, idempotent reservation, checkout with deposit and balance, signed demo gateway, Razorpay sandbox order and webhook adapter, cancellation and demo refunds |
| Operations | Staff supplier offers, pickups, PDF vouchers, demo confirmation mail outbox, financial totals and redacted audit events |
| Hardening | Owner-scoped endpoints, staff roles, issuer/audience validation, same-origin write checks, canonical URLs, sitemap/robots, backend/frontend/browser tests, responsive audit and AWS deployment outline |

## Verification

- Reference audit used REA 6.10.1 on three public scripts and captured both site layouts at 1440, 1024, 768 and 390 CSS pixels. See `docs/reference-audit.md`.
- `./mvnw verify` passed 19 Java tests and the 80% line / 70% branch JaCoCo gate. A fresh coverage run measured 94.7% line and 76.8% branch coverage across the configured pricing, booking and payment packages. These runs used the test suite's dedicated PostgreSQL override against the Compose-managed PostgreSQL 17 server. They exercised five Flyway migrations, quotes and FX, customer isolation, supplier offers, payment reconciliation, late/duplicate events, and refund limits.
- Frontend `npm run lint`, `npm run typecheck`, `npm test` and `npm run build` passed. Vitest ran 3 tests.
- Playwright passed all four scenarios against the host-run stack: mobile search, instant failed-payment retry and deposit/balance with cancellation/refund, on-request offer and guest enquiry, and concurrent last-capacity reservations with ownership isolation.
- `docker compose --env-file .env.example config --quiet` passed. PostgreSQL, Keycloak and Mailpit containers started. The full app-image build was blocked during Docker base-layer extraction with `no space left on device`. The Java and Next.js host builds ran against those Compose services. API readiness returned `UP`.
- Testcontainers found Docker, but Docker could not create a second PostgreSQL container due to the same filesystem capacity error. The dedicated PostgreSQL override ran the integration tests successfully on the existing container. OpenAPI 3.1 generated 48 paths and is exported to `docs/openapi.json`.
- Razorpay unit tests use mocked HTTP responses and verify order, signature and reconciliation checks. No Razorpay credentials or external payment calls were used.

## Remaining work in order

1. Run Lighthouse and a full WCAG audit in an environment with browser tooling. This workspace has no measured Lighthouse score. Rehearse staging with separate HTTPS Keycloak and TLS PostgreSQL services.
2. Use approved Razorpay test credentials for a complete sandbox checkout, late-capture and refund rehearsal. Review all pending and late captures through the finance queue. Configure and verify a live merchant account before enabling any production payments.
3. Expand the starter catalogue model to support separately allocatable hotel room types, activity slots, private/shared vehicle options, and a multi-product trip basket with all-or-nothing component holds. Add supplier contracts, service payables, voucher versions, private storage and independent operations queues.
4. Add account profile editing, promotion/review administration, approved taxes, richer itinerary and option editing, upload validation, policy revisions and typed OpenAPI generation. Replace the lightweight demo UI inputs with the requested form/design libraries where appropriate.
5. Complete external policy, commercial rates and inventory onboarding, production MFA and secret management, full security testing, backup/restore drill, and deployment approval. See `docs/security.md` and `infra/deploy/README.md`.

## Resume

Start with `AGENTS.md` and the verification commands in `README.md`. When Docker storage is limited, use the documented host-run applications against the three Compose infrastructure services. Keep the demo realm and database isolated from real users and charges.
