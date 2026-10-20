# CLAN-WEB-OPS-01 - Approval and release checklist

Date: 2026-10-13. This is a review checklist, not a production PASS report.
Operational acceptance is PENDING/NOT TESTED unless independently supported by
approved evidence. Approval of documentation does not authorize deployment.

Limited local policy now recorded in [SHARING-POLICY-01](sharing-policy-01-local-protected.md):
fake PROTECTED/direct loopback, <=60-minute one-exchange code and <=7-day retention
for a NEW staging run. Its original24 SP rows are historical PLANNED cases;
[ENABLE follow-up](sharing-enable-01-verification.md) maps actual scoped control
evidence and remaining partial gates. Local transport limits were separately
approved; activation sign-off is still pending. No production S01-S12 or D01-D08
row is approved or marked PASS. Default503 and current DBs remain untouched.
Later [LOAD01](clan-web-load-01-verification.md) has finite synthetic two-JVM/scale
evidence; it is not representative sustained/real operating acceptance.

[SHARING-RECOVERY-01](sharing-recovery-01-verification.md) adds policy-specific
finite native two-JVM/restart/restore evidence. The user confirmed on2026-10-14
that operator/reviewer/intake are not assigned: tests only, sharing stays closed.
Whole-run artifact removal is still blocked; no operational S01-S12/D01-D08
approval follows from diagnostic or Maven success.

## 1. Approval sheet

| Approval | Current status |
|---|---|
| Existing owner/member ACL, text-only/private-by-default scope | Established product boundary; no permission expansion. |
| Prepare OPS policy/checklist | Authorized in this task; documents only. |
| Real sharing data/retention/backup/proxy/key/limits policy | S01-S12 PENDING in [operating policy](clan-web-ops-01-operating-policy.md). |
| Production sharing policy implementation / emergency closure | NOT IMPLEMENTED by this task; default503 remains. |
| Existing database inventory/backup/copy upgrade/live rollout | D01-D08 NOT AUTHORIZED in this task. No existing DB inspected. |
| FE, private Website media, complete erasure, representative sustained capacity/real topology | Separate scope; NOT accepted from synthetic01E or finite LOAD01 results. LOAD01 two-JVM checks are dated test evidence, not operational approval. |

Approval record must specify revision, responsible approver, date, exact scope,
redacted evidence and review period. Securely hold identities/contacts/keys/content
outside Git. Data-policy approval, application implementation, DB rollout and
frontend/browser acceptance are distinct gates; one does not imply the others.

## 2. Operational acceptance - NOT TESTED

| ID | Scenario | Required assertion / approval mapping |
|---|---|---|
| OPS-S01 | PUBLIC/PROTECTED content review; minors/disputed/private text | S01-S02: explicit review for exact content/audience; no contact/genealogy/media leak or inferred subject consent from owner acknowledgement. |
| OPS-S02 | Expiry/revoke/hide/delete versus purge/hold | S03: restriction does not claim erasure; approved removal handles eligible text/code/grant/legacy data and dependencies without bypassing integrity. |
| OPS-S03 | Restricted backup/restore, revoked data, key recovery | S04: access/encryption/expiry/RPO-RTO evidence; isolated restore starts nonpublic; reapply stops/holds occurring after backup before any reopening. |
| OPS-S04 | Actual proxy chain, spoofed forwarding headers, NAT | S05: approved container/framework peer resolution and TLS; spoofing cannot choose limiter shard/peer; NAT/collision behavior documented. |
| OPS-S05 | Oversized bytes/header/GET body, slow requests/decompression | S06: enforce approved transport bounds before excessive allocation, sanitized errors and no body/secret logging. Parser character checks are insufficient. |
| OPS-S06 | Sustained load/DB contention/shard collision across processes | S07: approved limits and availability on representative data/topology; counters persist across app instances, no unbounded rows or local bypass. Two connections/objects in one JVM are not this test. |
| OPS-S07 | Missing/mismatched/rotated key, restart and recovery | S08: >=32-byte independent key delivered securely, consistent approved instance policy; no output/persistence or silent counter reset; fail-closed transitions demonstrated. |
| OPS-S08 | Lost exchange response, leaked secret, wrong scope | S09: committed use may be consumed; no automatic usage reset; current-owner revoke denies subsequent protected requests; grant never becomes JWT or private-module access. |
| OPS-S09 | Proxy/APM/access logs and technical alerts | S10: secret headers/bodies/digests/PII absent; useful bounded aggregate alerts and restricted incident evidence; no implied guest-read audit trail. |
| OPS-S10 | Real clock drift/window/expiry and DB outage | S11: no early/late access from unsafe clock assumptions; unavailable policy/key/store503, quota429, no fallback; recovery preserves approved counter/state semantics. |
| OPS-S11 | Emergency stop under conflict/inactive owner/DB outage | S02/S12: versioned normal stop works; approved external operator escalation/closure is rehearsed where API cannot stop. No invented admin bypass or silent republish. |
| OPS-S12 | Reviewed real policy and browser/client | S12: policy isolated from test beans, deployment controls explicit; bearer kept out of URLs/analytics, safe text rendering and appropriate storage/escaping; generic denial/header semantics and permission boundaries preserved. |

No row above is marked PASS by a mock policy, SQL digest constraint or owner
attestation. Specific unresolved controls need separately scoped implementation
before staging acceptance, rather than documenting nonexistent capabilities.

## 3. Existing database release worksheet - NOT AUTHORIZED / NOT TESTED

| ID | Stage | Required evidence before proceeding |
|---|---|---|
| D01 | Target/authorization | Explicit target and owner approval via secure channel; runtime identity/version/profile/schema/effective JDBC verified without secrets. No inferred target from Docker UP or health200; no accidental localhost5432/prod fallback. |
| D02 | Read-only inventory | Actual Flyway successful/failed SQL/BASELINE versions/scripts/checksums, canonical schema/constraints/indexes/sequence and legacy conflicts. Shared history UNKNOWN until observed; classify legacy versus exact fresh lineage, do not guess. |
| D03 | Recovery point | Restricted consistent backup and checksum/manifest; demonstrate archive readability and restored-copy access, keys, RPO/RTO/hold treatment. Account for post-backup writes/revokes. No restore over a live DB in rehearsal. |
| D04 | Isolated copy preflight | Authorized nonpublic copy with no real-provider calls; validate history and application compatibility, duplicate Post slugs and other named constraints without exporting PII. Refuse unknown/failed/checksum-drift histories; no repair/baseline/clean/auto-rename/delete to pass. |
| D05 | Upgrade rehearsal | Apply ONLY approved pending legacy migrations throughV7 or exact fresh upgrades throughV4/guardtarget4, never edit old SQL/history. Record each migration commit; failure rollback covers that migration, not prior committed prefix. Compare schema and preserved data. |
| D06 | App/curl/restore tests on copy | Hibernate validate/halt-DDL, correct profile/JDBC and all22 route shapes/ACL/version/publication/digest/expiry/revoke/count; native races/constraints and data-filled restore. Keep default503 unless separately approved staging policy; sanitization and test-only accounts required. |
| D07 | Rollback/cutover plan | Maintenance/quiescence/write handling, named operator/window, tested compatible app rollback versus isolated backup restoration, reconciliation of later writes/revokes/holds. Do not assume schema downgrade or old app compatibility. |
| D08 | Explicit live approval / postchecks | Sign off exact code/policy/migration checksums, staging evidence and window before operator deployment. Verify runtime/history/schema/ACL/default gate/monitoring after; confirm no unexpected exposure. Never restart IntelliJ as an implicit migration authorization. |

Reference: [protected lineages](db-baseline/README.md),
[genealogy upgrade inventory guide](genealogy-schema/README.md),
[sharing schema](clan-web-01d-model-schema-plan.md).
Current fresh runtime requires `postgres,postgres-fresh-upgrade` target4;
bootstrap-only target1 cannot serve the current model. Keep applied V1-V7/freshV1-V4
immutable. An existing BASELINE history is not an empty/new fresh target.

## 4. Existing regression evidence mapping

These are existing tests, not new OPS tests or production approval. Full totals
already include their JUnit cases; do not add focused reruns to those totals.

| Coverage | Evidence |
|---|---|
| Default policy503; PRIVATE still works; invalid JWT401 | `WebsiteSharingGateIntegrationTest.productionPolicyIsClosedWhilePrivatePublicationStillWorks` |
| Secret format/typed expiry/default policy | `WebsiteSharingInputTest.explicitAudienceAndUtcExpiryAreTypedWithoutEnablingProductionPolicy` and other input tests |
| Website owner/member/version/publication/count | `WebsiteIntegrationTest` |
| Post review/lifecycle/audience/version/projection | `PostIntegrationTest` |
| Mock sharing/grant/expiry/limiter/revoke | `WebsiteSharingIntegrationTest` |
| Native exchange/visibility races and read authority revocation | `WebsiteSharingPostgresConcurrencyTest`, `WebsiteAuthorityRevocationPostgresTest` - PostgreSQL only |
| Profile privacy regression | `AuthSecurityIntegrationTest`, `Auth01UserPrivacyIntegrationTest` |
| Standalone/data-filled restore/native constraints | [01E verification report](clan-web-01e-verification-report.md), test-only opt-in harness/runner |

Historical01E, 2026-10-13: H2 fast1617, PostgreSQL16.15 legacy/fresh1749 each,
Website curl124/22 routes, restored reads14, default policy5, native restored SQL4,
H2 UTC+7 91 PASS. These are dated synthetic/mock executions, not reruns in this
OPS task, legal/data-policy sign-off, binary backup, live deployment or load SLA.

## 5. This documentation task's verification

Actual run: 2026-10-13, Java17 / Maven3.9.9, JVM UTC, halt-on-DDL-error.
No new tests, production implementation, migration, POM or config were introduced.
An access-restricted new TEMP snapshot copied only pom.xml/src, not .env,
research or workspace target. All719 source/resource/POM inputs were byte-identical
before/snapshot/after; Git HEAD/branch/status matched during execution. Provider
overrides/secrets were cleared only in the child process; fixtures use mocks.
No PostgreSQL cluster or HTTP backend was started by this runner.

| Run | Suites | Actual tests | Website subset | Fail / Error / Skip | Build / time |
|---|---:|---:|---:|---|---|
| Focused Website + AUTH/privacy | 7 | 115/115 PASS | 91 | 0/0/0 | SUCCESS / 04:51 |
| Full H2 fast clean install UTC | 117 | 1617/1617 PASS | 159 | 0/0/0 | SUCCESS / 06:16 |
| PostgreSQL/native race/standalone curl | - | NOT RERUN | - | - | Historical01E remains separate |
| Real sharing/proxy/key rotation/purge/live rollout | - | NOT TESTED / NOT APPROVED | - | - | NO-GO |

Focused selection: `WebsiteIntegrationTest`, `PostIntegrationTest`,
`WebsiteSharingInputTest`, `WebsiteSharingIntegrationTest`,
`WebsiteSharingGateIntegrationTest`, `AuthSecurityIntegrationTest`,
`Auth01UserPrivacyIntegrationTest`. These115 repeated cases are not added to1617.
Full command is `mvn clean install "-Duser.timezone=UTC"` with the explicit
`-DexcludedGroups=postgres-concurrency`, halt-DDL and mock-test safety flags.
All17 native-tagged suites are absent from H2 XML, not counted as PASS/skipped.
XML and Maven summaries match; unexpected DDL markers are zero. H2 compatibility
mode does not establish PostgreSQL behavior or fix the known H2 FK engine anomaly.

Evidence: `%TEMP%/vietlineage-websiteops01-20261013-56e4ec51ce5949f580802ee64b2528ba`
contains private logs, focused/full XML and `verification-summary.json`.
Runner completed with exit0. Document ASCII/whitespace/local-link checks passed:
11 relative links,12 unique policy decisions,12 operational checks and8 rollout
checks; both exact test-method references in the mapping resolve in source.

This task changes only these two OPS documents and memory.md; inherited dirty work
is preserved. Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c`, zero staged/commit/push.
Research remains untracked. No existing DB15433/5432, backend8080, IntelliJ,
real provider, policy activation or migration application was used in this task.

## 6. Final go/no-go

- Real sharing: NO-GO; default503 `WEBSITE_SHARING_UNAVAILABLE` remains.
- Existing DB rollout/proxy changes/restart: NO-GO in this task.
- Current-authorized PRIVATE workflow and test-only mocked development: permitted
  within existing ACL; no provider activation or broader release certification.
- Review S01-S12 first; approve and implement missing controls in separate scope,
  then staging/native/multiprocess/load/browser and D01-D08 before live rollout.
