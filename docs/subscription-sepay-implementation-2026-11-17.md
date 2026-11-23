# SePay subscription work in progress — 17/11/2026

## Database history confirmed by user

The reported V21 applied checksum `-329689700` exactly matches the preserved
`committee_term_lifecycle` script. Resolved checksum `-215332102` is the upstream
SePay Bank Hub script. They are different migrations, not line-ending variants.
Never repair, delete history, or apply canonical V21 to this database.

Use profiles `postgres,postgres-committee-local` for this lineage, with
Flyway location `classpath:db/committee-local-migration`. Existing V1–V20 are
copied unchanged; V21 retains the original committee SQL. Subsequent versions:
V22 Bank Hub, V23 sandbox refunds, V24 event finance, V25 sandbox payments,
V26 subscription SePay. Explicit environment overrides of Flyway locations or
target take precedence over profiles and must match this lineage.

This prepares source/configuration only. No database migration or restart was
performed. Back up the actual database and rehearse its upgrade before rollout.

Repeated checksum error on 17/11: the existing IntelliJ `VietLineageApplication`
configuration still had profile `postgres` and enabled EnvFile `.env`. Updated
the ignored `.env` with explicit committee Flyway location/target26 and validation
guards, preserving all unrelated values. Backup is under ignored
`target/local-config-backup-committee-20261117`. A Spring ConfigData/Binder test
verifies these environment settings override the old postgres-only profile.
No database migration or application restart was performed.

## Implementation checkpoint

Subscription uses ordinary SePay Webhooks, not SePay Bank Hub. The subscription
validator reads camelCase fields (`id`, `accountNumber`, `transferAmount`,
`transferType` in/out, `transactionDate` in Vietnam local time). Donation keeps
its separate Bank Hub snake_case protocol and configuration. The body reader,
QR helper, recipient snapshots, durable inbox, retry worker and shared entitlement
settlement remain reusable. Historical VNPay orders keep their callback.

The existing immutable V26 SQL is unchanged. Its legacy `bank_account_xid`
column stores the internal namespace `SEPAY_WEBHOOK` for ordinary webhook events
and new subscription orders; no provider XID is requested. Deduplication is by
environment and SePay transaction `id`, even if a replay changes the account.
Previously created Bank Hub subscription orders are not converted silently;
create a new checkout after switching the integration.

## Ordinary webhook configuration

```dotenv
SUBSCRIPTION_PAYMENT_PROVIDER=SEPAY
SUBSCRIPTION_SEPAY_ENABLED=true
SUBSCRIPTION_SEPAY_ENVIRONMENT=SANDBOX
SUBSCRIPTION_SEPAY_IPN_API_KEY=<same key configured on the SePay webhook>
SUBSCRIPTION_SEPAY_BANK_CODE=MB
SUBSCRIPTION_SEPAY_ACCOUNT_NUMBER=<platform receiving account>
SUBSCRIPTION_SEPAY_HOLDER_NAME=<account holder>
SUBSCRIPTION_SEPAY_VIRTUAL_ACCOUNT=
SUBSCRIPTION_SEPAY_WORKER_ENABLED=true
```

Use `SANDBOX` with SePay Test Mode and `LIVE` with real transactions. These are
local namespaces, not Bank Hub endpoints; this setting does not switch SePay's
dashboard mode. Use separate deployments/databases and webhook keys for test
and live so simulated receipts cannot activate live subscriptions.

In SePay Webhooks select the platform receiving bank account, incoming
transactions, JSON content type and API Key authentication. Use the same key in
`SUBSCRIPTION_SEPAY_IPN_API_KEY` (not an API access token or donation IPN key).
Endpoint: `POST /api/v1/subscriptions/payments/sepay/ipn` with
`Authorization: Apikey <key>`; successful admission returns `{"success":true}`.
The order reference `VLS` + 16 hexadecimal characters must be present in the
transfer memo; nullable `code` is supported because the receiver also reads
`content`. No client ID, client secret, company XID or bank account XID is needed.
VA is optional and must match the receiving setup if configured.

For local testing run `cloudflared tunnel --url http://localhost:8080` and append
the endpoint path to the generated HTTPS origin. Restart BE after configuration
or code changes; keep both BE and tunnel running and update the webhook URL
when the temporary hostname changes.

Provider references:
- https://developer.sepay.vn/vi/sepay-webhooks/tich-hop-webhook
- https://developer.sepay.vn/vi/sepay-webhooks/xac-thuc

Configuration names are in application.yml under app.subscription.sepay.
Never use a clan donation bank account for platform subscription receipts.
Provider polling/reconciliation for missed subscription webhooks and frontend QR
integration are not yet implemented. Incoming stored events retry automatically.

Migration baseline build before SePay code: 2696/2696 PASS. First focused SePay
run: 157 tests, 156 pass, 1 failure from a test supplying subsecond expiry to a
second-precision provider parser. Fixture corrected; verification pending.
Final focused clean install: 158/158 PASS, including the exact user-reported
committee V21 checksum and 19 subscription SePay cases. Native PostgreSQL tests have been added but not executed yet. Frontend checkout
is G:/fpt/ky 9/VietLineage---FrontEnd; inspected only, no edits yet.

Ordinary webhook correction verified: JDK21 focused `mvn clean install` passed
175/175 tests (subscription webhook integration/validator, legacy VNPay,
donation IPN/body and migration history). Log: `target/subscription-webhook-build.log`.
No full-suite/native PostgreSQL run, real provider delivery or backend restart
was performed in this correction. No migration SQL was modified.
