# EVENT-02A / EVENT-02B - Backend contract va verification

Ngay 11/10/2026. FE, provider ngoai, RSVP, guest sharing, donation/payment va
media API khong thuoc pham vi. Khong ap schema vao DB nguoi dung. V1 cu da apply
khong duoc repair; baseline cu bat bien o test resources. V1 hien tai chi cho DB moi.

## EVENT-02A

GET /api/v1/clans/{clanId}/members/{memberId}/anniversaries?year=2026:
owner-only, preview tra READY/NOT_SCHEDULED, reason, tree/member versions va
solarDate/leapMonth/dayAdjusted. Nam duoc ho tro 1900-2098, civil zone UTC+7.
Chi dung deathAnniversary EXACT/DAY; khong suy tu deathDate, ten hay rawText.
Theo MemberProfileValidator, source la ngay/thang lap hang nam khong co year;
legacy source mang year tra RECURRING_DATE_REQUIRED/NOT_SCHEDULED, khong suy
nam mat. Profile ALIVE co anniversary legacy khong hop le khong duoc lap lich.
LUNAR can leapMonth ro rang.

POST cung path: year, time (HH:mm:ss), name, expectedTreeVersion,
expectedMemberVersion. Strict allowlist, positive IDs, version khong am.
Lay tree lock truoc khi doc source; merged/archive/hold/erased bi chan.
Tao MEMORIAL/DRAFT, khong publish, khong sua ngay nguon; tra 200 cho ca lan
tao va retry idempotent. DB unique occurrence key va tree lock ngan tao trung.
Retry khong ghi de Event da sua/huy. Quy trinh merge/erasure hien co van ap dung.

Thang nhuận cua ngay nguon: UNSPECIFIED khong tu chon; LEAP_ONLY chi thang
nhuan, REGULAR_MONTH chi thang thuong, BOTH ca hai neu ton tai trong nam dich.
Ngay nguon thang thuong khong tu nhan doi. Ngay 30 khong ton tai: UNSPECIFIED
khong tu chon, EXACT_ONLY bo occurrence, LAST_DAY dung ngay 29 va gan adjusted.
29/2 duong lich khong tu doi sang 28/2. Khong la quy tac chung cho moi dong ho.

Calendar engine: VietnameseCalendar MIT, pinned commit va license o
THIRD_PARTY_NOTICES.md. Adapter LocalDate khong phu thuoc timezone JVM.
Tai hien upstream 2054-05-07 cho ngay am 0: bo sung bracketing new moon trong
forward conversion, giu cong thuc thien van. Strict inverse round-trip chan
leap/month/day overflow. Round-trip la tinh nhat quan thuat toan, khong phai
chung minh lich su/chinh xac thien van doc lap cho tat ca nam.

Moc doi chieu doc lap:
- [Chinh phu / TP.HCM, Tet 2024](https://xaydungchinhsach.chinhphu.vn/danh-sach-cac-diem-ban-phao-hoa-tai-tp-hcm-dip-tet-nguyen-dan-giap-thin-2024-119240125193656008.htm): 9-10/2/2024 = 30/12-1/1 am.
- [Chinh phu / Thai Binh](https://xaydungchinhsach.chinhphu.vn/thai-binh-to-chuc-ban-phao-hoa-dip-tet-nguyen-dan-giap-thin-2024-11924010917395633.htm): 1-2/2/2024 = 22-23/12 am.
- [Thong bao nghi Tet 2025](https://xaydungchinhsach.chinhphu.vn/chinh-thuc-bo-ldtbxh-thong-bao-lich-nghi-tet-nguyen-dan-at-ty-va-nghi-le-nam-2025-119241203175029893.htm): 25/1-2/2/2025 = 26/12-5/1 am.
- 28/8/2022 = 2/8 am la fixture upstream, khong goi la nguon doc lap.

Lich su dia phuong/mui gio truoc lich Viet hien dai, tat ca fixture thang nhuan
tu lich chinh thuc doc lap va ngay ngoai dai ho tro chua duoc nghiem thu.

### Ket qua gate EVENT-02A

PG16.15 native cluster TEMP moi: baseline hai luot 1/1, focused 383/383,
range/calendar Asia 36/36, full clean install 1076/1076 (89 suites), 0 F/E/S,
BUILD SUCCESS. H2 fast 1044/1044 (87 suites), 0 F/E/S, BUILD SUCCESS; 32 tagged
cases bi loai bang selection, khong la PASS. Curl regression cu 48/48 PASS,
77 requests; curl anniversary moi chua chay trong gate nay. Backup restore
fake counts 6,1,1,1,1,4 khop. Evidence TEMP vietlineage-event-be-4dfex44e/
anniversary-gate-verified; runner exit 0/cluster da dung. Test timestamp so sanh
id/version/date thay vi doi nanosecond auditing khop timestamp(6); privacy
fixture dung process that de vao hold. Khong doi production privacy gate.

## EVENT-02B - contract da trien khai

IN_APP truoc, khong EMAIL/PUSH/SMS. Rule do clan owner quan ly; preference va
inbox chi cua JWT caller. Jobs bền vững, snapshot version, UTC due/lease/retry,
claim token va claim transaction commit truoc delivery transaction.
Dedup mot job/mot rule/recipient; da SENT khong gui lai khi Event doi version.
Quyen/privacy/location/preference duoc kiem lai tai delivery va inbox SQL
truoc pagination/count. Khong copy noi dung rieng tu vao thong bao.
Scheduler opt-in; khong bat provider hoac public endpoint de ep chay worker.

Routes (giu nguyen bay Event routes):

| Route | Quyen / input |
|---|---|
| GET .../events/{eventId}/notification-rules | Clan owner, Event con doc duoc |
| POST cung path | Owner; name, channel=IN_APP, triggerBeforeMinutes 0..43200, enabled, expectedEventVersion |
| PUT cung path/{ruleId} | Owner; full replacement tren + expectedVersion; noop cung tang rule version |
| GET /api/v1/notifications/preferences | Chi JWT caller; bon EventType, IN_APP default true neu chua co row |
| PUT .../preferences/{eventType} | Chi caller; channel=IN_APP, enabled boolean; user row lock + DB unique |
| GET /api/v1/notifications?page=0&size=20 | Chi caller, size 1..100, stable createdAt DESC/id DESC; SQL ACL chung content/count |
| POST .../notifications/{id}/read | Chi recipient con quyen doc; khong body/query; idempotent 204 |

Body/parameter la allowlist, khong coercion. EMAIL/PUSH/SMS bi tu choi 400,
khong im lang fallback. Khong co endpoint force worker/supplied userId/claim token.
Rule khong co destructive DELETE: disable qua PUT, giu dependency ledger.
PUT duoc owner yeu cau IN_APP thay the channel legacy ro rang; khong tra 200
nhung am tham giu EMAIL/SMS. Khong tu chuyen channel khi khong co request.

Planner xu ly toi da 100 rule IDs/tick bang keyset cursor; recipients ACTIVE
gom persisted owner va ACTIVE membership, khong dua role text lam quyen.
Default IN_APP true chi la thong bao trong app, khong la consent cho email/SMS.
Job duy nhat (rule,recipient), snapshot event/rule versions, dueAt Instant tu
startTime Asia/Ho_Chi_Minh. SENT khong gui lai khi sua ten/thoi gian; them rule
moi la quyet dinh nhac moi. PENDING/CLAIMED stale bi huy hoac replan; Event DRAFT,
CANCELLED, expired, hold/erased va rule disable khong duoc phat.
Rule 0 phut co grace 300 giay sau startTime de chiu polling delay, nhung khong
qua endTime neu Event co end. Rule lead >0 het han o startTime nhu cu. Day la
policy ky thuat IN_APP duoc ghi ro, khong la quy tac nghiep vu gia pha. Regression
kiem +1 giay duoc phat va +301 giay bi huy, khong dua sleep vao testcase.

Reservation REQUIRES_NEW commit truoc delivery REQUIRES_NEW. Lease 60 giay,
UUID token, stale capability khong finalize; toi da ba attempts, backoff 60 *
attempts giay. Worker crash het lease duoc reclaim; lan thu ba het lease thanh
FAILED, khong CLAIMED vinh vien. Notification + Delivery + job SENT commit
atomic; exception rollback roi ghi retry rieng, khong doi loi DB thanh 409 gia.

Delivery lock tree tang dan -> Event -> Location -> job -> user/membership.
Location lock first-touch, native scalar row lock truoc hydrate Event/job.
Kiem lai snapshot, published/future, ACTIVE, membership, preference, reference
visibility/hold truoc phat. Inbox SQL kiem lai ACL truoc paging/count; mark read
kiem lai sau lock. Noi dung generic, khong copy ten/description/PII/template.
Cancel/disable duoc reconcile o tick tiep theo va kiem lai ngay khi delivery;
khong tu xoa notification/job/dependent rows. Inbox an Event CANCELLED/hold.

Bat scheduler bang property `app.event-reminders.enabled=true` khi operator
chu dong chon (mac dinh khong co bean scheduler); delay mac dinh 30000 ms,
property `app.event-reminders.delay-ms`. Worker khong doi datasource/profile.
Gate automated tat scheduler, dieu khien now qua internal worker test, provider
mock. Test scheduler rieng dung context that, latch timeout, worker mock.

Bo sung integration retry anniversary sau detach: lookup immutable occurrence
key truoc khi khoa/hydrate Event, tra conflict thay vi duplicate-key 500 hoac
restore reference. Source legacy mang year va profile ALIVE khong duoc bien
thanh anniversary tuong lai; DTO canonical cung validate. Curl fixture dau
nhap source year bi 400/BAD_REQUEST that; sua fixture ngay/thang qua API that,
khong sua MemberProfileValidator hoac seed bypass de tao PASS.

Rui ro: chua benchmark recipient fan-out (planner moi rule doc toan bo eligible
recipient IDs), fairness/lease duoi tai lon va nhieu instance production chua
nghiem thu. Hai worker tren transaction/connection doc lap la test concurrency,
khong phai deployment hai process. Curl dung Tomcat test process rieng va
controlled worker time, khong chung minh wall-clock anniversary/scheduler cua
IntelliJ/production. Ngoai dai lich va lich su/vung mien can nguon doc lap them.

## Gate source cuoi - EVENT-01E.2 / 02A / 02B

Ngay ban giao 11/10/2026; Maven timestamp UTC 10/10. Runner exit 0, source
production/test/V1 khong doi trong luot gate nay. PG runtime query that 16.15,
binary Windows x64 tu PostgreSQL/EDB chinh thuc. Initdb/pg_ctl tao cluster TEMP
moi, chi 127.0.0.1:15436, bon DB fake legacy/focused/full/restore; khong cai
service, lay credential nguoi dung, connect DB dang dung hoac doc .env.
Trust chi trong cluster loopback tam co du lieu gia, khong la cau hinh production.

| Stage | Suites | PASS | Fail/Error/Skip |
|---|---:|---:|---|
| PG16 legacy snapshot + rehearsal opt-in | 1 | 1/1 | 0/0/0 |
| PG16 V1 cold-start focused, khong rehearsal | 1 | 1/1 | 0/0/0 |
| PG16 focused UTC | 25 | 413/413 | 0/0/0 |
| PG16 range/calendar Asia/Ho_Chi_Minh | 3 | 37/37 | 0/0/0 |
| H2 fast clean install UTC | 89 | 1071/1071 | 0/0/0 |
| PG16 V1 cold-start full, khong rehearsal | 1 | 1/1 | 0/0/0 |
| PG16 full clean install UTC | 92 | 1106/1106 | 0/0/0 |

Maven BUILD SUCCESS tat ca stage; hai clean install co halt-on-DDL-error,
0 DDL/schema error marker. Focused/full co 31 case Event concurrency cu,
mot anniversary va ba notification. Trong 35 tagged cases: 29 race cases
(26 Event, mot anniversary, hai notification), bon fault injection, mot FK
bypass-precheck va mot quan sat claim commit tren connection thu hai. Khong
goi toan bo 35 la race hoac toan bo 413/1106 la DB tests: suite gom unit,
serialization, MockMvc/JPA integration va concurrency.

H2 fast dung excludedGroups=postgres-concurrency cong khai: 35 case khong
duoc selected, khong tinh la PASS/skipped. Default Maven khong disable cac
suite do. H2 FK concurrency anomaly chua duoc sua; chi PG16 la gate cho race/FK.
Khong cong cac stage lap lai thanh tong test duy nhat. So voi baseline 01E.2:
63 test moi (36 anniversary/calendar, 27 notification); H2 fast them 59 case.

### HTTP that

Curl.exe tren Tomcat test process rieng, profile postgres/PG16.15: **68/68 PASS,
0 FAIL/BLOCKED, 98 requests**. Ba fake users register/verify email qua mail mock
roi login HTTP 200, distinct principals; khong seed bypass login gate.
48 case regression Event cu + 20 case anniversary/rule/preference/inbox moi.
Moi request lay status bang -w, parse JSON/assert payload hoac assert body rong
cho 204; JSON file UTF-8 khong BOM, --data-binary. JWT chi RAM/curl stdin,
khong in token/password/contact vao bao cao.

New cases kiem owner/member/unauthenticated, DRAFT/idempotent/publish,
external channel 400, caller preference opt-out, userId spoof rejection,
inbox generic/khong PII/cross-user read 404/self read 204 va cancel an count.
Worker chi duoc goi noi bo voi controlled now trong harness, khong endpoint
force delivery. Day khong la E2E IntelliJ/production hoac wall-clock scheduler.
Mail/Twilio/Goong/storage/evidence deu mock; khong SMS/mail/provider live.

### Database constraint that va backup

V1 -> Flyway migrate/validate -> Hibernate validate -> suite/curl tren DB rong,
khong Event DDL rehearsal. Baseline opt-in query pg_constraint/convalidated va
SQL truc tiep bo qua Java pre-check, assert named constraint/SQLSTATE:
- Bon ck_events_* va Event inbound FK validated; occurrence metadata check
  ck_event_occurrence_metadata, unique uk_events_occurrence_key (23505).
- ck_notification_rule_version (23514); preference unique
  uk_notification_preferences_user_type_channel (23505).
- Sau named constraints cua job validated: hai uniques, ba FKs, state check.
  Duplicate rule/recipient 23505, recipient FK 23503, status/claim/attempt
  invariants 23514, xoa rule co dependency 23503. Savepoint/rollback giu fixture.

PG dump custom fixture restore vao DB rong rieng khop fingerprint
**6,1,1,1,1,4,0,7,1**: events/donation/rule/media/history/four Event checks/
job rows/job constraints including PK/occurrence unique. Job rows bang 0 o
snapshot nay; backup verification khong chung minh restore ledger SENT duoi
tai van hanh hoac backup/retention production.

V1 hien tai 51 application/join tables, SHA256
FE6AF5BAFE2136E95046E7774DB4F06607A9BA8896EAC25CA323D6E61623BE09.
Legacy V1 snapshot van SHA256
28547AAB7FC6CECA5FF29516479DA1B0D1D2E71F2ECF74636D93E296D5F47E40.
Khong them V2/V3, repair/checksum/history hay migration vao DB dang dung.

### File va ban giao

Thay doi truc tiep 02: Event.java/Occurrence lookup repository; Anniversary
controller/DTO/service/calculator/calendar; NotificationRule/Preference,
EventReminderJob/enums/repositories; rule/preference/inbox controllers/services,
scoped errors/mapper/input/guard/worker/scheduler; V1 cho DB moi va MIT notices.
Tests: calendar/calculator/anniversary integration/race; notification 22
integration + ba concurrency/commit-observation + hai scheduler cases;
cold baseline SQL, immutable legacy snapshot, HTTP harness va verification runner.
Docs/memory cap nhat; cac thay doi 01A-01E/Location/gia pha co truoc duoc giu nguyen.
Khong refactor auth/storage hoac them FE/BRANCH/RSVP/donation/media feature.

Evidence luot source cuoi:
C:\Users\ngocp\AppData\Local\Temp\vietlineage-event-be-4dfex44e\backend-release-gate
(results.json, archived Surefire XML, pg-http.log, SQL metadata, dump, shutdown.log).
Runner exit 0, cluster test da dung, khong listener 15436. POM/application
config khong doi; chi docs/memory duoc cap nhat sau gate. Branch van
feat/clan-member-onboarding, HEAD 985bb692b8fd275086d4c7160f1f2c0c524c414d,
thay doi chua stage/commit, research/ untracked va khong co file tracked.
Khong commit/push, restart/kill IntelliJ hoac thao tac DB nguoi dung trong gate.

NOT TESTED: PG17 source moi, FE/UI, artifact IntelliJ/production, provider live,
rollout schema da co history, multi-process production/load/large fan-out,
restore ledger thuc te va official lunar fixtures cho moi nam/thang nhuan.
Scheduler production mac dinh off; operator can chon property va nghiem thu
van hanh truoc bat. Khong coi BE gate PASS la rollout/van hoa lich/production PASS.
