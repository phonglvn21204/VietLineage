# Donation - Ban giao Git rieng, 2026-10-14

## Pham vi

Nguoi dung yeu cau push rieng Donation truoc cac task tiep theo. Commit gom
Donation 01A-01G/OPS/LOAD, tai lieu va test, migration legacy V2-V4,
fresh one-V1/bootstrap guard, generator/snapshot va hai file classifier FK Event
can cho campaign Donation. Tien van donor -> tai khoan nhan; VietLineage khong
giu/chuyen/hoan tien. Nguon bank that/proof that tiep tuc fail-closed/mock.

Khong gom Website/Sharing/Report, SecurityConfig, ban sua version gia pha,
FreshPostgresUpgradeStrategy, fresh-upgrades hoac legacy V5-V7, research,
.env, dump, log, binary hay target. Khong merge main, push main/force-push,
restart IntelliJ, ap migration len DB dang dung hoac goi provider that.

## Tach Index

- Production Donation giong snapshot LOAD-01 da verify; khong rewrite nghiep vu.
- Bon helper Donation dung chung lay tu snapshot LOAD-01 truoc Website.
  Phan tich hop Website trong workspace duoc giu nguyen, khong revert/xoa.
- Runner staged chi co Donation/fresh baseline/load opt-in; runner workspace
  van giu cac mode Website/Sharing cho lan ban giao rieng.
- memory.md staged giu lich su Donation va noi dung da co o HEAD, khong dua
  lich su Website/Sharing moi vao commit. memory.md workspace giu day du.
- Doi EOF-only 31 file (27 Java/4 docs), khong doi noi dung token.
- .gitattributes pin EOL cua 9 protected SQL, giu byte hash/provenance:
  V1 legacy va archive CRLF; V2-V4/fresh V1 va archive con lai LF.
  Original V1 Git blob, SQL va Flyway checksum khong thay doi.
- Export staged index voi core.autocrlf=false: baseline generator PASS,
  9/9 protected SQL byte hashes khop. Khong regenerate migration.

## Ket qua da chay

| Gate | Actual | Ket qua |
|---|---|---|
| Focused H2: Donation + AUTH/privacy | 192 tests / 7 suites | PASS, BUILD SUCCESS, 04:01 |
| Focused PostgreSQL 16.15 | 192 tests / 7 suites | PASS, BUILD SUCCESS, 02:54 |
| Full H2 fast clean install UTC | 1436 / 108 suites, 305 Donation | PASS, BUILD SUCCESS, 04:45 |
| Full PG16 legacy V1-V4 clean install UTC | 1520 / 119 suites, 344 Donation | PASS, BUILD SUCCESS, 04:54 |
| Full PG16 fresh one-V1 clean install UTC | 1520 / 119 suites, 344 Donation | PASS, BUILD SUCCESS, 03:21 |
| Final index checkout H2 clean install UTC sau EOF-only | 1436 / 108 suites | PASS, BUILD SUCCESS, 03:24 |
| Native baseline/schema/refusal | 11 | PASS |
| Real curl HTTP Donation | 132 cases / 168 requests | PASS |
| Restored HTTP | 16 cases / 16 requests | PASS |
| Native restored named constraints | 10 | PASS |

Tat ca Maven gates: 0 failures/errors/skipped/unexpected DDL markers, XML/log
counts khop; halt-on-DDL-error bat. H2 fast loai cong khai 84 tagged native cases
(khong sua H2 FK anomaly). Hai PG lineage co cung tap testcase, H2-only=0.
Khong cong focused/repeated H2/HTTP/native probes thanh tong JUnit duy nhat.

Native gates dung snapshot truoc EOF-only; sau formatting, ca 631 production
va 173 test .class files cua final index build byte-identical voi native build
(0 differences), cung protected SQL bytes. Day la bang chung chung code da bien
dich, khong goi formatting la sua logic. Khong chay lai opt-in LOAD-01; 5 load
cases va timings trong bao cao LOAD la evidence lich su 12/10.

## Moi truong va an toan

Native PostgreSQL 16.15, initdb/pg_ctl owned TEMP cluster moi, chi loopback15442,
role/test database rieng va ephemeral Tomcat port khong8080. Hibernate validate,
both lineage/schema gates va runtime datasource/server/data_directory duoc
kiem tra. Khong ket noi localhost15433/vietlineage_test hoac localhost5432.

Ba tai khoan gia register/verify-email qua mail mock/login HTTP200 va userId
khac nhau; khong SQL bypass emailVerified/passwordHash. JWT/OTP trong RAM/stdin,
khong report credential/PII. Mock upload8/seal8 observe commit bang connection
vat ly doc lap/ngoai transaction; download3 ngoai transaction; shared
Twilio/Goong/storage/evidence zero calls. Khong SMS/email/cloud/bank that.

Native snapshot644 source/resource/POM inputs byte-match truoc/sau verification.
Runner exit0; owned cluster da stop, postmaster.pid absent, owned helpers0 va
listener15442=0. Evidence/log/dump fake ngoai Git, access restricted.
Diagnostic dau runner dung vi ten nhanh rong o detached HEAD truoc initdb/test;
dung branch scratch codex de verify, khong sua business guard. Parser/index EOF diagnostics
da sua truoc commit; khong ghi cac diagnostic nay thanh testcase PASS.

## Gioi han va Ban giao

Ngan hang/nguon sao ke/storage-retention-backup that chua duyet; khong production
acceptance, khong binary proof DR, khong rollout DB hien tai. Push source co
migration KHONG la approval restart backend de Flyway ap pending migrations.
Gia pha version fix/Website/Sharing/Report/research duoc giu local de ban giao
rieng. Khong co thay doi source nghiep vu Donation trong phien Git nay ngoai EOF.

Nhanh dich: feat/clan-member-onboarding. Commit duoc tao sau cac gate tren;
SHA va ket qua push duoc bao truc tiep sau khi Git tra ve, khong tu dien truoc.
