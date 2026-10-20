# Event private-image backend

Follow-up: [EVENT-MEDIA-02 real local-storage verification](event-media-02-storage-verification.md) records subsequent MinIO-native HTTP checks. The mocked-provider results below remain the historical backend implementation gate, not live S3/R2 evidence.

## Scope and reuse

Reuse the existing `StorageService`, shared S3 presigner/client, storage configuration and `MEDIA_ASSET`/`event_media` model. The teammate's generic `POST /api/v1/storage/presigned-upload-url` remains public and unchanged. It must not be used for private Event images. No FE, real provider requests, applied-database changes, commits or pushes are included.

MVP supports JPEG, PNG, WebP and GIF, 1 byte through 20 MiB. PDF/video/SVG, cross-Event sharing, albums, captions, malware scanning and image decoding are not implemented.

## API

Base: `/api/v1/clans/{clanId}/events/{eventId}/media`.

| Method | Route | Input | Result |
|---|---|---|---|
| POST | `/uploads` | `contentType`, `fileSize`, `expectedVersion` | 201: `uploadId`, `eventVersion`, `file` |
| POST | `/uploads/{uploadId}/finalize` | `expectedVersion` | 200: `eventVersion`, safe `media` metadata |
| GET | base | `page`, `size` (default 0/20, max 100) | Managed, attached media; stable asset ID order; ACL-protected count |
| POST | `/{assetId}` | `expectedVersion` | Reattach verified media to its originating Event only |
| DELETE | `/{assetId}` | Query `expectedVersion`, no body | 204: unlink only |
| GET | `/{assetId}/download` | No query/body | Private signed GET, 60 seconds, attachment disposition |

`file` contains `url`, `httpMethod`, `expiresAt`, `requiredHeaders`. Clients must use the signed headers for the direct PUT. The API never accepts client URLs, object keys, file names or uploader IDs. Lists/finalize responses contain only `id`, `mediaType`, `mimeType`, `fileSize`, `createdAt`, without URLs or uploader PII.

Private upload headers use canonical lowercase names without case-insensitive duplicates. Send raw file bytes, not multipart; browsers set the signed Content-Length automatically from the body size.

## Security and consistency

- Persisted clan owner manages images in DRAFT/PUBLISHED. CANCELLED images are readable under existing Event ACL but immutable. ACTIVE clan members read only visible PUBLISHED/CANCELLED Events. Privacy hold/erasure hides reads and rejects mutations. Invalid input/stale version/missing scope uses the existing sanitized Event error advice and no-store headers.
- New files require the existing confirmed private-bucket configuration, distinct from the public bucket. Missing confirmation/configuration fails 503; there is no public fallback. The flag is an operator assertion, not proof that bucket ACL/policies are private.
- Ticket expiry is five minutes. The pending namespace alone receives PUT signatures. Finalize reserves a 90-second claim and commits before storage I/O. HEAD checks exact content length and content type; conditional COPY uses the observed ETag, then HEAD checks the sealed copy. Every claim receives a new sealed key, never signed for PUT. Returned sealed key must match the reservation.
- No storage operation runs inside a DB transaction. Each DB phase locks tree IDs in ascending order, then Event, then Location and upload ticket. OSIV entities are cleared between phases so second checks do not reuse stale objects. Methods performing provider I/O reject an ambient transaction.
- After provider I/O, current authorization, references, lifecycle, Event version and claim token/lease are checked again before atomic asset/link creation. Provider failure releases only its own claim. A superseded response cannot release a newer claim. A sealed-but-unregistered copy is private and remains an orphan for future lifecycle cleanup.
- Finalize retry is read-only for a verified, still-attached ticket; it does not increment version or recreate a detached link. Attach/detach consume the Event version; the named unique join constraint prevents duplicates. Repeated attach with the current version is a no-op link but consumes one version.
- Media provenance is bound to the original Event and the related-member ID at upload issue. Changing/merging that reference does not silently transfer file access. Old media becomes hidden; owner may unlink it, but cannot download/reattach it under the new binding. Cross-Event sharing and automatic merge rebinding need a separate privacy policy.
- Download rechecks ACL and attachment after signing. URLs already issued remain valid up to 60 seconds; immediate revocation is not provided. Legacy/public assets without verified tickets are not listed/downloaded/adopted by this flow, but existing delete dependencies remain protected.
- Unlink preserves `MEDIA_ASSET` and storage objects. Draft deletion cascades only upload bookkeeping, never an asset or storage object. Existing member erasure removes links and hides media, but this is not a claim that retained binary files have been erased.

## Schema

V1 adds `event_media_uploads` and `uk_event_media_pair` for **new databases only**, following the current base-stage decision. The immutable legacy V1 test snapshot is preserved. No upgrade migration or repair of a previously applied V1 is performed. Existing databases must not be pointed at the edited baseline without an approved upgrade plan.

Named constraints: `ck_event_media_upload`, three ticket unique keys (`source`, `sealed`, `asset`), three ticket foreign keys (`event`, `user`, `asset`) and `uk_event_media_pair`. Event FK cascades only tickets. PostgreSQL verification bypasses Java and checks actual SQLSTATE/constraint names, including rollback and asset retention.

## Verification

Executed 2026-10-11 with Java 17.0.16/Maven 3.9.9. Native PostgreSQL **16.15** was started with initdb/pg_ctl in a new TEMP cluster, loopback **15436**, four generated fake databases (legacy/focused/full/restore). No user database or IntelliJ process was modified. Flyway V1 ran on empty databases followed by Hibernate validate, without schema rehearsal or repair in the current-baseline gates.

| Stage | Tests | Result |
|---|---:|---|
| Immutable legacy snapshot upgrade | 1/1 | PASS |
| Current V1 cold-start, focused and full DBs | 1/1 each | PASS |
| PostgreSQL focused Event/security/Location/merge/privacy/storage | 473/473 | PASS |
| PostgreSQL range/calendar, JVM Asia/Ho_Chi_Minh | 37/37 | PASS |
| Final H2 fast clean install, JVM UTC | 1114/1114, 91 suites | BUILD SUCCESS |
| Final PostgreSQL clean install, JVM UTC | 1159/1159, 95 suites | BUILD SUCCESS |
| Real Tomcat/curl, PostgreSQL and mocked providers | 87/87 cases, 117 requests | PASS |

All final Maven stages had zero failures/errors/skips and zero DDL/schema error markers. Three fake accounts were registered/verified/logged in through HTTP with a mock mailbox; login 200 and distinct principals were asserted without printing tokens or PII. The curl set adds 19 media cases but does not upload/download real cloud bytes. Maven totals include unit tests as well as database integration tests; repeated stages are not added into one unique test count.

Added **53 tests** relative to the prior 1106-test source: 27 Event media integration, 16 SDK/policy and 10 media concurrency cases. PostgreSQL focused/full executed all **45** tagged cases (31 existing Event, 1 anniversary, 3 reminder, 10 media). H2 fast explicitly excludes `postgres-concurrency`; it is not full H2, PostgreSQL race proof or a fix for the existing H2 FK anomaly.

Intermediate diagnostics: an initial H2 harness error from Mockito re-stubbing was repaired, then a 45/45 focused run passed. Static audit found the double-dot key concatenation; corrected and added generated-key assertions. A subsequent PostgreSQL focused run had 473 tests/8 failures, all during Mockito override setup; changed to doAnswer/doReturn/doThrow and reran focused PASS without relaxing assertions. SDK offline inspection then reproduced duplicate content-type casing; normalized it and strengthened the test. **Focused PASS preceded that header-only hardening; both final clean installs rebuilt and tested the final source afterward.**

Actual PostgreSQL metadata verified **52 application/join tables** and all **8 new media constraints validated**. Direct SQL bypassed Java checks and asserted SQLSTATE 23505/23514/23503 with exact unique/check/FK names. Ticket deletion cascaded with Event while the asset remained. Synthetic custom backup/restore passed fingerprint **6,1,1,1,1,4,0,7,1,0,7,1**; this is not production retention/ledger recovery proof.

V1 SHA256: `9ED9335A674ED9F684F5F0F6792BE395ED76A745252F51D8A55F86A6B9B0BFD2`. Immutable legacy snapshot remains `28547AAB7FC6CECA5FF29516479DA1B0D1D2E71F2ECF74636D93E296D5F47E40`. Evidence: `%TEMP%\vietlineage-event-media-release-20261011` (results.json, per-stage reports/logs, pg-http.log, backup and shutdown.log). Runner exit 0; owned cluster stopped and no listener remained on 15436. POM/application configuration/ERD/applied history were not changed. No real provider calls, commit, push or staging; research remains untracked.

Changed scope: EventMediaController/service/DTOs/mapper/ticket entity-enum-repository; MediaAssetRepository; existing Event join uniqueness; StorageService/S3StorageServiceImpl plus PrivateMediaObjects/ImageUploadPolicy/private response DTO; V1 new-DB DDL; four new test/fixture files and the existing storage/baseline/HTTP tests; verification runner; this report/schema README/memory. Prior dirty 01A-02 changes were preserved.

## Remaining deployment risks

- Actual S3/R2 private policy, CORS/header support and conditional-copy behavior require a staging bucket check before rollout; no real storage was contacted here.
- This checks server object metadata, not image magic bytes/decoding, malware or EXIF PII. Downloads use attachment disposition. Add scanning/sanitization before allowing inline serving or untrusted image transformations.
- Pending objects, failed sealed copies and detached files need lifecycle/retention and privacy-purge policy; this task intentionally does not delete shared binaries.
- Upload quota/rate limits and cross-Event reuse/rebinding require explicit product decisions.
