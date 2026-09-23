# Task 12B.1 — Clan Authorization Hardening (proposed patch; NOT tested)

Based on the uploaded source snapshot **after Task 12B PUBLIC-only review**. This patch **is not yet approved for PostgreSQL or merge**. There is no reliable existing creator/owner identifier in `clans`: the pre-fix membership+LEADER records can be forged. Adding `clans.owner_id` is a **product/schema decision**, not an invisible implementation detail.

## Review / approval required first

1. Approve `clans.owner_id BIGINT NULL REFERENCES users(id)` as a **trusted, immutable owner** set by server at `POST /clans`. Old clans remain owner_id NULL and **writes fail 403**, including any pre-fix LEADER. Manual legacy ownership recovery requires identity verification by the team and separate DB change; **never `UPDATE clans SET owner_id = first LEADER`**.
2. Approve `invitations.trusted_issuance BOOLEAN NOT NULL DEFAULT FALSE`; only invitations created by the post-fix endpoint are flagged true. A legacy invitation with a forged `inviterId` can never be used to self-enroll, even if owner_id is subsequently verified. Existing invitation senders may have to re-invite recipients.
3. Confirm owner-only authorization for this **transitional scope** (even CO_LEADER cannot manage the clan until a *separate* verified delegation design is approved), and **owner DELETE returns 409** pending a dependency-aware clan-deletion workflow. Old members/role records must be audited before opening MEMBERS_ONLY/PRIVATE Location access.
4. Schema file under `docs/task12b1/PG16_clan_authorization_upgrade_REQUIRES_APPROVAL.sql` is a **proposal only**: do NOT execute on PG16 until explicit approval and fresh backup. `V1__baseline.sql` was edited for future *new* databases; Flyway remains OFF. Because postgres profile currently uses `ddl-auto:update`, **STOP the backend before reviewing/applying**; don't allow Hibernate to auto-mutate real PG16 before approved migration.

## Proposed trust rules after approval + successful tests

- Spring Security JWT principal contains server-derived user ID. `ClanAuthorization` reads that principal; caller-provided IDs and role names never confer management rights.
- POST `/clans` atomically persists `owner_id`, creates a `LEADER` role and `ACTIVE` owner membership. Rollback if a step fails.
- Only owner can update clan, enroll members, assign roles, create roles, list sensitive members/roles, and issue/list invitations. Stranger (including forged `LEADER`) gets 403. Legacy `owner_id=NULL` stays fail-closed.
- Invitation creation rejects forged `inviterId` and mismatched `inviteeId`/email. Accept/decline locks row, checks `trusted_issuance`, owner-as-inviter, correct JWT user ID and email. Email-only invitation binds to authenticated recipient upon acceptance. Repeated/old/banned membership is not reactivated. Invitation detail/code is not readable by arbitrary JWT.
- Existing `LocationServiceImpl` remains PUBLIC-only, writes remain 403; NO claim that Task 12B CRUD is now complete.

## Known gaps — NOT safe to expose the full application publicly

- `FamilyTreeController`/`FamilyMemberController` and any other clan-scoped modules have their own authorization backlog, and may still allow cross-clan writes. This patch only touches Clan, Invitation, and the Location exploit test.
- Clan UPDATE/DELETE race and active membership revocation workflows, Owner transfer, verified CO_LEADER delegation, expired-invite status rollback and invitee email changes after issuance require separate decisions/tests.
- Old `memory.md` documents 6/6 exploitation tests under the old implementation. The updated `ClanPrivilegeEscalationAuditTest` has **new secure expectations**, so the original historic evidence is not invalidated, and MUST be retained in memory's history as pre-fix behavior.
- `memory.md` is deliberately untouched in this ZIP. The source snapshot reports 324/324 PASS **before** this patch. Do not copy that number to the new revision. This environment lacks Maven/project dependencies so no Java integration tests or real PG16 schema changes were executed here.

## After the project owner explicitly approves schema and semantics

1. Review diffs before applying; merge file-by-file against current HEAD, not blind overwrite. Confirm no live uncommitted changes are lost.
2. Stop Spring Boot. Back up PG16 and verify restore catalog. Run approved SQL manually **before starting backend**. Do not run V1 on existing DB.
3. Test H2 (with true clean schema) using `mvn clean verify "-Duser.timezone=UTC"`; note possible unrelated pre-existing random 099 OTP failure; record every real run and count.
4. Run PG16 smoke with postgres profile **only after schema upgrade**, verify ownership and invitation columns and FK, test owner vs outsider behavior. Do not backfill old owners from membership/roles.
5. Re-review the rest of Clan/FamilyTree/FamilyMember/Website/Event/Donation authorization. Do not open full Location visibility or writes prematurely.
6. Only update memory.md with actual evidence; no commit/push without explicit request.

## Execution status (2026-09-23, appended post-approval — review above unchanged)

- Owner approved both schema (`clans.owner_id`, `invitations.trusted_issuance`)
  and the owner-only interim policy; merge done file-by-file against HEAD.
- H2: `mvn clean verify "-Duser.timezone=UTC"` — **329/329 PASS, BUILD SUCCESS**.
- PG16: upgrade executed manually by owner (backup + COMMIT evidence in
  `memory.md`); functional smoke by AI on that DB with profile `postgres` and
  `ddl-auto=validate` — **21/21 PASS** (`ClanPrivilegeEscalationAuditTest` 12/12,
  `LocationSecurityIntegrationTest` 9/9). Schema VERIFIED, smoke PASS.
- Task 12B is still NOT full CRUD: Location GET stays PUBLIC-only, writes stay
  fail-closed (403). FamilyTree/FamilyMember authorization still open (backlog).
