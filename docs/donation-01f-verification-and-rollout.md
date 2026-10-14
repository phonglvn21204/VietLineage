# DONATION-01F - Standalone verification and deployment gate

## Scope

This gate tests the existing 36 Donation routes through a real loopback Tomcat
server and curl.exe on a new native PostgreSQL 16 cluster. It does not replace
the production bank/proof policies, enable fake providers in src/main, or migrate
an existing database. It never targets the IntelliJ backend or its target directory.

Use the explicit runner with PostgreSQL 16 and Java 17 binaries:

```powershell
./scripts/Verify-Donation01F.ps1 -RunSyntheticDonationTests `
    -PgBin '<PostgreSQL16-bin>' -JavaHome '<JDK17-home>'
```

The runner rejects missing opt-in, an existing output directory, output outside
TEMP, the wrong PostgreSQL major version and an occupied test port. It snapshots
only src and pom.xml into a new TEMP directory, byte-checks the snapshot before
and after execution, and does not read .env or copy research. Provider/config
environment overrides are cleared in the child process and restored afterward.
JWT_SECRET/OTP_PEPPER are generated only in RAM. No database password is needed:
the new native test cluster uses a dedicated trust-auth role, loopback only.

The test cluster is at 127.0.0.1:15442. HTTP uses an owned ephemeral loopback port,
not 8080. New UUID-named HTTP, full-suite and restore databases are created. The
runner stops only the cluster whose postmaster data path matches its owned output.
It does not register a service, remove a database, delete artifacts, or stop
IntelliJ/Docker/user processes. Evidence remains in the restricted TEMP directory.

## HTTP verification

DonationHttpE2EVerification lives only in src/test. Default Maven discovery does
not run it; the guarded runner invokes its main method explicitly. Its primary
provider beans are Mockito mocks. Production fail-closed beans remain unchanged.

- Three fake accounts register, fail login before verification with HTTP 403,
  verify email using the captured mock-mail OTP, then login with HTTP 200. /me
  proves each token's principal and their distinct IDs. No SQL auth bypass.
- curl.exe records the actual status with -w, parses JSON, checks body/status
  and no-store, and checks positive data or negative disclosure assertions.
  UTF-8 request files have no BOM; --data-binary @file avoids Windows quoting.
  Bearer tokens pass through curl stdin/config, never command-line arguments.
  Sensitive request/response artifacts are removed after parsing/status checks;
  reports contain only labels, HTTP status, safe error codes and counts.
- All 36 route shapes are exercised: account snapshots/config, campaign
  lifecycle/list/detail, claim/instructions/private ledger/history, review,
  issue states, exact amount consent/correction, refund request/approval/
  withdrawal/rejection/release/partial-full transfer, disposition/summary and
  receipt/owner-proof reserve/finalize/download.
- Finalize replay preserves the original proof. Claim/review replay preserves
  the journal and returns current financial state. Stale/new-key requests and
  cross-user/member access cannot mutate or expose the private ledger.
- Cancellation blocks new intake; only explicit donor consent reallocates money,
  and that allocation is not bank income. Owner self-review is labelled, not
  treated as independent bank verification. Refund history keeps completed
  transfers when unused reservations are released.
- A real HTTP genealogy privacy-hold flow hides the linked campaign; stop-only
  cancellation still returns minimal acknowledgement, and private financial
  DTOs do not expose Event/member/location data. Hold-filtered count is checked.
- Proof mocks observe committed PENDING/VERIFYING reservations from an independent
  JDBC connection, and upload/seal/download run outside a transaction. Synthetic
  URLs are not contacted: no PUT/GET binary or cloud acceptance is claimed.
- Delegate to the actual UnapprovedDonationBankPolicy/UnavailableDonationProofStore
  to prove HTTP 409/503 and no new Donation/ticket. Other providers have zero calls.

The HTTP cases are not the 72 PLANNED specification rows in 01A, and are not
MockMvc. Default JUnit regression still runs separately on H2 fast and PostgreSQL.
H2 explicitly excludes postgres-concurrency; only PostgreSQL can pass that gate.

## Financial backup/restore

After HTTP population the owned application closes. pg_dump -Fc captures the
synthetic DB; pg_restore --list checks readability, then --single-transaction
--exit-on-error restores into a different, newly created owned DB. Another test
application starts with Flyway enabled and Hibernate validate.

The comparison includes every public table's row count and ordered row-content
fingerprint, all sequence values/is_called/parameters, columns/defaults,
constraints, indexes, trigger and function definitions. It includes immutable
account snapshots, financial entries, APPLIED commands, bank registry, refund
requests/transfers, finalized proof metadata and Flyway history, not just totals.
Private row values/fingerprints are retained in RAM, not printed into reports.
CHECK and partial-index predicate expressions are canonicalized by the actual
PostgreSQL parser in owned, empty temporary tables on BOTH sides: pg_dump may move
varchar-array casts while preserving the typed expression. Names/validation,
index keys/uniqueness/null behavior/options and native bypass-service probes are
not omitted. Public rows, sequences and applied migration history are unchanged.

The second server reuses RAM-only tokens and compares the same real HTTP reads
and idempotent replay. Native bypass-service probes verify the exact bank unique
constraint, immutable journal/proof/bank/command/snapshot guards, no-cascade FK
and fractional-refund check after restoration. Probes explicitly roll back and
use explicit synthetic IDs so sequence state is not consumed by failed inserts.

This proves restoration of synthetic DB metadata/history only. No real bank
statement or private binary was uploaded, backed up or restored. It is not an
operational disaster-recovery/RPO/RTO, legal retention or backup-access approval.

## Existing Database Rollout: NOT EXECUTED

Do not restart/deploy the new source onto the existing postgres database merely
because this rehearsal passes: Flyway startup could apply V2/V3 automatically.
V1/V2/V3 remain immutable; never repair checksums or auto-baseline schema drift.

The existing-database change requires a separate explicit approval and runbook:

1. Inventory the exact target/version/history, validated constraints, privileges,
   table/sequence fingerprints and schema differences without exposing private data.
2. Take an access-restricted DB backup; inventory all private object versions and
   keys needed by financial history. Agree retention and authorized restore operators.
3. Restore the exact backup into an isolated compatible PostgreSQL 16 environment.
   Match its applied V1 checksum; require V2/V3 clean migration and Hibernate validate
   without destructive DDL, history rewriting or reconciliation of legacy claims.
4. Verify old rows/sequences and new constraints, private HTTP ACL, ledger/history
   replay, triggers and provider fail-closed behavior against the restored copy.
   Legacy records stay LEGACY_UNRECONCILED and excluded from MVP totals.
5. Obtain owner/operations approval of the maintenance window, rollback boundary,
   backup recovery rehearsal, bank reference rules and private-proof policy.
6. Apply only approved pending migrations using the approved secret channel, run
   post-migration inventory/startup checks, then return service to its operator.
   A rollback means restore under the approved procedure, not deleting financial
   history, replaying V1, or downgrading by hand.

Real bank rules/proof SDK/private bucket/content scanning/EXIF/retention/quota/
orphan cleanup, version recovery for held campaigns, free-text erasure, financial
notifications, FE and operational rollout remain separate decisions. The platform
still records direct donor-to-receiver payments; it never holds or moves money.
