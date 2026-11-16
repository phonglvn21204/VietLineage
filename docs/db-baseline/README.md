# DB-BASELINE-01 - One V1 for new PostgreSQL 16 databases

> **Hợp nhất 15/11/2026:** mặc định theo lịch sử Git của nhóm, legacy target23/fresh target19. DB local đã có V18 SePay/V19 refund/V20 Event Finance dùng profile riêng `postgres-donation-local` (đặt cuối), legacy target23/fresh target20. Các lệnh/số version lịch sử bên dưới phải đối chiếu [hướng dẫn hai lịch sử migration](../git-sync-2026-11-15.md) trước khi chạy; không đổi checksum hoặc repair.

## Two Protected Lineages

| Target | Active profiles | Flyway location | Applied versions |
|---|---|---|---|
| Existing SQL/BASELINE history | postgres | classpath:db/migration | Original immutable V1-V4, subject to separate rollout approval |
| New, empty PostgreSQL 16 DB | postgres,postgres-fresh | classpath:db/fresh-baseline | One V1__vietlineage_fresh_baseline.sql |

**CLAN-WEB-01B update, 12/10/2026:** the table above describes the protected
bootstrap lineages, not the complete schema required by the newer Website model.
The original chain now has incremental `V5__clan_website_foundation.sql`; the
immutable fresh V1 has an equivalent `V2__clan_website_foundation.sql` under
`db/fresh-upgrades`. The user approved implementation/testing on new owned TEMP
databases only, NOT deployment to an existing database.

**CLAN-WEB-01C update:** the user separately approved Post V6 for the legacy
lineage and equivalent fresh V3, with guarded target=3, on new owned TEMP test
databases only. V1-V5 and fresh V1-V2 remain immutable. Duplicate legacy non-null
Post slugs within one website refuse the upgrade atomically; no content is
renamed/deleted to make migration pass. See the
[Post schema plan](../clan-web-01c-model-schema-plan.md).

**CLAN-WEB-01D update (13/10/2026):** sharing adds approved legacy V7/fresh V4
and guarded target=4, only tested on new owned TEMP databases. V1-V6 and fresh
V1-V3 remain immutable. Legacy codes/logs retain their original values but are
not trusted grants. PUBLIC/PROTECTED production sharing remains default 503
until operational policy approval. See [sharing schema plan](../clan-web-01d-model-schema-plan.md).

For the current model a new/fresh-lineage database needs explicit profiles
`postgres,postgres-fresh-upgrade`, with both fresh-baseline/fresh-upgrades locations
and target=15. Bootstrap-only `postgres,postgres-fresh` remains target=1 with its
original guard; it deliberately does not create Website upgrade columns and is
not sufficient to start the current JPA model. Never activate both fresh profiles
or edit fresh V1 to make Hibernate validation pass. See the
[Website schema plan](../clan-web-01b-model-schema-plan.md).

**REPORT-01B update (15/10/2026):** the user approved foundation implementation
and testing ONLY on new owned TEMP PostgreSQL16 databases. The current model adds
legacy V8 / fresh V5 and guarded target5. V1-V7/fresh V1-V4 remain immutable;
the four-source fresh V1 generator/archive remains unchanged. Reports retain
legacy-untrusted rows and typed live references detach without cascading report
history. Report API, real provenance/actions, retention/quota and database rollout
are NOT enabled by schema approval. See [Report foundation plan](../report-01b-model-schema-plan.md).

The old migration files are NOT deleted, moved out of the runtime upgrade path,
rewritten or repaired. Local evidence says vietlineage_test was explicitly
baselined at 1; teammate/shared/production applied history is UNKNOWN, not assumed
empty. No existing DB connection/inventory was performed during this task. This
release therefore keeps the existing postgres default unchanged and requires an
explicit fresh profile for the new baseline. It does not approve deployment of
the pending Donation migrations to the existing database.

## How V1 Was Consolidated

New V1 is mechanically assembled from the four protected SQL files in order.
SQL statements, stable names, triggers, FK actions, numeric precision/collation,
indexes and defaults are preserved. Between source sections the script explicitly
sets search_path=public, matching Flyway's default-schema restoration between the
old migration files. There is no inferred relationship/authority, reconciliation,
seed data, real provider flag, or destructive data cleanup.

This is one transactional migration with final schema equivalent to the chain;
it deliberately preserves source SQL rather than hand-rewriting equivalent DDL.
The archive at legacy-20261012 contains byte-exact copies and a SHA256/size
manifest. The source files in db/migration remain the live compatibility path.
The consolidated SQL is a generated artifact, not an editable replacement for
the old V1 checksum.

V5/V6/V7 are deliberately NOT added to this four-source generator/archive. New changes
are incremental migrations for their respective lineages; regeneration would
change applied checksums and duplicate the separately approved upgrade.

Check source/snapshot equivalence without overwriting anything:

```powershell
./scripts/New-FreshPostgresBaseline.ps1
```

The initial -WriteNewBaseline generation refuses existing output/archive. Do not
delete those outputs and regenerate after deployment: once fresh V1 is applied,
its checksum is immutable and subsequent changes require a reviewed migration
for that lineage. No migration is regenerated by application startup.

## Fresh Startup Guard

application-postgres-fresh.yml requires explicit DB_URL and DB_USER, with DB_PASS
through the approved secret channel (never in code/report). Activate BOTH profiles
so JWT/OTP postgres fail-fast checks and the normal PostgreSQL driver remain active.
There is no fresh-profile fallback to localhost:5432/vietlineage.

FreshPostgresMigrationStrategy requires PostgreSQL 16, the exact fresh location,
public schema/default schema, standard history table, target=1, validation enabled,
clean disabled, no out-of-order and no automatic baseline. Before Flyway writes
metadata it accepts only:

1. A database with no user relations, functions, types or extra user schemas.
2. Its own exact successful one-row SQL V1 history for normal restart/restore;
   Flyway must still validate checksum, then Hibernate validates the model.

Other SQL/BASELINE history, nonempty schema, function-only schema and nonpublic
data (including a pgx_* name that is NOT a system pg_* schema) are refused.
Database errors are reported without retaining potentially sensitive driver causes.
There is no repair, clean, baseline-on-migrate or history rewrite to bypass refusal.

Source checksums do not prove every live schema object remains unchanged after a
DBA edit. Operational schema inventory and appropriate privileges still matter.
The guard is not an authorization substitute or permission to select a real DB.
Do not enable this profile on an existing DB; select an explicitly approved NEW
database and verify its identity/history first.

## Fresh Upgrade Guard

`FreshPostgresUpgradeStrategy` is separate from the untouched bootstrap guard.
The opt-in upgrade profile requires postgres, mandatory DB_URL/DB_USER, exactly
the two known classpath locations/public schema/history table, target=15,
validate-on-migrate, clean-disabled and no automatic baseline/out-of-order.
Before metadata writes it permits only PG16 with an empty target, exact successful
SQL fresh V1, exact successful SQL fresh V1+Website V2, or that exact prefix plus
successful SQL Post V3, optionally followed by the exact successful sharing V4
and then the exact successful Report V5, quota V6, duplicate-review V7, clan-role V8,
subscription V9, platform-admin V10, restoration V11, clan-relationship V12,
cross-clan-link V13, genealogy-link-invitation V14 and Donation Bank Hub V15.
Only contiguous prefixes 1..15 are accepted; version 16 or an unknown script is refused.
Versions/script names/order must all match. Legacy/BASELINE,
failed/unknown history, nonempty no-history targets and unsafe settings are refused.
Flyway still validates checksums; no repair is performed. Schema/data backup and
rollout approval remain separate operational gates.

## Test Gate

Use the guarded runner against only a new owned TEMP PostgreSQL cluster:

```powershell
./scripts/Verify-Donation01F.ps1 -RunSyntheticDonationTests -VerifyFreshBaseline `
    -PgBin '<PostgreSQL16-bin>' -JavaHome '<JDK17-home>' `
    -FocusedTests 'FreshPostgresMigrationStrategyTest'
```

It compares a freshly migrated V1-V4 reference with the consolidated one-V1 DB
using complete canonical columns/defaults/types/collations, constraints/validation,
indexes/keys/predicates, sequences, functions and triggers. It tests exact history,
replay, old/nonempty target refusals, checksum drift and transactional DDL failure.
The injected failure/checksum corruption occurs only in new fake test databases,
not the source file or any existing history. Refusals preserve fixture fingerprints.

That historical reference is now explicitly pinned to target=4, preserving its
original purpose. The current-release runner separately starts the app with fresh
V1-V15 and compares full regression selections with legacy V1-V18. This does not
rewrite the 11-case bootstrap evidence or approve database rollout.

Then real HTTP/backup/restore uses the fresh profile with mocked mail/bank/proof,
followed by full H2 fast, full legacy PostgreSQL and full fresh PostgreSQL suites.
Both PG case sets must be identical; H2 excludes native concurrency explicitly.
No SMS/email/bank/cloud calls, private binary backup or production rollout is claimed.
Actual results, file hashes and remaining risks belong in implementation-report.md.

The generator and guard have no business API and do not change money, user/clan
permissions, Event scheduling/media or genealogy logic. No IntelliJ restart, live
target build, DB reset, commit/push or research file inclusion is authorized here.

Report quota V9/fresh V6 is approved only for implementation/testing on NEW owned
PG16 TEMP databases. It seeds CLOSED, adds no real intake/provider authorization,
does not backfill old cases and does not change any prior migration. See
[quota verification](../report-ops-m03-quota-foundation-verification.md) for actual
results and controls still NOT TESTED. No current-database rollout is authorized.

**DUP-01B update (16/10/2026):** separately approved legacy V10/fresh V7 and
guard target7 add metadata-only owner review on the existing duplicate_suggestions
table. All prior migrations, the four-source generator/archive and fresh V1 remain
immutable. No existing database rollout is authorized. See the
[duplicate-review implementation report](../duplicate-member-01b-implementation-report.md)
for actual native constraints, legacy preservation, concurrency and test results.

**Main integration (20/10/2026):** legacy V11 and fresh V8 introduce the three
clan-role codes without changing the protected V1 payload. LEADER becomes
CLAN_ADMINISTRATOR; CO_LEADER and ELDER become CLAN_MANAGER; MEMBER and GUEST
become CLAN_MEMBER. Existing destination-code rows are preferred; otherwise
LEADER/CO_LEADER/MEMBER rows are preferred over their alternatives, then the
lowest ID is retained. Membership references are moved within the same clan
before redundant role definitions are removed. The retained row keeps its name
and description; redundant definitions do not retain separate metadata.
Clan ownership, membership identity and membership status are unchanged.
Roles alone still confer no owner authority.

The standalone regression fixture at
`src/test/resources/clan/verify-role-migration.sql` requires a new empty database
whose name starts with `role_migration_verify_`. Run it with
`psql -X -v ON_ERROR_STOP=1 -f <fixture-path>` against a disposable local server.
It checks old/new-code collisions, clan isolation, nullable references, inactive
statuses, owner preservation and replay, then rolls back all test data.
This fixture passed on PostgreSQL 17.10 during integration; it does not replace
the full PostgreSQL 16 migration and concurrency gate.

No existing database was upgraded. A database created from the branch's earlier
edited V1 has a different checksum and needs a separately reviewed upgrade path;
do not repair its history to suppress that mismatch.

**Donation Bank Hub update (11/11/2026):** the incremental Bank Hub payload is
legacy `V18__donation_sepay_bank_hub.sql` / fresh `V15__donation_sepay_bank_hub.sql`.
The fresh lineage previously stopped at V13 and was missing the genealogy-link
invitation table introduced by legacy V17. New fresh V14 copies that V17 payload
byte for byte before Bank Hub V15; no applied migration or fresh V1 is rewritten.
The opt-in guard and profile now target 15 with exact ordered script names.
Source wiring and byte-equivalence assertions do not by themselves certify native
PostgreSQL execution, provider callbacks, or deployment to an existing database.
