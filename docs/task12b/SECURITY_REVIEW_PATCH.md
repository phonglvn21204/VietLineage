# VietLineage Task 12B — security review patch (2026-09-23)

## Review outcome

The uploaded ZIP proves an open self-enrollment and LEADER self-assignment path in
Clan APIs, and an invitation path that creates ACTIVE membership without trusted
inviter/invitee authorization. As a result, `ACTIVE`, `LEADER`, and `CO_LEADER`
**cannot be trusted** when authorizing Location reads. The submitted code denies
Location writes but allows forged managers to read `PRIVATE` and self-enrolled
users to read `MEMBERS_ONLY`. A green audit test asserts that the vulnerability
still exists; it does not establish a secure permission system.

## Changes

- Location list/detail: **PUBLIC only for every authenticated caller** until
  Clan/Invitation authorization is fixed; pagination and detail use SQL
  predicates. Not a full visibility matrix — this is a temporary restrictive
  policy, NOT a claim that all Task 12B reads are complete.
- POST/PATCH/DELETE remain blocked as in uploaded HEAD.
- Add regression covering self-join + self-assign LEADER + attempts to read
  MEMBERS_ONLY and PRIVATE rows, plus repository test for SQL detail scope.
- Keep existing audit tests that assert the current holes as diagnostic tests
  until Clan security is fixed. Then change their expected behavior to 403.
- No DB schema change, Goong integration, SecurityConfig, secrets or existing
  baseline change. Do not rerun Task12A upgrade SQL.

## Apply and verify

Merge the four included `src/` files against latest HEAD; do not overwrite newer
work. Run `mvn clean verify "-Duser.timezone=UTC"` on the developer machine.
Confirm total pass/fail/error **from actual output**. PostgreSQL integration
needs its own verification; do not mark PG16 verified on H2 results alone.

## Follow-up gate

Fix all Clan/Invitation grant/update/delete authorization paths with trustworthy
caller identity and clan-scoped permission checks. Verify both invitation parties
and the rules for creating the initial Clan administrator. Only then enable the
full visibility matrix and POST/PATCH/DELETE with tests including Event reference
conflict 409 and cross-clan restrictions.

## Security scope

This patch protects Location reads only. Existing other Clan-related endpoints
remain independently vulnerable and must not be considered safe for public
deployment.
