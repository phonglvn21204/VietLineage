# DB-BASELINE-01 - Implementation and verification report

Verified 2026-10-12. The new PostgreSQL 16 bootstrap applies one consolidated V1.
The existing postgres/V1-V4 upgrade path remains byte-identical and operationally
unapproved for the user's database. No existing database was connected or modified.

## Deliverables

- src/main/resources/db/fresh-baseline/V1__vietlineage_fresh_baseline.sql: one
  generated migration, SHA256 BE141F050002F66D1981A9206289ACBF80B8578B40D2E9D9B0A6FD98950FCE55.
  All four protected source sections are preserved; search_path resets reproduce
  Flyway's inter-file default-schema behavior. Not a hand-rewritten schema.
- docs/db-baseline/legacy-20261012: four byte-exact SQL snapshots and size/SHA256
  manifest. Original db/migration files are not moved, deleted or changed.
- New application-postgres-fresh.yml and FreshPostgresMigrationStrategy:
  explicit combined postgres,postgres-fresh profiles, no old DB URL fallback,
  protected settings/target=1, PG16 and empty/own-lineage checks BEFORE Flyway writes.
  Restart accepts only the same successful one-V1 SQL history and validates checksum.
- Opt-in generator with read-only check, 15 guard/resource unit tests and a guarded
  test-only native schema verification main. Existing test helpers now assert the
  exact history for the selected lineage; no financial/ACL assertion is relaxed.
- Reused guarded runner's -VerifyFreshBaseline mode: schema/refusal/rollback gates,
  real fresh-profile HTTP/restore, H2 fast and BOTH legacy/fresh PG full regressions.
  Legacy/fresh PG case sets must match exactly. See [usage/policy](README.md).

## Actual Results

| Gate | Actual result | Failures / errors / skipped |
|---|---|---|
| Guard/resource unit focused, H2 process | 15/15, BUILD SUCCESS (30.789 s) | 0 / 0 / 0 |
| Same unit focused, PG-configured process | 15/15, BUILD SUCCESS (30.313 s) | 0 / 0 / 0 |
| Native PG16 baseline/safety gate | 11/11 PASS | 0 FAIL |
| H2 fast clean install UTC | 1436/1436, 108 suites, 305 Donation, BUILD SUCCESS (02:37) | 0 / 0 / 0 |
| Legacy V1-V4 PG full clean install UTC | 1520/1520, 119 suites, 344 Donation, BUILD SUCCESS (03:28) | 0 / 0 / 0 |
| Fresh one-V1 PG full clean install UTC | 1520/1520, 119 suites, 344 Donation, BUILD SUCCESS (03:23) | 0 / 0 / 0 |
| Fresh-profile standalone curl | 132/132, 168 HTTP requests | 0 FAIL / BLOCKED |
| Fresh-profile restored curl | 16/16, 16 requests | 0 FAIL / BLOCKED |
| Restored native constraint probes | 10/10 PASS | 0 FAIL |

Focused results repeat in full suites; the PG-configured focused tests are Mockito
unit tests, not 15 database probes. Native/main/curl cases are separate from JUnit.
Do not add repeated runs into a unique-test total. PG full includes unit tests too.
H2 fast excludes 84 postgres-concurrency cases; H2-only 0, both PG case sets equal,
all 11 tagged suites present on fresh PG. No H2 engine anomaly/dependency change.
All Maven XML/log totals match; no unexpected DDL markers in those build logs.

## Eleven Native Cases

1. Immutable legacy V1-V4 reference migrates four SQL versions on an empty owned DB.
2. Consolidated cold start creates 63 app/join tables plus one history table,
   60 sequences, exactly one successful SQL V1 record, all constraints validated.
3. Complete canonical schema equals reference: types/precision/collation/defaults,
   PK/unique/FK/CHECK validation/actions, indexes/keys/predicates, sequences, functions
   and triggers. PostgreSQL parser normalization is reused, not constraint skipping.
4. Own-lineage restart/replay is a no-op with all data/history/sequence fingerprints unchanged.
5. Legacy SQL history is refused, fingerprint unchanged.
6. Nonempty no-history schema is refused before Flyway metadata creation, unchanged.
7. Synthetic BASELINE-1 history is refused, fingerprint unchanged.
8. Nonpublic pgx_business data is refused, marker/history unchanged (not mistaken for pg_*).
9. Function-only database is refused, fingerprint unchanged.
10. Deliberately corrupted checksum in a NEW fake DB is refused without repair or further mutation.
11. Failure appended to a private test classpath copy of V1 rolls back ALL business
    tables/sequences/functions. Flyway's empty metadata table may remain; no repair,
    cleanup or history rewrite is performed to turn this failed fixture into PASS.

There were no failed verification attempts in this task's final runner. The
deliberate checksum/SQL failures are expected fault-injection cases, not a hidden
successful migration or production history manipulation.

## Runtime and Preservation

Actual PG: 16.15 native Windows x64, existing official-distribution binaries,
new owned TEMP initdb/pg_ctl cluster, loopback 127.0.0.1:15442, dedicated trust-auth
test role vl_donation01f. Reference/fault/focused/HTTP/restore/full databases are
new UUID-named fixtures; none is vietlineage_test or localhost:5432/vietlineage.
Owned Tomcat servers use ephemeral loopback ports, not IntelliJ/8080.
Runtime JDBC/server/data_directory, fresh Flyway history and Hibernate validate
passed. Existing/shared teammate/production runtime history is UNKNOWN; local
memory's historical BASELINE-1 evidence is preserved, not re-inventoried here.

HTTP uses three fake register/verify-email/login accounts (200/distinct IDs,
pre-verification 403), mocked mail/bank/proof and no authentication SQL bypass.
Mock upload8/seal8 observe committed reservations on fresh independent physical
connections outside TX; download3 outside TX; shared storage/Twilio/Goong/evidence0.
No real email/SMS/bank/cloud/binary calls or production adapter was enabled.

Custom backup 320256 bytes is readable and restores into another new fake DB.
All 64 public tables, 60 sequences, complete fake financial/notice rows and
canonical schema fingerprints match before/after restored reads/replay and the
10 native SQLSTATE/named-constraint probes. This is not operational/binary DR.

643 source/resource/POM inputs match workspace/snapshot byte hashes. Generator
check and all four archive/source SHA256 comparisons pass. POM and original
application-postgres.yml are unchanged; no business Java, ERD, writer/live target,
IntelliJ or existing migration/history is changed. Only new startup infrastructure,
profile/resource, test tooling and docs/memory are added or adjusted.
Runner exited 0 and stopped the owned cluster; no PID/listener/owned process remains.
Evidence remains access-restricted outside Git:

`%TEMP%\vietlineage-donation01f-baseline-20261012-a1`

## Remaining Gates and Git

This is NOT rollout approval for any existing DB or teammate runtime. Existing
DBs retain their lineage and need exact-history inventory/backup/restore rehearsal
and approved pending migrations. Do not repair/reset/delete V1-V4, automatically
switch profiles or use the fresh baseline on an existing schema. Future changes
after fresh V1 deployment need reviewed migrations for that lineage, not regeneration.

Bank/proof policy, private bucket/binary retention/DR, real calendar/notification
operations, load/multi-process/least-privilege, FE and production rollout remain
separate gates. No claims of full unfiltered H2 or fixing its FK race anomaly.

Branch remains feat/clan-member-onboarding, HEAD dc59abeea929bc4a958d7f6337552a738d505c6c.
Existing dirty Donation work is preserved. No staging/commit/push; research stays
untracked and no research file is in the index.
