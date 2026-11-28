# Local security and reliability

The local Keycloak realm requires PKCE and uses only test credentials. Spring verifies issuer and API audience. Checkout and voucher queries are scoped by OIDC subject. Staff actions have explicit role boundaries. The frontend proxy verifies the Origin of browser writes before forwarding. Access tokens are kept in an AES-GCM encrypted HttpOnly cookie. Sensitive booking views are excluded from indexing. The API offers an unsigned payment simulation only through an authenticated booking owner's request; that route constructs a signed event internally and runs the same verifier as the webhook.

Provider events are deduplicated, booking mutations use database locks, and quote/hold expiry runs on the server. The Mailpit demo uses a leased outbox with bounded retry delay and at-least-once delivery. A worker crash after SMTP accepts a message can deliver a duplicate. Payment events that require attention remain visible in staff finance views.

Before commercial launch, add infrastructure-enforced request quotas, administrator MFA, secret rotation, CSP tailored to the hosted checkout, HSTS at ingress, formal privacy retention/deletion, malware scanning for uploads, role and tenant review, backup and restore tests, and an incident response drill. Use an application DB user with only runtime privileges and a separate migration identity.
