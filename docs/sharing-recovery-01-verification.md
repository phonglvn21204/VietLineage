# SHARING-RECOVERY-01 - Native local policy recovery

Ngày: 2026-10-14. Branch `feat/clan-member-onboarding`, HEAD `dc59abeea929bc4a958d7f6337552a738d505c6c`.

**TEST-ONLY, SHARING VẪN ĐÓNG.** Người dùng xác nhận chưa chốt operator/reviewer/
intake, chỉ tiếp tục kiểm thử. Không mở staging/production/PUBLIC/PII hoặc thay
default `UnapprovedWebsiteSharingPolicy`503. Không thay schema/API/DTO/quyền,
IntelliJ8080/DB15433-5432, provider thật, research, commit/push.

Tham khảo [ENABLE evidence](sharing-enable-01-verification.md),
[local policy](sharing-policy-01-local-protected.md),
[OPS checklist](clan-web-ops-01-acceptance-checklist.md).

## 1. Implementation

Chỉ thêm `SharingRecoveryVerification` trong src/test module Website và explicit
`VerifySharingRecovery`/`SharingRecoveryOnly` vào guarded runner đã có. Không đổi
production Java/POM/application config/SQL/migration/entity hoặc endpoint.
Diagnostic-only ghi full regression NOT RUN; default runner flow giữ nguyên.

- Hai Java process/Tomcat loopback ephemeral ports, không8080, actual PostgreSQL16
  metadata/URL/role/data_directory được attested bằng existing native guard/runtime.
- Primary test policy relay đóng khi startup; chỉ parent-owned stdin command
  truyền exact reviewed fake scope/key/start/deadline vào concrete local policy.
  Không Mockito approve-all, env fake flag production hoặc HTTP activation endpoint.
  Key/code/JWT/OTP/manifest text chỉ RAM/stdin, không command args/report/ack files.
- Fake owner/member register -> unverified403 -> mock email OTP -> verify -> login/
  me200; distinct IDs và JWT qua node khác. Không SQL sửa hash/emailVerified.
- Reviewed PROTECTED Website + hai published Post tạo qua owner API; strict SQL
  scope/projection/count, native single-use burst8 và quota burst32 ở hai JVM.
- Same HMAC key/scope/original deadline qua owned child restart; child luôn bắt
  đầu đóng. Controlled clock backward fault và missing global budget503/no reset/
  no fallback; không sửa threshold hoặc kéo timeout để PASS.
- Custom dump có dữ liệu, TOC đọc được; snapshot lấy sau quota30/usedCount1.
  Source code revoke + Website unpublish sau backup; subsequent site/list/detail
  denied ở cả hai node, retained Post không xóa.
- Restore vào DB mới cùng owned cluster nhưng URL riêng, startup policy đóng.
  Restore giữ pre-stop website revision, exhausted code/grant/retained Post/quota30.
  Reconcile post-backup stop bằng normal owner revoke/unpublish API trong lúc đóng,
  không SQL sửa state/version/counter. Sau explicit test admission với original
  scope, retired revision/code vẫn404 và không thêm grant/use. Natural clock
  window expiry là cơ chế quota reset, không SQL reset để qua test.
- Original deadline không kéo dài sau restore/restart; admission sau deadline
  bị từ chối. Provider mail mock2, Twilio/Goong/storage/evidence zero interaction.
- Barrier/future/WatchService/stdin ACK có timeout, không sleep hoặc outer test TX.
  HTTP dùng Java HttpClient real loopback, không MockMvc/curl cho recovery harness.

Đây là trusted automated fixture, không chứng nhận nội dung sạch/consent hoặc
workflow duyệt manifest của con người. Relay/reconciliation không phải API mới
hoặc generic owner recovery. Backup của chính fake run, không binary media/PII/
existing database DR. Clock có kiểm soát, không wall-clock SLA/OS clock drift.

## 2. Actual diagnostic

Native PostgreSQL16.15, Java17.0.16/Maven3.9.9, new TEMP cluster loopback15442,
trust test role only, fresh-upgrade lineage. Compile BUILD SUCCESS55.200s,
classpath BUILD SUCCESS2.528s; không full Maven suite trong diagnostic.

**15/15 recovery cases PASS,118 actual HTTP requests,0 FAIL/activation=false.**
738 source/resource/POM byte-exact before/snapshot/after; runnerexit0/clusterstop.
Đây là lượt trước final PID/port assertion thêm vào harness; full final run dưới
đây đã rebuild và xác minh assertion đó. Không coi diagnostic-only là full release.

| Case | Assertion thực chạy | Diagnostic / final |
|---|---|---|
| verified-http-actors |Register/real HTTP verify mock/login/me, distinct actors |PASS |
| closed-startup-reviewed-policy-two-jvms |Both contexts defaultclosed503, exact review admission/member read |PASS |
| code-caps-across-jvms |Absent expiry/>1h/>1use400, valid explicit code |PASS |
| single-use-native-two-jvms |8 real HTTP exchanges: one200/seven404; one use/grant/audit |PASS |
| retained-reviewed-posts-two-jvms |Site/list/detail exact reviewed content, total2/page1 ở cả hai node |PASS |
| shared-quota-forwarded-spoof-two-jvms |32 reads/30x200/2x429, actual peer ignores forwarded values,129 rows |PASS |
| closed-restart-keeps-quota-key-scope |New child PID/closed503 -> same admission429/global count30 |PASS |
| controlled-clock-rollback-fail-closed |Both503/attempts30 retained under controlled one-second backward fault |PASS |
| readable-data-filled-backup |Custom archive nonempty and pg_restore TOC readable |PASS |
| post-backup-stop-denies-site-list-detail |Owner API revoke/unpublish, six subsequent denies, two Posts retained |PASS |
| restore-starts-closed-consumed-code-and-quota-retained |New restored DB closed503; code use1/grant1/Post2/attempts30 |PASS |
| restore-reconciles-stops-without-reopening-or-replaying |Owner API stop before test admission; guest/exchange404/census retained |PASS |
| restart-does-not-restore-withdrawn-content |Source DB new child/old reviewed scope still denies both nodes |PASS |
| missing-store-state-no-jvm-fallback |Explicit fake global-row deletion fault; both503/no fabricated row/use reset |PASS |
| original-deadline-not-extended-on-restart |At original deadline503; restarted child rejects original admission |PASS |

Không cộng118 requests vào JUnit total hoặc hai lượt15 case thành30 distinct.
Không suy từ burst32 rằng toàn bộ capacity/mixed-key/recovery đã PASS.

## 3. Full final gate

Source cuối thực chạy trên PostgreSQL16.15/Java17.0.16/Maven3.9.9, UTC/halt-on-DDL-
error, explicit H2 exclude18 `postgres-concurrency` suites. Không sửa assertion/
business hoặc skip để giữ số test cũ/xanh.

| Gate | Suites / tests | Fail / Error / Skip | BUILD / thời gian |
|---|---|---|---|
| Focused H2 |11 /140 |0 /0 /0 |SUCCESS /02:01 |
| Focused native PG16 |12 /148 |0 /0 /0 |SUCCESS /01:51 |
| Full H2 fast clean install UTC |121 /1642 |0 /0 /0 |SUCCESS /03:41 |
| Full PG legacy clean install UTC |139 /1782 |0 /0 /0 |SUCCESS /07:19 |
| Full PG fresh clean install UTC |139 /1782 |0 /0 /0 |SUCCESS /06:17 |
| Recovery final standalone |15 cases /118 HTTP requests |0 fail |PASS; compile38.264s/classpath5.209s |

XML/Maven counts match,0 DDL error markers; case sets legacy/fresh equal, PG-only140/
H2-only0. Recovery main ngoài Surefire discovery, không cộng15 vào JUnit counts,
không cộng diagnostic/final thành30 unique cases hoặc236 requests của một lượt.
564 production/resource inputs và POM unchanged so ENABLE snapshot;738 total
inputs before/snapshot/after/final match. Không source business change cần sửa.

Existing regression mocks tách riêng: Website124 cases/133 requests/22 routes,
restore14/defaultpolicy5/nativeSQL4; Donation132 cases/168 requests/restore16/
nativeSQL10; historical baseline11 PASS. Không lấy full fingerprint của old harness
làm full-table fingerprint của new recovery: new custom restore kiểm selected
Website/code/grant/Post/quota census, startup Hibernate validate và exact API denials.
New program không chứng minh mọi bảng/sequence/binary/real backup hoặc recovery SLA.

Runnerexit0, all Maven/helper contexts complete, owned clusters stopped/postmaster
absent, testport15442 free. No existing database used; no provider thật. Không
rerun scale/LOAD hoặc native/curl UTC+7/browser acceptance riêng.

## 4. Cleanup và operational gates

Ba root cũ trong ENABLE report được recheck ngày14/10:2242/4569/47508 entries,
0 unsafe link/foreign entries/owned helpers, no postmaster, restricted ACL.
Literal PowerShell removal của root H2 cũ vẫn BLOCKED trước execution bởi tool
policy; không thử shell/API khác để vượt chặn. Cả ba root vẫn tồn tại,
physical removal NOT VERIFIED. Deadline cũ20/10/2026 22:14VN không được gia hạn.

Diagnostic root mới có private fake DB/dump/log/source/helper ACK metadata:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-sharingrecovery01-1f725f1159204e21bb56a834740f073c
C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-sharingrecovery01-release-afd22f0d69d649a48e64714d4fefe53f
```

Không giữ JVM/cluster mở sau test; stop không có nghĩa purge. Operator cần exact
inventory/path ownership/helper-stop/link checks/removal absence; không xóa theo
prefix/timestamp, không research/current DB/old evidence. Dùng cùng cutoff bảo thủ
20/10/2026 22:14VN cho evidence mới của task này, không chờ tới ngày đó chỉ vì còn
trần. Không có scheduler/reminder hoặc bypass policy. Final read-only check cả5
root:2242/4569/47508/5235/47221 entries,0 unsafe link/foreign Git/helper, no postmaster,
restricted ACL. **Vẫn tồn tại cả5 root; không physical-removal PASS.** Không retry
deletion bằng công cụ khác; metadata inventory không tự là authority purge.

SP-07/08/11/14/15/16/19 có thêm finite policy-specific evidence ở trên, không
blanket24SP/productionS01-S12/D01-D08 PASS. Còn NOT TESTED/partial: mixed/rotated
keys, whole-cluster/network outage, all revocation orders/independent clocks,
crash watchdog/physical purge, stale external inventory reconciliation exhaustively,
slow-drip/absolute timeout/sustained load/APM/proxy/TLS/browser/FE/real providers.
Human operator/reviewer/intake/activation sign-off **chưa chốt theo người dùng**.
Default503 giữ; không mở staging hoặc chuyển Report implementation trong task này.

## 5. Bàn giao

Changed scope: một test-only main, guarded runner flags/diagnostic reporting/
SHARING environment scrub, new report + historical ENABLE/OPS links và memory.
Không production/POM/resources/schema/migration/API/DTO/permissions changes.

Reproduce bằng [guarded runner](../scripts/Verify-Donation01F.ps1) với new TEMP root,
native PG16 binaries và `-RunSyntheticDonationTests`, `-VerifyFreshBaseline`,
`-VerifyWebsite`, `-VerifySharingRecovery`; diagnostic thêm `-SharingRecoveryOnly` và không dùng full
PASS label. Focused list tương tự ENABLE report; native main phải có explicit
test opt-in/owned target trước Spring. Không chạy suite vào DB hiện tại.

Git branch/HEAD giữ nguyên;11 tracked dirty/103 untracked entries/0 staged,
research untracked/0 tracked. Không commit/push; giữ dirty cũ. Code/tests phần
recovery đã verified; operational activation, physical purge và human sign-off
vẫn chưa đạt theo quyết định người dùng. Không thêm role hoặc fake reviewer.
