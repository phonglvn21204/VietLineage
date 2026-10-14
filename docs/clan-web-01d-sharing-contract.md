# CLAN-WEB-01D - Sharing contract

Approved scope (2026-10-13): new legacy V7/fresh V4, owned PostgreSQL 16 TEMP only. Existing migrations remain immutable. No existing database rollout, frontend, external provider, commit or push.

## Routes

Owner: POST/GET `/api/v1/clans/{clanId}/website/access-codes`, POST `.../access-codes/{codeId}/revoke`. Create returns the code once with metadata; list/revoke never return plaintext or digest. Revoke requires the code version. Codes require a published PROTECTED site, explicit expiry (default 7 days, maximum 30 days) and maxUses 1..1000.

Guest: GET `/api/v1/public/clan-websites/{websiteSlug}`, GET `.../posts`, GET `.../posts/{postSlug}`, POST `.../access`. Exchange accepts only JSON `code`, returns a random opaque accessToken once and expiresAt. Protected reads use `X-Website-Access-Token`, never query strings/cookies. PUBLIC reads require current publication approval, PROTECTED reads additionally require a live grant/code. Invalid supplied Authorization returns 401, not anonymous fallback. Missing/private/unpublished/revoked/expired/wrong-scope access returns uniform 404 when policy is approved. Responses always no-store/no-referrer.

## Invariants

256-bit SecureRandom secrets, SHA-256 digest only. Legacy plaintext/LocalDateTime expiry/notes/logs remain unchanged, but are never trusted for issuance or read authorization. Grant expiry <= code expiry and <=15 minutes. Issuance increments usedCount atomically with grant and minimal audit; failed exchange does not consume a code use. Lost successful response still consumes a use; no replay or exactly-once response guarantee.

Every guest query checks current ACTIVE owner, publication provenance, audience/access epochs, code issuer, revocation and Instant expiry. Page/count share the predicate. Publication only projects existing text DTOs, never private genealogy, contacts, roles, media URL or access logs. Disclosure acknowledgement is not subject consent or automatic PII scrubbing.

Changing visibility requires an unpublished site; increments both epochs and hides/version-bumps published Posts in the same transaction. Unpublish increments access epoch. Old approvals/grants do not survive these operations. Authenticated owner/ACTIVE members retain existing content access across audiences.

## Operational Gate

The default policy always returns 503 for sharing/issuance/non-PRIVATE publication. No environment toggle enables a fake policy. Tests replace the policy explicitly. Stop/unpublish/revoke/change back to PRIVATE remain possible. Retention, backup access, trusted proxy configuration, transport body limits and production thresholds are NOT APPROVED.

The limiter runs in an independent committed DB transaction before any website/code lookup, on all four guest routes. Fixed 129 rows: one global and 128 peer shards, HMAC of servlet remote address with a policy-provided independent in-memory secret. No IP, per-peer hash, user agent or secret is persisted. Forwarded headers are ignored. Test defaults: 60-second windows, 500 global /30 per shard, no unbounded slug/IP allocation. Collisions/NAT can throttle unrelated peers; this is a conservative application limiter, not infrastructure DDoS protection or an approved production SLA. Missing rows/DB/key/policy fail closed 503; exceeded quota 429. No local fallback.

Readers may finish a request authorized before a concurrent revocation commits; subsequent requests must recheck. Future owner-transfer writers must follow user->clan->website lock/invalidation protocol; direct DBA mutation is outside this guarantee. Expiry does not erase retained records or backups. Website curl/restore of Website rows and real operational approval remain 01E.
