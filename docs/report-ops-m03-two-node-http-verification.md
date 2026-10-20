# REPORT-M03 - Hai backend HTTP dung chung quota

Ngay kiem thu: 2026-10-16. Chi du lieu gia, providers mock, loopback va DB
PostgreSQL 16 TEMP moi. **Khong nghiem thu toan bo M03 hoac mo Report that.**

## Pham vi va cach chay

Them ba file trong `src/test` cua module moderation:
`ReportTwoNodeHttpVerification`, `ReportTwoNodeControl` va
`ReportTwoNodeControlTest`. Runner `Verify-Donation01F.ps1` co opt-in moi
`-VerifyReportTwoNode`, khong thay hanh vi cua cac opt-in cu. Khong sua main
Java, POM, migration, profile, ERD, DTO, tam API Report hoac ACL hien hanh.

Hai Spring Boot/Tomcat JVM chay tren hai cong loopback ngau nhien khac 8080,
chia se cung DB va signing key chi trong RAM/environment cua tien trinh test.
Node B restart tuan tu, khong bao gio co hon hai backend dong thoi. PID,
cong va quota instance UUID phai khac nhau. Kiem tra JDBC truoc Spring va
sau startup: PG major16, port15442, role test, database UUID `_report_http`,
`data_directory` dung root runner so huu. Khong Docker/DB15433/5432/IntelliJ.
`processes=2` trong summary la hai node dong thoi; ca luot khoi tao ba JVM
(node A, node B cu va node B sau clean restart), khong phai chi hai PID.

Nam tai khoan gia duoc register qua HTTP, login chua xac minh phai403,
xac minh email bang OTP tu MailService mock, login200 roi `/users/me` qua
node kia phai dung ID. Khong UPDATE emailVerified/passwordHash, seed JWT
principal hoac bo qua authentication. Moi request dung curl.exe `-w` lay
HTTP status rieng, JSON UTF-8 khong BOM qua `--data-binary @file`, parse het
JSON va assert body/status. JWT truyen stdin, khong command line/report;
request/response temp co the chua credential/token gia, chi nam trong root
ACL han che, xoa dung file trong finally; moi response cua luot xanh da
parse/assert truoc cleanup. Khong claim credential chua bao
gio xuat hien tren dia. Log status chi ghi METHOD, SETUP/REPORT va ma HTTP.

Giua hai node dung stdin JSON/ack file atomic; gate server-side sau JWT
verified va body guard. Khong fault header/endpoint moi. Latch/barrier co
timeout, xu ly request va connection that, khong outer test transaction.
Pacing attempt cho dung cong thuc refill + DB clock, timer co deadline;
khong UPDATE/refill/reset bucket de test xanh, khong sleep de dieu phoi race.

Test tai su dung transport prototype src/test da co (byte/response cap,
socket deadline/privacy headers). No chi duoc launcher test cai dat, khong
duoc ship hoac bat trong app that. Loi sau append charge va response overflow
cung chi duoc arm tu IPC server-side test, khong mo duong bypass tu client.

## Tinh huong HTTP

| Ca | Assertion do that |
|---|---|
| H01 | Nam user HTTP login200, ID khac nhau, JWT duoc node con lai xac minh. |
| H02 | 16 request giu dong thoi tren hai node, DB16 permits/2instances/4moi actor; request17 tra429 truoc principal bind. Completion that tra0permit. |
| H03 | Cung actor giu4 request xuyen hai node, request5 tra429; actor khac200, khong giai phong som4permit. |
| H04 | Bon case REJECTED van chiem rolling usage; hai target/UUID khac nhau tranh slot thu5: mot201/mot429, dung5charges. |
| H05 | Node B dung sach/restart PID-instance moi: bucket rows nguyen truoc request, JWT cu van hop le, case moi cung clan bi domain429 sau principal bind. |
| H06 | Actor het quota clan1 van tao duoc case clan2; khong nham actor-clan scope. |
| H07 | Cung binding race hai node: mot201/mot200, cung caseID, dung1charge. |
| H08 | Cung UUID nhung payload khac qua node kia:409, khong ghi de receipt. |
| H09 | Fault sau append charge tra500: case/history/audit/charge rollback, attempt debit van commit theo cong thuc; retry node kia201/+1charge. |
| H10 | Overflow response sau domain commit tra500; retry node kia200/cung ID/+0charge ke ca dang co3open cases. |
| H11 | Tren ca hai node: missing/invalidJWT401, member/outsider queue403, foreign own-detail404, own-list200; header gia actor khong doi principal, error khong leak private markers. |
| H12 | Store CLOSED thi ca hai node503, khong fallback node-local,9charges giu nguyen va0permits. |

Ket thuc:9reports/9charges/17sealed histories/17REPORT audits; full store
CLOSED, policy bindings bi go, hai server dong va chi owned PG cluster dung.
Dung sach khi0permit **khong** chung minh reclaim permit cua JVM crash.

## Focused da chay

Root artifact that (khong phai TEMP he thong mac dinh):
`E:\SEP_490\target\report-http2-e101b86d75ac`.
Chi TEMP/TMP cua child PowerShell runner tro vao root ignored moi nay do
o C it dung luong; khong doi user/system TEMP, giam guard runtime hoac xoa
artifact cu. Moi output con deu moi, `vietlineage-donation01f-*`, ACL rieng;
build trong `source/target` cua snapshot, khong clean workspace target.
Workspace `mvn clean` sau nay co the xoa root artifact nay; no khong phai
kho evidence ben vung. Khong tu cleanup/di chuyen root hoac claim retention.

`vietlineage-donation01f-http2-focus2`: PostgreSQL thuc dung **16.15**,
native initdb/pg_ctl loopback15442, legacy V1-V9. Runner exit0:

- Focus H2 **15/15**,2suites,29.444s, BUILD SUCCESS.
- Focus PG **15/15**,2suites,28.989s, BUILD SUCCESS. Day la cung4unit moi
  va11token-unit cases cu, khong phai15native races hoac30case duy nhat.
- HTTP **12/12 nhom,109curl requests**,0failure,9charges/0permits.
- 826POM/src inputs snapshot/workspace byte-identical. Full regression
  khong chay trong diagnostic-only nay; khong goi day la full release.

Luu rieng `vietlineage-donation01f-http2-focus1`, exit1: unit15/15 moi
engine PASS va10nhom HTTP dau PASS, sau do expectation outsider queue404
nhung actual403. Source `ReportTargetAccess.owner` quy dinh non-owner403;
chi sua expectation fixture thanh403. Khong thay business ACL de test xanh,
khong xoa red evidence hoac cong partial/rerun vao PASS count cuoi.
Gioi han diagnostic: khi status ngoai ky vong, helper hien tai log actual
status roi fail truoc parse body, finally van xoa response temp. Body cua
request403 ngoai ky vong o focus1 khong con de phan tich; khong tu dung lai
error message. Root cause fixture duoc doi chieu tu actual403 va source,
khong claim da kiem body cua request do.109responses cua moi luot xanh
deu dung expectation, duoc parse het va assert truoc cleanup.

## Full regression

`vietlineage-donation01f-http2-release`, runner exit0, PostgreSQL thuc dung
**16.15**. Chay opt-in `-VerifyFreshBaseline -VerifyWebsite -VerifyReport
-VerifyReportTransport -VerifyReportTwoNode`. Ba luot deu `mvn clean install`
voi JVM UTC, halt-on-DDL-error, provider mock, source snapshot rieng:

| Luot | Tests PASS | Suites | Thoi gian | BUILD |
|---|---:|---:|---|---|
| H2 fast |1853/1853|136|03:03|SUCCESS|
| PostgreSQL legacy V1-V9 |2081/2081|158|08:27|SUCCESS|
| PostgreSQL fresh V1-V6 |2081/2081|158|08:27|SUCCESS|

0failure/error/skipped/DDL error;452XML suite deu UTC/halt-on-DDL-error=true.
Hai tap case PG bang nhau, PG-only228/H2-only0.22native-tagged files bi loai
co chu dich khoi H2; H2 khong la PostgreSQL race proof. Bon unit control
moi chay du ca ba luot. Sau component regression,6native two-JVM cases
cu PASS trong25.93s legacy/25.99s fresh; khong goi do la12case moi.

HTTP hai node tren fresh **12/12 nhom,109curl requests**,0failure;
9reports/9charges/17sealed histories/17REPORT audits,0permits. Cung12nhom
da chay legacy o focused2, khong cong thanh24case duy nhat. Cac error status
500 o H09/H10 la fault co chu dich da assert DB, khong phai unexpected500.

Regression cung release:

- Baseline11/11; Donation132HTTP/168requests +restore16/SQL10 PASS.
- Website124HTTP/133requests +restore14/default5/SQL4 PASS.
- Report143HTTP +restore21/default7 =171case/217requests,8routes/SQL6 PASS.
  Archive403499bytes doc/restore duoc;72tables/63sequences/13reports/
  18sealed histories/40actors, full row/sequence/schema fingerprints bang
  nhau. Day khong la stale-restore reconciliation proof.
- Transport30/30,40curl+9raw socket,3case/3charge/0permit va0ERROR log;
  prototype van chi src/test, khong ship trong app that.

826snapshot inputs khop workspace. So baseline dau phien:823old POM/src
inputs nguyen byte, chi them3testJava,0delete; main/POM/resources/ca19SQL
khong doi. JAR da install co App/Admission moi1class,0two-node/transport/
synthetic helpers. PowerShell parser va2negative opt-in/mode guards PASS.
Scan974release log/XML/txt:0JWT lexical matches; ca3main/worker logs cua
new HTTP run khong co private email/password/description markers gia.
Khong coi lexical scan nay la formal secret/PII audit.

Cuoi luot: owned Java helpers0, ca3root focus1/focus2/release deu khong con
postmaster.pid,15442free. Chi dung process cua test; artifacts/DB gia van
luu rieng, khong physicalpurge hoac cleanupjob. Hai focused+release khong
ket noi DB15433/5432 hoac goi provider that; khong restart/kill IntelliJ.

Thay doi rieng phien nay:3testJava, runner, bao cao nay va memory.md.
Git van `feat/clan-member-onboarding`, HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`;12tracked modified/47untracked
entries gom thay doi co san,0staged/research tracked0. Khong commit/push.

## Gioi han va buoc tiep

Khong suy H2 PASS la PG race PASS, component result la curl HTTP status,
hoac nhan doi so test duy nhat khi chay hai lineage. Cac ca legacy/fresh
la rerun cung ma tran, khong phai24case HTTP moi.

Day la synthetic two-node HTTP subset, khong phai toan bo32M03/18native
acceptance. Chua crash HTTP worker giua in-flight/reclaim orphan permit,
stale restore reconciliation, cleanup48h/batch/boundary100000charges,
native Asia/Ho_Chi_Minh, exhaustive peer/proxy/header/pool/thread-queue,
history/query materialization cost, sustained load hoac wire SLA.
Khong TTL/PID-guess reclaim, khong xoa budget, khong chon policy/quyen moi.

M01 nguoi/kenh/quyen, M02 retention/key/backup, M04 provenance/action va
M05 rollout van NO-GO. Default real intake/key503, assessmentUNKNOWN,
actionunsupported, Sharing dong, bank/proof mock giu nguyen; khong hua moi
own-read503. Artifact luu rieng khong la durable retention/disposal proof;
khong purge/job hoac ap48hcounter/Sharing deadline cho evidence Report.
Flyway warning muc ho tro PostgreSQL16 la warning dependency cu, khong
nang POM trong task nay. Khong commit/push, restart/kill IntelliJ, ap schema
DB dang dung, goi provider that hoac thay doi research/.
