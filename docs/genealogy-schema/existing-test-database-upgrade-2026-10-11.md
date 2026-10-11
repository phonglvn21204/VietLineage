# Bao cao nang cap vietlineage_test - 2026-10-11

## Nguyen nhan va pham vi

Log IntelliJ do nguoi dung cung cap dung profile postgres, PostgreSQL 16.15,
localhost:15433/vietlineage_test. Loi goc la public khong rong nhung chua co
flyway_schema_history. Loi repository/JWT/Tomcat la he qua khoi tao context.
Canh bao Flyway 9.22.3 ve PG16 khong phai nguyen nhan startup that bai.

Nguoi dung chon GIU DU LIEU va nang cap DB hien tai. Chi thao tac tren container
vietlineage-pg16-test, image postgres:16, DB test neu tren va cac ban sao rieng.
Khong truy cap localhost:5432/vietlineage. Khong restart/kill IntelliJ,
khong doi source nghiep vu, V1, application config, ERD, password hay quyen user.

## Backup va rehearsal

Thu muc evidence/backup ngoai Git, ACL chi tai khoan Windows hien tai va SYSTEM:
`%LOCALAPPDATA%\VietLineage\backups\schema-upgrade-20261011-e8fe63da`.

- Truoc nang cap: vietlineage_test.before.dump, 171956 bytes, custom pg_dump.
  SHA256: 8EC2924B4C315D621403E8474CFF3BC83C78AF4FC762716A22EA5D4C27900AD1.
  pg_restore TOC doc duoc; da restore thanh cong vao DB rieng de rehearsal.
- Sau nang cap: vietlineage_test.after.dump, 244113 bytes.
  SHA256: 0E406E683C9CFA9A7A8A5A05584505E988A845EF24040F68555BE07C5D52C424.
  File ton tai va pg_restore TOC doc duoc; chua restore lai dump SAU nang cap.
- Rehearsal cuoi: genealogy_upgrade_ready_20261011_e8fe63da, restore tu backup
  truoc nang cap, chay dung hai script cuoi trong mot transaction. Cac ban sao
  trung gian duoc giu rieng, khong thay the DB nguoi dung.
- DB so sanh V1 rong: genealogy_target_20261011_e8fe63da. V1 chi duoc chay
  truc tiep o DB rong nay va cac DB regression moi, KHONG tren DB giu du lieu.

## Thuc hien tren DB goc

Truoc cutoff: khong listener 8080, khong session khac tren vietlineage_test,
fingerprint 43 bang khong doi, 41 sequence cu khop ban restore.

Chay bang psql trong container, local socket, khong password tren command line:

```text
psql -X -U vl_test -d vietlineage_test -v ON_ERROR_STOP=1 -1
  -f /tmp/vl-genealogy-upgrade-e8fe63da.sql
  -f /tmp/vl-event-upgrade-e8fe63da.sql
```

Hai file la upgrade-from-main-65f8d77.sql co san va continuation moi
upgrade-event-notification-media.sql. Commit DDL thanh cong; khong reset/drop
DB, khong xoa du lieu, khong auto baseline/update/repair. Script moi tu choi DB
ngoai allowlist, PG khac 16, history da ton tai va partial/replay upgrade.

Sau metadata va startup gate truoc baseline, maintenance CLI Java voi JVM UTC
rebuild-search va dry-run deu profiles=0/missing=0/changed=0. Mark-baseline bang
Flyway API co san thanh cong: dung mot row version=1, type=BASELINE, success=true.
Khong ghi SQL gia vao history va khong chay V1 de tao lai bang da co.

## Schema va bao toan du lieu

- 43 -> 52 bang ung dung, khong tinh flyway_schema_history.
- Chinh bang moi: member_names, sibling_order_assertions, relationship_evidences,
  member_account_links, member_merge_records, member_privacy_requests,
  family_tree_kinship_terms, event_reminder_jobs, event_media_uploads.
- 569 cot/type/nullability va 269 constraint semantics/validation khop V1 rong.
  93 index = 91 cua V1 + hai index legacy idx_clans_owner/idx_locations_clan_type.
- Hai default Location legacy OTHER/MEMBERS_ONLY duoc GIU NGUYEN; V1 rong khong
  khai bao chung. Identity/default khac khop; khong ALTER de xoa default legacy.
- 20 CHECK enum cu khong doi. pg_dump reparse array cast thanh per-element cast,
  nen raw pg_get_constraintdef khac chuoi V1; doi chieu chi canonicalize cast
  varchar/text tuong duong, giu nguyen column, enum values/order va predicate.
  CHECK relationship legacy duoc thay theo script gia pha lich su da co.
- Named uk_users_verified_phone, uk_event_media_pair va hai Location CHECK
  ton tai/convalidated=true. Khong xoa constraint cu chi de doi generated name.
- Sau startup cuoi: row counts/fingerprint cua TOAN BO COT CU trong ca 43 bang
  khong doi; 41 sequence cu khong doi. Counts tham khao: users=293, clans=119,
  events=1, family_trees/members/relationships=0. Khong xuat gia tri PII.
- Event cu giu cot cu, nhan OTHER/DRAFT/version=0; khong auto publish.

## Kiem thu thuc te

PostgreSQL dung: **16.15 (Debian 16.15-1.pgdg13+2)**, Docker container da co.

| Gate | Database | Ket qua |
|---|---|---|
| Full clean install UTC | genealogy_upgrade_retry_20261011_e8fe63da, rong moi | 1159/1159, 95 suites, BUILD SUCCESS, 03:36 |
| Startup truoc baseline, Flyway off/validate | Ban restore rehearsal cuoi | 1/1, BUILD SUCCESS |
| Startup sau baseline, Flyway on/validate | Ban restore rehearsal cuoi | 1/1, BUILD SUCCESS |
| Startup truoc baseline, Flyway off/validate | vietlineage_test da upgrade | 1/1, BUILD SUCCESS |
| Startup sau baseline, Flyway on/validate | vietlineage_test da upgrade | 1/1, BUILD SUCCESS |

Full lenh: mvn clean install -Duser.timezone=UTC
-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true
-Dapp.event-reminders.enabled=false -Dspring.test.context.cache.maxSize=8
-Dgroups= -DexcludedGroups= -DskipTests=false -Dmaven.test.skip=false.
Pool min-idle=0/max=10 chi override env cua process test. Du 45 tagged cases
(31 Event, 1 anniversary, 3 notification, 10 media), khong exclude/skip assertion.
Moi gate cuoi: 0 failure/error/skip va 0 DDL error marker. Khong cong 4 lan
chay cung mot startup test thanh 4 test case nghiep vu moi.

Startup gate opt-in ExistingDatabaseStartupVerification dung profile postgres,
random port loopback, curl.exe health that HTTP200/JSON UP, Hibernate validate,
kiem history/named constraints va verifyNoInteractions cac provider mock.
Khong seed fixture len DB giu du lieu; scheduler va mail health probe tat trong
test. Khong goi SMS/mail/Goong/S3 that. H2 KHONG CHAY LAI trong phien fix nay;
1114/1114 fast pre-push trong memory la evidence phien truoc, khong ket qua moi.

Loi trung gian duoc giu trong evidence: full dau 1159 tests/0 failures/17 errors
o MyProfileIntegrationTest vi qua max_connections=100 (SQLSTATE 53300).
Chay lai DB rong voi context-cache bound/pool min-idle=0 thanh cong, khong sua
business/assertion. CLI khong JVM UTC bi PG tu choi TimeZone Asia/Saigon
(SQLSTATE 22023); them -Duser.timezone=UTC thi dry-run/rebuild/baseline PASS.

## Ban giao va gioi han

Flyway enabled va Hibernate validate trong config van nguyen. V1 SHA256 van
9ED9335A674ED9F684F5F0F6792BE395ED76A745252F51D8A55F86A6B9B0BFD2.
Nguoi dung co the bam Run lai config postgres trong IntelliJ; AI khong restart.
Startup/health tren process test khong phai nghiem thu SMTP, S3/R2 hay scheduler
van hanh. Chi DB test nay duoc nang cap; production/DB co history cu khac can
inventory va migration duyet rieng. Khong thay V1/repair sau baseline nay.
Tai thoi diem ket thuc phien FIX truoc yeu cau push: research van untracked,
khong stage/commit/push, HEAD 0af3ec8 tren feat/clan-member-onboarding.
Backup co du lieu rieng tu: khong dua vao Git.

## Kiem tra truoc commit/push theo yeu cau

Nguoi dung yeu cau ban giao dung 5 file fix DB sau phien fix. Fetch origin va
push dry-run PASS; khong merge origin/main moi e46f517 hoac push main.
H2 fast clean install UTC/halt-on-DDL-error: **1114/1114 PASS**, 91 suites,
0 fail/error/skip/DDL marker, BUILD SUCCESS, 07:57. Loai cong khai 45 tagged
postgres-concurrency cases; khong coi fast subset la full H2/race proof.

Chay tren source git archive HEAD + overlay dung 5 file tai TEMP checkout rieng,
khong research/.env. Luot workspace dau bao 1082 tests/3 class-discovery errors
khong tim @SpringBootConfiguration; XML luc archive chi con8 suites/40 tests,
nen khong dung partial XML de bao tong test. Khong ket luan chac chan IntelliJ
gay loi va khong sua Java/assertion; source rieng rerun PASS. Evidence TEMP:
vietlineage-dbfix-push-isolated-20261011-6a90c4ce. PG16.15 full1159/1159 va
startup1/1 duoc doi chieu tu evidence phien fix, KHONG chay lai tren DB giu data.
Allowlist stage chi README/report/SQL continuation/memory/startup test, khong
V1/config/production Java/research/backup/.env. Khong restart/kill IntelliJ,
khong goi provider that; push Git khong tu nang cap DB cua dong doi.
