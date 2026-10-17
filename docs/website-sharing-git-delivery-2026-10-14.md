# Website/Post va Sharing - Ban giao Git rieng, 2026-10-14

## Pham vi

Nguoi dung duyet push Website/Post truoc, Sharing sau, thanh hai commit rieng.
Base la Donation f0572b8 va FamilyMember version 830c08e da push.
Khong merge/push main, force-push, restart IntelliJ hoac rollout DB dang dung.
Report va research/ khong nam trong hai commit; khong dua .env, log, dump,
binary hay target vao Git. Nguon bank/proof that van fail-closed/mock.

## Website/Post

Ban tach lay module Website/Post va bon helper schema/restore tu snapshot
01C release a4 da verify, khong copy de len Donation hay FamilyMember version.
Workspace giu nguyen ban Sharing moi hon; chi staged index dung ban truoc Sharing.
Giu 15 route PRIVATE, owner/member ACL, lifecycle, DTO, SQL paging va version.
SecurityConfig va AccessCode chua thay doi o commit nay.

Legacy V5/V6 va fresh V2/V3 giu nguyen byte, guard target 3.
V1-V4/fresh V1/archive khong doi. EOL pin cho bon SQL moi; hai foundation SQL
co blank EOF lich su duoc giu nguyen va khai bao whitespace=-blank-at-eof,
khong sua migration chi de lam sach diff. Bootstrap-only target 1 van giu.
Source push KHONG la phe duyet Flyway pending migrations tren DB dang dung.

| Gate chay lai tren ban tach | Actual | Ket qua |
|---|---|---|
| Focused H2 Website/Post + AUTH/version | 158 / 8 suites | PASS, BUILD SUCCESS |
| Focused PostgreSQL 16.15 | 187 / 12 suites | PASS, BUILD SUCCESS |
| Full H2 fast clean install UTC | 1570 / 114 suites | PASS, BUILD SUCCESS, 09:02 |
| Full PG16 legacy V1-V6 clean install UTC | 1683 / 129 suites | PASS, BUILD SUCCESS, 12:52 |
| Full PG16 fresh V1-V3 clean install UTC | 1683 / 129 suites | PASS, BUILD SUCCESS, 11:49 |
| H2 Post/time regression Asia/Ho_Chi_Minh | 82 / 3 suites | PASS, BUILD SUCCESS |
| Native historical baseline/refusal | 11 | PASS |
| Real curl Donation regression | 132 / 168 requests | PASS |
| Restored HTTP / native named constraints | 16 / 10 | PASS |

Moi luot tren 0 fail/error/skip/DDL marker; XML/Maven counts match. Hai PG case
sets giong nhau, PG-only 113/H2-only 0; H2 fast loai tag cong khai, khong la
bang chung H2 race engine da sua. Khong cong focused/timezone/HTTP vao full.
691 source/resource/POM inputs byte-identical before/snapshot/after; staged
checkout SQL hashes khop. PostgreSQL native TEMP moi, trust-auth role test,
loopback 15442; Java17.0.16/Maven3.9.9, tat ca provider mock.

Evidence: TEMP/vietlineage-donation01f-websitepush-91705015c1e84f12bf8750329eab3dc3.
Timezone/index export: TEMP/vietlineage-website-post-index-27aeae1ef75f42ccb5d7abcd66eb3250.
Khong claim Website standalone 22 route o ban PRIVATE nay; Donation HTTP la
regression, khong thay Website HTTP. Sharing/Website HTTP se o ban tiep theo.

Sharing chua nam trong commit Website/Post nay. Ket qua cua cac bao cao
01A-01C la lich su; bang ban giao nay chi ghi nhung luot vua chay lai.

## Sharing

Commit Website/Post c032e260928773251dd012caf4bb206611554a1a da push va
ls-remote khop HEAD, ahead/behind 0/0 truoc khi tach ban Sharing.
Ban Sharing lay dung source hien tai; khong rewrite business, API/DTO/ACL.
Gom access-code/grant/limiter, guarded local fake policy/transport/artifact
controls, test/recovery/load harness va ho so OPS. Giu 22 routes; production
UnapprovedWebsiteSharingPolicy van 503, LocalProtectedSharingPolicy khong la bean.
Operator/reviewer/intake chua duoc chot, khong activation hay production rollout.
Legacy V7/fresh V4 giu raw hashes, guard target 4; V1-V6/fresh V1-V3 bat bien.

| Gate chay lai tren ban Sharing | Actual | Ket qua |
|---|---|---|
| Focused H2 Sharing/local controls + AUTH | 111 / 10 suites | PASS, BUILD SUCCESS, 04:03 |
| Focused PostgreSQL 16.15 | 135 / 13 suites | PASS, BUILD SUCCESS, 05:56 |
| Full H2 fast clean install UTC | 1642 / 121 suites | PASS, BUILD SUCCESS, 09:25 |
| Full PG16 legacy V1-V7 clean install UTC | 1782 / 139 suites | PASS, BUILD SUCCESS, 05:59 |
| Full PG16 fresh V1-V4 clean install UTC | 1782 / 139 suites | PASS, BUILD SUCCESS, 05:05 |
| H2 Sharing/policy Asia/Ho_Chi_Minh | 55 / 3 suites | PASS, BUILD SUCCESS |
| Real Website curl HTTP | 124 / 133 requests / 22 routes | PASS |
| Website restore / real default-policy / native SQL | 14 / 5 / 4 | PASS |
| Concrete-policy two-JVM/restart/restore recovery | 15 / 118 requests | PASS, activation=false |
| Donation HTTP / restored HTTP / native SQL regression | 132 / 16 / 10 | PASS |
| Historical baseline/refusal regression | 11 | PASS |

Moi luot 0 fail/error/skip/DDL marker, XML/log counts match. Hai PG case sets
equal, PG-only 140/H2-only 0. 738 source/resource/POM hashes byte-identical
before/snapshot/after, runner exit 0, owned cluster stopped, test port 15442 free.
Final staged checkout: 737 src inputs raw-byte equal; only pom.xml has LF/CRLF
difference, parsed XML equal. Native/index builds: 693 main and 232 test classes
byte-identical. No POM change is staged; no source/assertion adjustment needed.
Provider mock only; khong DB15433/5432, IntelliJ8080, .env hay research.
Counts la tung luot, khong cong repeat/timezone/HTTP vao full JUnit.

Native local 8-case JUnit suite cung thuc thi cac curl controls; cac assertion
HTTP long trong suite khong la JUnit test moi. LOAD-01 scale/throughput harness
duoc ban giao nhu source da co, KHONG rerun load opt-in trong lan push nay;
WebsiteLoad/Load=null trong summary. Historical load reports khong la run moi.

Evidence: TEMP/vietlineage-donation01f-sharingpush-cc566af134194656975bc6cc83e5a019.
Timezone/index export: TEMP/vietlineage-sharing-index-768bd8e243bf41d69f926481280acdbd.
Native Windows PG16.15 initdb/pg_ctl moi, trust-auth role fake, loopback15442;
Java17.0.16/Maven3.9.9. Khong co service/database production duoc tao hoac sua.

## Gioi han va Cleanup

Source push khong phe duyet Flyway pending migrations tren DB dang dung, real
sharing/provider, PUBLIC/PII, browser/FE, mixed-key/rotation/independent-clock,
network partition, production SLA, binary erasure/DR hay Report implementation.
H2 engine anomaly van con; native race PASS khong la H2 race fix.
Report docs/logic/schema va research khong duoc stage; memory workspace day du
duoc giu, staged memory chi scope Website/Sharing va cac commit da co.

Stop/ACL/expiry khong la physical purge. Whole-run purge KHONG duoc thuc hien
trong lan ban giao nay. Exact Sharing evidence root moi o tren co ACL rieng,
created 14/10/2026 22:34:21 VN, cutoff 21/10/2026 22:34:21 VN; operator can
cleanup va absence proof, chi giu aggregate report sau do. Index/timezone export
moi o tren cung can cleanup trong tran nay. Nam root cu van theo exact inventory
trong sharing-recovery report va han 20/10/2026 22:14 VN, KHONG gia han.
Khong workaround tool-policy block, prefix delete, reminder/job hay cam ket purge.
