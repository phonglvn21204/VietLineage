# SHARING-ENABLE-01 - Scoped local fake sharing

Ngày: 2026-10-13. Policy `VL-SP-LOCAL-PROTECTED-v1`.
Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c`, không commit/push.

**Implementation cho fixture local có guard, không activation vận hành.**
Default `UnapprovedWebsiteSharingPolicy` vẫn503. Không bean/profile/environment
flag mới để bật policy này trong backend thường. Người/kênh intake độc lập và
activation sign-off chưa được cung cấp; không để runtime sharing mở sau test.

Tham khảo [policy đã duyệt](sharing-policy-01-local-protected.md),
[baseline docs-only](sharing-policy-01-handoff.md),
[OPS checklist](clan-web-ops-01-acceptance-checklist.md).

Follow-up ngày14/10: [SHARING-RECOVERY-01](sharing-recovery-01-verification.md)
thêm evidence riêng cho concrete policy qua two-JVM/restart/restore. Các mục
NOT TESTED ở bảng13/10 dưới đây là historical baseline; xem follow-up cho current
finite coverage, không tự biến thành operational/production PASS. Người dùng
xác nhận chưa chốt operator/reviewer/intake, chỉ test và giữ sharing đóng.

## 1. Phạm vi triển khai

- `WebsiteSharingPolicy` thêm default hooks theo audience/publication/code/exchange/
  scope/grant. Ba service Website/Post/Sharing gọi hooks; default gate cũ giữ.
  Không đổi22 endpoint, DTO, quyền owner/member hoặc lifecycle.
- `LocalProtectedSharingPolicy` là concrete class không Spring bean: run có
  start/deadline tối đa7 ngày, key riêng>=32 byte, exact reviewed Website/Post
  revisions. Chỉ PROTECTED, tối đa16 Post đã review; không approve-all, không
  tin client flag, không tự chứng nhận nội dung sạch/đã có consent.
- `LocalSharingReads` áp scope/audience/version/text vào SQL projection và cùng
  predicate cho content/count trước paging. PUBLIC có sẵn và revision khác không
  được guest đọc; quyền authenticated member không bị đổi.
- Code cần expiry tường minh `now < expiresAt <= now+3600s`, maxUses=1; exchange
  kiểm issuance/scope/window. Grant giữ<=900s và<=code expiry. Core lock, epochs,
  current owner, revoked state, durable quota và counter không bị thay.
- `LocalSharingRuntime` kiểm context/connector thật bind127.0.0.1, port khác8080,
  datasource metadata PostgreSQL16, role/URL và `data_directory` thuộc cluster mới.
  Native test guard kiểm target trước Spring/Flyway; runner scrub overrides và
  chỉ chạy source snapshot trong TEMP. Đây là controlled harness, không bộ guard
  tổng quát cho mọi cấu hình datasource/JNDI/proxy có thể có trong production.
- Transport đăng ký tường minh chỉ ở test runtime mới: Website JSON64KiB,
  exchange4KiB, Post JSON1MiB, header8KiB; reject compressed body, GET/HEAD body,
  non-loopback; bounded byte read kể cả chunked trước String conversion.
  Tomcat connection/upload idle timeout5s. **Không deadline5s cho toàn request/
  transaction; slow-drip/sustained load chưa được chứng minh.** Auth và module
  khác không tự nhận body limit của Website.
- `LocalSharingArtifacts` tạo flat directory mới owner-only trên Windows, marker/
  file identity và inventory; không nhận directory cũ hoặc recursive purge.
  Chỉ dispose sau helper đã dừng, validate toàn inventory trước xóa và kiểm absence.
  Curl dùng UTF8 noBOM body file, status riêng `-w`, header secret qua stdin,
  parse response trước dispose; token không đưa vào report hoặc command args.

Không sửa POM, application config, SQL/migrations, ERD, current DB15433/5432,
IntelliJ/8080, research hoặc feature khác. Không gọi provider thật.

## 2. Kiểm thử và các lỗi đã sửa

H2 policy/SQL fixtures mock runtime witness; không gọi H2 là native attestation.
Native suite dùng Tomcat RANDOM_PORT loopback và PostgreSQL16 cluster mới15442;
providers đều mock. Real HTTP register/email verification/login của hai fake
accounts dùng mock mail, không SQL sửa emailVerified/passwordHash.
Policy port test delegates vào concrete implementation; clock vẫn là fixture
clock có kiểm soát. Không gọi đó là production clock/key recovery certification.

Hai lượt đỏ được giữ trong lịch sử, không cộng như PASS:

| Lượt | Kết quả thực tế | Nguyên nhân / sửa |
|---|---|---|
| H2 đầu |140 tests,0 failures/3 errors/0 skips; BUILD FAILURE; full chưa chạy |Java17 Windows `BasicFileAttributes.fileKey()` null. `LocalSharingArtifacts.key` thêm fallback `fsutil file queryfileid` read-only, không shell, có timeout và stop/wait helper. |
| Native đầu |H2 focused140 PASS; PG focused148 tests,0 failures/8 errors/0 skips; BUILD FAILURE; full chưa chạy |MockMvc trong real servlet context có servlet name rỗng. `LocalSharingHttpConfiguration.localDispatcherMapping` dùng registered DispatcherServlet name; không sửa SecurityConfig. |

Lượt xác minh cuối dùng Java17.0.16/Maven3.9.9, PostgreSQL16.15 native cluster mới
127.0.0.1:15442, trust-auth test role riêng, Hibernate validate/Flyway test-only.
Maven UTC/halt-on-DDL-error, scheduler off, source/resource/POM snapshot riêng.

| Gate | Suites / tests | Fail / Error / Skip | Kết quả |
|---|---|---|---|
| Focused H2 UTC |11 /140 |0 /0 /0 |BUILD SUCCESS,04:07. |
| Focused PostgreSQL16 UTC |12 /148 |0 /0 /0 |BUILD SUCCESS,02:16. |
| Full H2 fast clean install UTC |121 /1642 |0 /0 /0 |BUILD SUCCESS,03:12. |
| Full PG legacy clean install UTC |139 /1782 |0 /0 /0 |BUILD SUCCESS,07:35. |
| Full PG fresh clean install UTC |139 /1782 |0 /0 /0 |BUILD SUCCESS,10:50. |

Runner exit0, XML/Maven counts match,0 DDL error markers. Case sets legacy/fresh
equal; PG-only140/H2-only0. Source snapshot737 inputs byte-equal before/snapshot/
after; final read-only recheck cũng737 match. Website subset focused H2/PG116/124,
full H2/PG184/238 đã nằm trong tổng. Native curl40 assertions được lặp thành công
ở focused, legacy full và fresh full, không120 distinct cases. Không chạy lại
LOAD/two-JVM suites riêng; không UTC+7/browser/real-provider acceptance mới.

H2 fast loại18 native-tagged suites, không tính là skip/PASS;132 historical
native-only cases và8 local native cases cần PG. New H2 policy/SQL/transport/
artifact cases25 đã nằm trong140/1642; không cộng lại. Native local suite8 gồm6
inherited integration cases, một race MockMvc/PG và một real curl test.

Curl policy mới:40 request có HTTP status/data assertions, hai fake accounts
verified/distinct qua flow HTTP thật với mock mail2; không gửi email thật. Gồm
no-grant404, code caps400/1h1use, re-exchange404, grant-as-JWT401/invalidJWT401,
guest projection/paging, oversized chunked413/gzip415/header400, unpublish và
site/list/detail404, PUBLIC503, close policy vẫn authorized PRIVATE200.
Header quá trần bị Tomcat400 HTML trước servlet: chỉ assert status/no reviewed
content, không falsely claim JSON cho container error. Không cộng40 request
vào JUnit count hoặc gọi MockMvc race là HTTP race.

Regression harness cũ chạy riêng với mock approved policy: Website124 HTTP cases
/133 requests/22 routes, restore14/default-policy5; Donation132 cases/168 requests,
restore16; baseline/schema11, restored SQL constraints14 (4 Website).0 failure/
blocked. Đây không new-policy restore/restart/two-JVM acceptance hoặc bank thật.

## 3. Acceptance mapping

Không đánh dấu toàn bộ24 SP PASS từ vài test. Mỗi row còn giới hạn cần giữ:

| ID | Evidence triển khai/test | Giới hạn còn lại |
|---|---|---|
| SP-01 |Default gate regression; close policy vẫn cho authorized PRIVATE/stop |Missing operational manifest không có autoactivation route. |
| SP-02 |Native target guard + actual connector/metadata attestation |Không exhaustive mọi datasource override; topology khác chưa test. |
| SP-03 |Exact scoped revisions, unreviewed/edited rows denied |Human content review/synthetic certification chưa thay bằng algorithm. |
| SP-04 |PUBLIC audience denied; reviewed Website/Post publication hooks |Không dùng local policy cho PUBLIC. |
| SP-05 |PUBLIC existing row denied site/list/detail; projection/count scope |New-policy restored snapshot chưa chạy. |
| SP-06 |Absent/>3600s/>1use400; valid code1h/1use |Chỉ local scoped policy, core unapproved vẫn503. |
| SP-07 |Native two-thread single-use race, independent transactions |MockMvc race, không two-JVM/real HTTP race mới. |
| SP-08 |Expiry, foreign detail/no grant, grant-as-JWT/invalidJWT |Không mọi revocation race/order với policy mới. |
| SP-09 |Committed re-exchange404, usedCount giữ1 |Lost TCP response recovery/new-code rehearsal chưa riêng. |
| SP-10 |Curl hai fake verified accounts, distinct IDs, member read |Không real identity/production email provider. |
| SP-11 |Unpublish rồi guest site/list/detail denied |Owner unavailable/revoke hai thứ tự mới chưa đủ. |
| SP-12 |Strict Website/Post projection và separate JWT boundary |Không new policy E2E mọi private module. |
| SP-13 |Short/reused key checks/clone/close, actual runtime key independence |Multi-JVM/restart/key recovery policy mới chưa test. |
| SP-14 |Direct loopback/non-loopback guard, forward strategy NONE |Forward spoof native fixture mới chưa exhaustive. |
| SP-15 |Reuse durable limiter, không reset hoặc đổi threshold |New-policy two-JVM/restart/quota saturation chưa test. |
| SP-16 |Clock/deadline/runtime unavailable fail-closed tests |Native outage/recovery/counter rollback riêng chưa chạy. |
| SP-17 |Byte aliases/UTF8/gzip/GET; native chunked/header checks |Timeout config attested, không slow-drip/absolute deadline proof. |
| SP-18 |Sanitized errors, no-store/no-referrer, curl secret stdin |Không APM/proxy log audit production. |
| SP-19 |Default restore harness regression tách riêng |New-policy restore/reconcile/reopen chưa nghiệm thu. |
| SP-20 |Policy deadline + flat artifact cleanup tests |Whole-run purge BLOCKED/tool policy; không persistent crash watchdog/DB-backup purge job. |
| SP-21 |Foreign inventory/path/helper checks, exact owned run |Không general-purpose PID/DB cleanup API hoặc xóa artifact cũ. |
| SP-22 |No-open-after-test, default503 |Independent intake/owner unavailable rehearsal chưa gán người. |
| SP-23 |Actual scoped native/curl suite; default app harness tách riêng |Không browser/FE/manual staging sign-off. |
| SP-24 |Full UTC builds/source integrity/results khi runner xong |Không dùng historical LOAD hoặc H2 làm policy production PASS. |

## 4. Retention và vận hành

Trần7 ngày chỉ áp dataset/log/backup của đợt mới. Không áp cho repo/research hoặc
artifact lịch sử. Curl artifact chỉ tồn tại trong test rồi dispose. Source copy,
fake DB/WAL/dump/log của runner cần được kiểm exact ownership, stop mọi helper,
ghi aggregate kết quả rồi remove trong trần; không coi `pg_ctl stop` là purge.

Chưa có unattended launcher/crash recovery/deadline watchdog được nghiệm thu.
Không để DB/runtime này thành staging dài hạn. Native PASS không là sign-off,
không đưa dữ liệu thật vào hoặc mở Internet. Để activation thủ công cần gán
operator/reviewer/intake, review manifest/key/cleanup recovery và các partial SP.
PUBLIC/production S01-S12/D01-D08/PII/provider/FE/live DB rollout là task riêng.

**Whole-run disposal BLOCKED bởi tool policy:** lệnh PowerShell xóa hai root đã
kết thúc bị chặn trước khi chạy; không thử shell/API khác để vượt chặn.0 file
được xóa bởi lệnh đó. Read-only check hai root vẫn tồn tại, không postmaster PID/
owned helper/root reparse point. Chưa chứng minh physical removal của DB/log/
dump/source snapshots, nên SP-20/retention closure vẫn BLOCKED, không PASS.
Curl flat artifacts có absence assertions riêng; không suy từ đó rằng toàn run
đã purge. Các directory rỗng có thể do artifact constructor lỗi trước marker
không được xóa theo prefix/timestamp đoán ownership.

Exact new roots cần operator cleanup sau khi xác minh helpers đã dừng và toàn
tree không link/foreign entry; không được xóa thư mục khác:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-sharingenable01-h2-b06b745e09094210a63035c1d3a02abb
C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-sharingenable01-de5c19ebe348476ebf4b53b1b8b2e8b7
C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-sharingenable01-102434fbb0ac4f598979ba91664e3664
```

T0 sớm nhất đã đọc là2026-10-13 15:14:12 UTC; dùng chung trần thận trọng
**2026-10-20 15:14 UTC (22:14 giờ Việt Nam)** cho ba root, không đợi đến ngày đó
chỉ vì còn trần. Runner cuối đã exit0/owned cluster stop; port15442 free. Final
read-only inventory:2242/4569/47508 entries,0 unsafe/link/foreign Git entries,
0 owned helpers, postmaster absent cả ba root; mỗi root ACL protected/1 rule.
**Vẫn tồn tại cả ba root, chưa removal absence proof.** ACL giữ nguyên, không restore/mở
sharing từ snapshot này. Không có reminder/job bảo đảm cleanup tương lai.

## 5. Bàn giao file

- Main mới: `LocalSharingScope`, `LocalGrantReview`, `LocalSharingRuntime`,
  `LocalProtectedSharingPolicy`, `LocalSharingReads`, `LocalSharingTransport`,
  `LocalSharingArtifacts` trong module website.
- Main sửa: `WebsiteSharingPolicy`, `WebsiteServiceImpl`, `PostServiceImpl`,
  `WebsiteSharingServiceImpl`.
- Test mới: `LocalProtectedSharingPolicyTest`, `LocalProtectedSharingIntegrationTest`,
  `LocalSharingTransportTest`, `LocalSharingArtifactsTest`, `LocalSharingNativeGuard`,
  `LocalSharingHttpConfiguration`, `LocalProtectedSharingPostgresTest`, `LocalSharingCurl`.
- Docs/memory: report này, policy/OPS links và kết quả đã chạy; old history giữ.

## 6. Reproduce và final Git

Runner [Verify-Donation01F.ps1](../scripts/Verify-Donation01F.ps1) đã có sẵn, không
sửa trong task này. Dùng `-RunSyntheticDonationTests`, `-VerifyFreshBaseline`,
`-VerifyWebsite`, `-PgBin` trỏ binary16.15, `-JavaHome`17.0.16, Maven3.9.9 và new
TEMP OutputRoot; chỉ trusted operator chạy, không reuse current DB. Focused list:

```text
LocalProtectedSharingPolicyTest,LocalProtectedSharingIntegrationTest,LocalSharingTransportTest,LocalSharingArtifactsTest,LocalProtectedSharingPostgresTest,WebsiteIntegrationTest,PostIntegrationTest,WebsiteSharingInputTest,WebsiteSharingIntegrationTest,WebsiteSharingGateIntegrationTest,AuthSecurityIntegrationTest,Auth01UserPrivacyIntegrationTest
```

Maven focused dùng `clean test`; full dùng `clean install -Duser.timezone=UTC`,
`-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true`, mock/provider-safe
environment, scheduler off; H2 full explicit exclude `postgres-concurrency`, PG
full không exclude. Guarded runner tự cấu hình đúng lineage, không áp DB hiện tại.
Whole-run purge không tự có trong runner: lập disposal plan trước khi rerun.

Diff so với pre-task POLICY-01 source snapshot:15 new/4 modified Java, đều module
Website;0 removed,0 POM/resources/migration/config/DTO/endpoint/module khác changes.
Docs5 (report mới+4 links/policy updates) và memory; lịch sử trước giữ nguyên.

Final branch/HEAD không đổi;11 tracked dirty/102 untracked entries/0 staged,
so với trước11/100/0. New model folder/report giải thích hai entry thêm; các file
khác đã dirty/untracked trước vẫn giữ. research untracked/0 tracked, không copy
vào snapshot, không stage/commit/delete. Không commit/push, không IntelliJ restart,
không current DB/provider thật. Final5docs UTF8-noBOM/47local-links/24unique SP/
fences-whitespace PASS; git diff --check exit0, hai Event LF-CRLF warnings có sẵn.

**Bàn giao:** code và automated local controls có evidence xanh; activation vận
hành CHƯA ĐẠT. Ưu tiên operator disposal + reviewer/intake/manifest/recovery
sign-off và các partial SP trước khi mở staging lâu dài. Default real503 giữ.
