# Personal notification inbox

Implemented alongside the existing event, donation and succession endpoints. No schema migration is required.

## HTTP contract

- `GET /api/v1/notifications/inbox`: authenticated recipient only. Accepts `page` (0-based), `size` (1–100, default 20), `category` (`ALL`, `EVENT`, `DONATION`, `SUCCESSION`), `status` (`ALL`, `UNREAD`, `READ`), optional positive `clanId`, `q` (literal title/clan-name search, max 120 characters), and `sort` (`newest` or `oldest`). Rejects unknown/repeated parameters and unsafe offsets.
- Response data: `content`, `pageNumber`, `pageSize`, `totalElements`, `unreadCount`, `totalPages`, `last`. `unreadCount` follows category/clan/search but deliberately ignores the read-state filter. Pagination and ordering happen after the SQL union and authorization, not after fetching each source page.
- Row fields: global notification `id`, source-specific `sourceId`, `category`, `clanId`, `clanName`, `referenceType`, `referenceId`, nullable `branchId`, `kind`, `title`, `status`, `createdAt` (ISO-8601 UTC with `Z`, derived from the existing local JPA auditing clock); donation navigation may also carry `campaignId`, `refundRequestId`, `issueId`. No amounts, evidence, reasons or recipient contact details.
- `POST /api/v1/notifications/inbox/{id}/read`: no query/body; idempotent, returns 204. Resolves the currently visible recipient row and delegates to the existing domain read operation. Inaccessible IDs return 404.
- All responses use `Cache-Control: no-store`. Authentication is required; a client cannot supply the recipient ID.

## Authorization and frontend behavior

The event union reuses `EventReminderJobRepository.INBOX_FROM`; donation unions reuse `DonationNoticeSql` (the old donation ACL extracted without change). Succession rows require the stored recipient and current clan membership or ownership. Former donors retain only financial history already allowed by the donation domain. Active/verified nominee checks, version conflicts and transactional succession locks remain in the existing designation service.

`/notifications` is personal and spans the recipient's clans. `/succession` remains owner-only in the frontend. A succession inbox row opens a separate dialog: a current primary/backup nominee can respond through the existing designation API; a progress notice displays only state/deadline. It does not link to the owner management page or expose management controls. An acceptance is consent to a designation, not an immediate transfer of ownership.

Deploy this backend before the companion frontend. Old APIs remain available to older clients; the new frontend does not silently fall back to an incomplete legacy inbox. The sidebar unread indicator uses the unified inbox too.

## Focused verification

Run `mvn clean install -Dtest=PersonalInboxIntegrationTest,SuccessionIntegrationTest,DonationNotificationIntegrationTest,NotificationReminderIntegrationTest,BranchEventIntegrationTest,NotificationInputTest` for the inbox/domain regression set.

The optional `PersonalInboxBrowserIT` starts Spring on a random loopback port with an isolated ephemeral H2 database and launches the companion FE script. Run `mvn test -Dtest=PersonalInboxBrowserIT -Dinbox.browser=true "-Dinbox.fe-root=<frontend-checkout>"`. It uses a generated test account, normal login, actual HTTP reads/writes, no API interception, and checks persisted consent/withdrawal plus the owner-only page. Artifacts are written under `target/personal-inbox-live`; its Vite server is scoped to port 5184 and terminated after the run.
