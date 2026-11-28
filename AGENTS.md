# ThaiJourney implementation rules

Use the attached Thailand Travel Platform implementation contract. Follow the milestones in docs/implementation-plan.md and update docs/progress.md with commands, results and remaining work.

Keep monetary values in INR minor units at API boundaries. Calculate quotes on the server, snapshot accepted terms, and serialize stock adjustments in PostgreSQL. Keep booking, fulfilment and payment states separate. Protect customer resources by OIDC subject and staff actions by role. Never trust a browser redirect for payment confirmation.

Use fictional, identified demo data. Original visual identity only. Do not deploy, provision paid resources, or process real money without approval.
