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
