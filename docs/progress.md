# Progress and resume notes

The app is a working local demo. The full commercial acceptance checklist remains open. The seven-page PDF is in `docs/specification.pdf`. The companion Markdown file was not present in the attachment or initial workspace.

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

1. Verify `docker compose up --build` on a fresh runner with sufficient disk space. Run CI there, including the browser suite and Testcontainers from a clean checkout. Run Lighthouse and a full WCAG audit; this workspace has no measured Lighthouse score.
2. Use approved Razorpay test credentials for complete sandbox checkout. Add provider refund intents, status polling and a reconciliation job for missing webhooks or ambiguous orders. Review all late captures through the finance queue. The local demo refund works.
3. Expand the starter catalogue model to support separately allocatable hotel room types, activity slots, private/shared vehicle options, and a multi-product trip basket with all-or-nothing component holds. Add supplier contracts, service payables, voucher versions, private storage and independent operations queues.
4. Add account profile editing, promotion/review administration, approved taxes, richer itinerary and option editing, upload validation, policy revisions and typed OpenAPI generation. Replace the lightweight demo UI inputs with the requested form/design libraries where appropriate.
5. Complete external policy, commercial rates and inventory onboarding, production MFA and secret management, full security testing, backup/restore drill, and deployment approval. See `docs/security.md` and `infra/deploy/README.md`.

## Resume

Run from `/workspace/thailand-travel-platform`. Start with `AGENTS.md`, `docs/specification.pdf` and the verification commands in `README.md`. When Docker storage is limited, use the documented host-run applications against the three Compose infrastructure services. Keep the demo realm and database isolated from real users and charges.
