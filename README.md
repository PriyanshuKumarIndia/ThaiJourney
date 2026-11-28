# ThaiJourney

ThaiJourney is a Thailand-first travel booking demo for Indian travellers. It uses Next.js App Router, TypeScript, Java 21, Spring Boot, PostgreSQL, Flyway and Keycloak.

## Start locally

With Docker and Compose installed, from the repository root:

```sh
cp .env.example .env
docker compose config --quiet
docker compose up --build -d
```

Open the storefront at http://localhost:3000, staff workspace at http://localhost:3000/admin/dashboard, Keycloak at http://localhost:8180, API readiness at http://localhost:8089/actuator/health/readiness, OpenAPI at http://localhost:8089/v3/api-docs and Mailpit at http://localhost:8025.

Only the local Keycloak realm defines these demo users. Both use `ThaiJourney-local-2026`.

| Username | Role | Use |
|---|---|---|
| traveller | CUSTOMER | Quotes, checkout, vouchers and cancellation |
| staff | ADMIN | Catalogue, seasonal pricing, suppliers, stock, offers, pickups, finance and audit |

Choose a date 35 days in the future and the Bangkok & Pattaya Escape for instant booking. Check your price, create a quote, enter two fictional names and accept the demo terms. In checkout, start a demo payment and simulate success or failure. Pay the balance from the confirmed booking. For supplier confirmation, request Krabi & Phuket Discovery, issue an offer with a fictional supplier reference from the staff quotes queue, then return to the customer account to accept the offer. Krabi Short Break has zero demo capacity. Payment and supplier statuses are shown separately.

Demo catalogue loading requires `DEMO_SEED_LOCATIONS=,classpath:db/demo` on the initial demo database. Keep demo data and the local realm in a separate database and identity provider from any real deployment. The default API payment mode is disabled. To enable Razorpay test checkout instead of the simulator, use `PAYMENT_MODE=razorpay-sandbox`, a test key ID and secret, and a webhook secret. Configure the provider to sign `payment.captured` and `payment.failed` events for `/api/v1/webhooks/payments/razorpay` on an authorized development endpoint. The API verifies payment details with the provider before updating a booking. See the progress document for verification and provider limitations.

### Run without app containers

This executes the same applications against the Compose-managed Postgres, Keycloak and Mailpit. Requires Java 21 JDK, Node 24 and npm.

```sh
docker compose up -d postgres keycloak mail
cd apps/api
./mvnw package
DATABASE_PASSWORD=local-only-change-me SEED_LOCATIONS=,classpath:db/demo PAYMENT_MODE=demo DEMO_PAYMENT_SECRET=local-demo-webhook-secret-at-least-32-characters DEMO_MAIL_ENABLED=true java -jar target/thaijourney-0.1.0.jar
```

In a separate terminal at the repository root:

```sh
cd apps/web
npm ci
npm run build
SESSION_SECRET=local-demo-session-secret-at-least-32-characters npm start
```

### Verification commands

```sh
docker compose config --quiet
(cd apps/api && ./mvnw verify)
(cd apps/web && npm ci && npm run lint && npm run typecheck && npm test && npm run build)
(cd apps/web && npx playwright install chromium && npx playwright test)
```

The Playwright suite requires the seeded stack with its local demo users. For an existing compatible Chromium installation, set `PLAYWRIGHT_CHROMIUM_EXECUTABLE`. See [progress and remaining work](docs/progress.md) for executed results.

## Project documentation

- [Reference audit](docs/reference-audit.md) and [implementation sequence](docs/implementation-plan.md). The supplied specification PDF remains in the private task workspace.
- [Architecture decisions](docs/decisions.md), [ERD](docs/erd.mmd), [OpenAPI](docs/openapi.json), [booking state machine](docs/booking-state-machine.md), [pricing](docs/pricing.md) and [security](docs/security.md)
- [Deployment and production checklist](infra/deploy/README.md) and [image provenance](docs/assets.md)
