# Task 12B — Location CRUD + access control: `READ PUBLIC-ONLY / WRITE BLOCKED BY CLAN AUTH`

Base: `/api/v1/clans/{clanId}/locations` (all endpoints require a valid VietLineage access JWT; no guest access opened, `SecurityConfig` untouched).

## Security gate result (proven by `ClanPrivilegeEscalationAuditTest`, 6/6)

Any valid JWT can, on HEAD: rename/delete ANY clan, self-join ANY clan, create a `LEADER` role in ANY clan, self-assign it, manage other users' memberships without ever being a member, and self-invite + accept into ANY clan. There is no `@PreAuthorize` and no `@AuthenticationPrincipal` in any Clan/Invitation controller or service. Conclusion: **no trusted clan manager exists → direction B**.

## Security review patch (2026-09-23, see `SECURITY_REVIEW_PATCH.md`)

The initial direction-B read matrix (member → MEMBERS_ONLY, LEADER → PRIVATE) was
itself unsafe: membership and roles are forgeable, so forged managers could read
PRIVATE and self-enrolled users could read MEMBERS_ONLY. Interim policy until the
Clan/Invitation grant paths are secured and tested: **GET list/detail return PUBLIC
rows only, for every authenticated caller** (single SQL predicate
`findByIdAndClanIdAndVisibilityIn`; MEMBERS_ONLY/PRIVATE answer 404 — including for
LEADER holders and for a self-promoted attacker, covered by
`selfPromotedLeaderCannotReadMembersOnlyOrPrivateLocations`).

## What shipped

- `GET /` — paged list (`page >= 0`, `1 <= size <= 100`, fixed `id desc`, optional `type` enum; invalid → 400). Visibility filtered **in SQL**, so `totalElements` never leaks hidden rows. Currently PUBLIC-only for all callers.
- `GET /{locationId}` — clan-scoped + visibility-scoped lookup in one query; wrong clan / non-PUBLIC → 404 (no leak). Response is an allowlist DTO (no `events`/`clan` graph).
- `POST /`, `PATCH /{id}`, `DELETE /{id}` — **fail closed**: 403 for any authenticated caller (401 without valid token), nothing persisted. Payloads are still validated first (400 on blank name, split lat/lng, out-of-range coords, unknown fields, `{}`), so validation stays covered until unblocking.
- Writes validate-then-block; unblocking = securing ALL Clan/Invitation grant paths first, then restoring the visibility matrix + implementing `requireTrustedManager()` with a real check.

## Residual risk (open, not hidden)

This patch protects Location reads only. All other Clan-related endpoints remain
independently vulnerable and must not be considered safe for public deployment.
Restoring MEMBERS_ONLY/PRIVATE reads requires the follow-up gate in
`SECURITY_REVIEW_PATCH.md` — never re-enable on role names alone.

## Not in scope

Goong/Places/Directions (12C), map UI (12D), clan-wide permission system fix, guest access, `DELETE` 409-for-referenced-Event (implemented when writes open), PG16 write tests.
