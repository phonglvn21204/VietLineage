# CLAN-WEB-01D - Schema plan

Approved: V7 legacy / fresh V4 with byte-identical payload, guarded fresh upgrade target 4. V1-V6 and fresh V1-V3 are not rewritten. Only owned TEMP databases may be used for verification.

AccessCode adds version, trustedIssuance=false, digest, issuedAt/validUntil Instant, issuing owner ID, audience/access epochs. The old code becomes nullable; its unique constraint and all existing values remain. No legacy timezone conversion or invented approval. Trusted issuance requires no plaintext or legacy expiry, bounded uses and <=30-day duration. Named digest unique, scope unique and issuer FK protect modern records.

WebsiteAccessGrant stores website/code scope, unique token digest, issuedAt/expiresAt and epochs. Named composite FK enforces same website; no cascade deletion. Duration <=15 minutes; service also bounds by code expiry. Neither table stores raw new secret.

WebsiteAccessBudget contains exactly the migration-seeded row IDs 0..128, with windowStart and attempt count. CHECK prevents additional IDs. Both limiter locks are scalar before hydration/refresh, global before shard. Code/grant commands lock owner->clan->website->code, serialize with publication/revocation, then append minimal audit in the same transaction. Independent limiter transaction precedes these locks.

Tests must distinguish H2 create-drop from real PostgreSQL constraints, validate cold legacy/fresh equivalence, replay, legacy preservation, unsafe target/checksum refusal, TTL/uniqueness/composite FK, commit/rollback and concurrent issuance. No existing DB mutation or operational acceptance inferred from TEMP tests.
