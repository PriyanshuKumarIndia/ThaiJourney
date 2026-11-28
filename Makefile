.PHONY: config demo verify e2e

config:
	docker compose --env-file .env.example config --quiet

demo: config
	docker compose --env-file .env.example up --build -d

verify:
	cd apps/api && ./mvnw verify
	cd apps/web && npm run lint && npm run typecheck && npm test && npm run build

e2e:
	cd apps/web && npx playwright test
