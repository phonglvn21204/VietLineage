# VietLineage — Task 12B.2 Location CRUD & Visibility Completion

## Baseline

Based on the ZIP uploaded after commit `fc4c30f` (Task 12B.1, H2 329/329 and PG16 21/21 reported by AutoClaw). Patch created by inspecting that snapshot, **not** live access to `E:\SEP_490`. This patch has **not** been compiled or Maven-tested in this environment; treat all test expectations as unverified until AutoClaw runs them.

## Security policy / trust boundary

- All Location routes still require JWT; guest read is NOT added. `ClanAuthorization.caller()` is the source of authenticated active user identity and must match the controller's `@AuthenticationPrincipal` ID.
- Clan `owner_id=NULL` (legacy) => all authenticated callers PUBLIC-only; all writes 403, regardless of old membership or LEADER labels.
- Verified owner (`clans.owner_id == JWT user id`) => sees PUBLIC, MEMBERS_ONLY, PRIVATE and may POST/PATCH/DELETE. A role alone does not confer this right. Owner-only is deliberately consistent with Task 12B.1 transitional policy; CO_LEADER delegation is out of scope.
- Nonowner ACTIVE member of an **owner-bearing** clan => sees PUBLIC + MEMBERS_ONLY, **not PRIVATE**; non-ACTIVE/removed/banned/outsider => PUBLIC only. Assumes owner-bearing clans were created only through the fixed flow; any later manual legacy owner recovery MUST audit and remediate historical memberships before unlocking this rule.
- List AND detail use `visibility IN` inside SQL plus clan scope, hiding page counts/other-clan IDs. Wrong clan and hidden detail both 404.
- POST/PATCH DTO JSON allowlist unchanged; create defaults OTHER and MEMBERS_ONLY; nullable text normalized; finite lat/lng pair validated together and bounded. PATCH validates merged candidate **before mutation**; explicit null for non-nullable name/enums is 400. No `0,0` auto-fill.
- DELETE returns 409 `LOCATION_IN_USE` for any `Event.location` FK. No cascade or reassign. An integrity violation on flush (e.g. race) is also translated to 409. Otherwise DELETE 204.

## Files

- MODIFIED `LocationServiceImpl.java`: implement authenticated visibility, owner-only writes, 409 referenced-event safeguard.
- MODIFIED `ClanMembershipRepository.java`: `existsByUserIdAndClanIdAndStatus` for server-owned membership lookup.
- NEW `EventRepository.java`: `existsByLocationId` for deletion check.
- MODIFIED `LocationController.java`: correct previously stale transitional documentation only.
- MODIFIED `LocationSecurityIntegrationTest.java`: convert PUBLIC-only/disabled-write expectations and add owner/member/legacy/negative CRUD tests (16 test methods total). Existing 12B.1 privilege audit tests remain unchanged.

## Apply and verify (on Windows)

1. Confirm `git status` and HEAD, compare patch against **current** files; do not overwrite newer work blindly. Merge the 5 source files listed above. Keep all other files unchanged. No SQL migration, schema field, Flyway, Goong or secret/config change is required.
2. Run `mvn clean verify "-Duser.timezone=UTC"` in `E:\SEP_490`; report actual total/PASS/FAIL/ERROR. Existing flaky phone-test 099 is unrelated but record every run, not just green rerun.
3. On **test** PostgreSQL only, after appropriate backup and ensuring approved Task 12A/12B.1 schema exists, run PG16 integration tests with profile `postgres` and **override** `ddl-auto=validate`; they write/delete test fixture records. Record HTTP statuses and database evidence. Do not run V1/upgrade SQL again.
4. Keep original `memory.md` until successful verification; update actual results, limitations and doc review, then ask user before committing/pushing. Do not claim public-deployment readiness; FamilyTree/FamilyMember etc. remain unreviewed.

## Scope limitations

- No guest/public unauthenticated GET; no verified CO_LEADER delegation; no owner recovery; no hardening of unrelated clan-scoped modules; no Goong calls, no frontend work.
- No tests were executed by the patch author. All results must be produced and reported by the local runner.

## Execution status (2026-09-23, appended post-verification — review above unchanged)

- H2: `mvn clean verify "-Duser.timezone=UTC"` — **336/336 PASS, BUILD SUCCESS**
  (`LocationSecurityIntegrationTest` 16/16; flaky OTP `099` did not fire).
- PG16 (test DB, owner-authorized writes, profile `postgres` +
  `ddl-auto=validate`, no SQL rerun): `ClanPrivilegeEscalationAuditTest` 12/12
  + `LocationSecurityIntegrationTest` 16/16 = **28/28 PASS** — owner CRUD
  201/200/204, 403/400/404/409 as specified, rows written by tests only.
- Backlog (still open): guest/public unauthenticated GET, verified CO_LEADER
  delegation, owner recovery, FamilyTree/FamilyMember authorization hardening.
  Not ready for public deployment.
