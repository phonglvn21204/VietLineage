# SHARING-POLICY-01 - PROTECTED cho local staging giả

Ngày: 2026-10-13. Policy ID: `VL-SP-LOCAL-PROTECTED-v1`.
Branch `feat/clan-member-onboarding`, HEAD `dc59abeea929bc4a958d7f6337552a738d505c6c`.

**Bản gốc POLICY-01 là docs-only; ENABLE đã có evidence kiểm thử controls.**
Xem [implementation và evidence](sharing-enable-01-verification.md) cho trạng thái
mới nhất. Không activation vận hành; default UnapprovedWebsiteSharingPolicy
vẫn503. Policy local không thay S01-S12 dữ liệu thật hoặc D01-D08 rollout DB.

Tham khảo [OPS policy](clan-web-ops-01-operating-policy.md),
[OPS checklist](clan-web-ops-01-acceptance-checklist.md),
[bàn giao/baseline](sharing-policy-01-handoff.md).

## 1. Quyết định người dùng đã duyệt

| ID | Quyết định | Ranh giới |
|---|---|---|
| LP-D01 | PROTECTED trước, text-only, fake-only, owner công bố/cấp mã |Không PUBLIC/PII thật/media/private genealogy/Event/Donation projection. |
| LP-D02 | Mã tối đa60 phút, đúng1 lần exchange thành công |Một lần cấp grant commit, không một lần GET hoặc chứng minh danh tính; cần server enforcement. |
| LP-D03 | Dữ liệu/bằng chứng staging mới tối đa7 ngày, sau đó chỉ báo cáo tổng hợp |Không áp/xóa repo/research, DB/file/log/evidence hiện có; cleanup chưa implement. |
| LP-D04 | Loopback local riêng, không mở Internet |New fake DB/backend riêng; không IntelliJ/8080/DB15433-5432/tunnel/proxy; không approval HTTPS/production. |
| LP-D05 | Transport cho local fake staging: Website64KiB, exchange4KiB, Post1MiB, header8KiB; reject compressed body, connection/upload idle timeout5s |Người dùng duyệt ở follow-up ENABLE; không đổi backend hiện tại hoặc hứa total request/DB deadline5s. |

Grant giữ cơ chế hiện có: tối đa15 phút và không quá expiry của code; không nâng
TTL hoặc cấp JWT/membership. Run/host/path/key/port chưa được tạo trong task
POLICY-01; follow-up ENABLE dùng cluster/runtime TEMP riêng và key RAM cho
automated fixtures, không manual activation.

## 2. Admission và nội dung

- Run manifest được operator review ngoài Git: policy/run/source revision,
  runtime bind/port, owned cluster/DB/role/path, T0/deadline, approved fake Website/
  clan/content revisions, người phụ trách và sign-off. Report không secret/PII.
- Không tin client flag synthetic, tên DB chứa test, profile, health200 hoặc
  boolean approved như bằng chứng đủ. Guard effective overrides trước pool/Flyway
  có thể kết nối/ghi và verify runtime identity; không datasource fallback.
- Bind chỉ127.0.0.1, port riêng khác8080, HTTP loopback trực tiếp cho dữ liệu giả.
  Không0.0.0.0/LAN/Internet/tunnel/reverse proxy/public DNS/cloud sync. IPv6 hoặc
  topology khác cần review riêng. Loopback không cách ly các process/user trên máy.
- DB mới, fake-only, owned target rõ; không shared/current DB hoặc production
  credentials. Default real sharing không thay vì profile local được chọn.
- Chỉ Website/Post text-only đúng scope/revision đã review; không người/contact/
  gia phả/trẻ em thật, bank/proof/file URL, script/HTML executable hoặc token trong
  content. Không tự quét PII rồi chứng nhận sạch; cần review và revision allowlist.
- Current ACTIVE persisted owner quản lý, PRIVATE mặc định. Content mới phải
  hide/unpublish, review rồi publish theo lifecycle; không carry old approval.
- PROTECTED-only cần chặn PUBLIC cả đổi audience/publish Website/Post và guest
  site/list/detail/count trên rows có sẵn/restore. Authenticated member/owner ACL
  vẫn giữ: chặn PUBLIC guest không tự thu hồi quyền member hiện có.
- Prefix /api/v1/public không có nghĩa audience PUBLIC được mở. Grant không
  quyền module khác/CMS write; invalid supplied JWT401, không anonymous fallback.
- Mất scope/manifest/key/state hoặc quá deadline -> sharing fail-closed; PRIVATE
  và authorized stop/revoke vẫn theo quyền/version. Không production approve-all
  bean hoặc env flag bật test policy; chưa triển khai admission nào trong task này.

## 3. Mã, grant và quota

1. Owner hiện tại ACTIVE cấp mã cho Website PROTECTED được review.
2. expiresAt tường minh, `now < expiresAt <= now + 3600 giây`, maxUses=1. Server
   cưỡng chế bằng cùng clock; không fallback default7d/max30d hoặc maxUses>1.
3. Code/grant256-bit/digest-only giữ core hiện có. Không in JWT/code/grant/digest/
   headers hoặc response thành công; không đưa secret vào docs/report/Git.
4. Gửi mã trực tiếp qua kênh local riêng được operator kiểm soát, không URL/query,
   clipboard đồng bộ/screenshot/analytics. Bearer có thể được chia sẻ tiếp; không
   chứng minh một người/một danh tính hoặc subject consent.
5. Exchange thành công commit dùng hết mã; nhiều GET trong grant còn hợp lệ vẫn
   được phép theo ACL/quota. Lost response có thể mất lượt; không reset counter
   hoặc replay token. Owner revoke và cấp mới có chủ ý nếu đủ điều kiện.
6. Grant chỉ X-Website-Access-Token header, JWT riêng Authorization. Response curl
   đọc/parse/status trước cleanup, token RAM; không history/localStorage/console.
7. Code sẵn/restore phải có trusted issuance/current owner/epochs/run scope/
   duration/maxUses/expiry/revoke/publication đúng; không SQL nâng trust/reset use.

Reuse limiter hiện có cho local test, không production SLA:129 bounded DB rows,
global500/shard30 mỗi60s, HMAC servlet peer,429 quota/503 unavailable, transaction
commit trước lookup, không local fallback. Local clients cùng127.0.0.1 chia quota
30 cho exchange/site/list/detail, không30/user. Chịu429/chờ window, không đổi
peer/key hoặc reset rows để né quota; không hứa fairness/NAT/sustained RPS.

Key độc lập>=32 byte sinh/deliver an toàn, không JWT_SECRET/OTP_PEPPER/code, không
hardcode/print/commit. Các JVM cùng run nhất quán, restart giữ counters. Rotation
trong run chưa được duyệt: close/review recovery, không mất key rồi xóa budget.
Không tạo biến secret hoặc key adapter ở task docs-only này.

## 4. Trách nhiệm và phản ánh

| Vai trò cần ghi trong run manifest | Trách nhiệm | Giới hạn |
|---|---|---|
| Content owner |Review fake revision/audience, publish/code/revoke bằng current owner API |Không attestation=consent hoặc role label=authority. |
| Run operator |Guard runtime/key/transport/log/deadline/owned cleanup và đóng app riêng |Không platform-admin/impersonation/đọc DB hiện tại/kill IntelliJ. |
| Reviewer độc lập |Intake thủ công, kiểm conflict và recovery/closure |Không tự kết luận nội dung/hành vi mình, không quyền Report/Website mới. |
| Release reviewer |Đối chiếu code/policy/evidence/scope trước activation |Mock/native PASS không tự là sign-off. |

Người/kênh cần gán ngoài Git trước activation; chưa điền danh tính/contact hôm
nay. [Report01A](report-01a-business-api-contract.md) chưa API, không gọi route
PLANNED thay intake thủ công. Reviewer liên quan phải nhường; chưa đủ người độc
lập thì không tự kết luận/mở lại. Stop để giảm rủi ro không phải tự review PASS.

Runbook local cần rehearsal ở ENABLE:

1. Nhầm PII/leak/guard mismatch: dừng cấp mã, báo operator/reviewer thủ công,
   không in mẫu dữ liệu. Không chạy unattended để thay kênh xử lý sự cố.
2. Owner dùng latest version unpublish/revoke; verify site/list/detail denied
   sau commit. Stop không xóa retained text hoặc thu hồi response đã authorize.
3. Owner inactive/null/DB lỗi: operator chỉ dừng owned local backend đã verify
   PID/path/run identity, không kill theo port hoặc đụng8080/DB khác; không SQL bypass.
4. Giữ metadata tối thiểu run/case/time/status/action/version, không body/secret.
   Dữ liệu ngoài fake scope cần quyết định riêng, không dùng policy này để giữ PII.
5. Restore luôn closed, reconcile post-backup revoke/hold/owner/key/clock/quota
   trước reopening. Không auto republish flags cũ hoặc kéo dài deadline.
6. Reopen sau review/sign-off mới; không chứng nhận recall downloaded copies.

Không chốt response deadline hoặc kênh incident dữ liệu thật trong local policy.

## 5. Retention7 ngày và proof

Đề xuất enforcement: manifest có T0 trước tạo dataset và hard deadline<=T0+7 ngày.
Artifact của run cùng deadline, late copy/backup/restore/restart không gia hạn.
Đây là cách cụ thể hóa trần đã duyệt, không job đã implement. Thiếu owner/T0/
inventory/cleanup plan -> không activation. Run mới chưa bắt đầu hôm nay.

| Artifact staging mới | Quy định |
|---|---|
| Fake DB: accounts/Website/Post hidden-deleted/codes/grants/budgets/audit |Inventory và removal trong7 ngày; expiry/hide không physical deletion. Không phá FK/immutable protections. |
| Sanitized logs/HTTP evidence |Restricted ACL/no body-secret, không quá deadline; không thu trace ngoài scope. |
| Dump/backup/restore/runtime snapshot |Cùng deadline, restore closed; không copy backup dài hạn; không DR cloud/binary proof. |
| Secret/response tạm |RAM/protected temp tối thiểu lúc parse; gỡ khi xong nhu cầu, không giữ tới7 ngày chỉ vì còn trần. |
| Báo cáo tổng hợp giữ lại |Chỉ policy/source revision/test IDs/count/status/build/aggregate metrics/boundaries; không profile/raw IDs-slugs/contact/digest/body/secret/dump rows. |

Cleanup bằng exact inventory/owned DB identity/resolved absolute paths, verify no
helper còn dùng và absence; command exit0 không tự là proof xóa. Không DROP hoặc
recursive delete workspace/research/Downloads/shared/current DB/evidence cũ.
Task này không cleanup, không đổi ACL artifact cũ hoặc tạo reminder/purge job.
Close sharing trước deadline; cleanup chưa chứng minh thì FAILED/blocked reopen.
Incident/hold không tự kéo dài trần hoặc áp policy cho PII thật; ngoài scope xin
quyết định riêng, không suy permission giữ/xóa dữ liệu thật.

## 6. Mapping S01-S12: chưa approval production

| ID | S tương ứng | Local decision / gate còn lại |
|---|---|---|
| LP-S01 |S01 audience/content |Fake PROTECTED/text-only đã chọn; reviewed manifest/revision enforcement chưa implement. |
| LP-S02 |S02 incident |Manual independent intake là yêu cầu; người/kênh/rehearsal chưa gán/test. |
| LP-S03 |S03 retention |7 ngày đã duyệt; inventory/deadline/cleanup proof chưa implement/test. |
| LP-S04 |S04 access/backup |Restricted owned artifacts; operator/ACL/restore-cleanup gate chưa nghiệm thu, không RPO/RTO thật. |
| LP-S05 |S05 topology |Loopback/no Internet đã chọn; bind/config/forwarded-spoof guards chưa implement policy mới; HTTPS/proxy ngoài scope. |
| LP-S06 |S06 transport |LP-D05 đã duyệt64KiB Website JSON,4KiB exchange,1MiB Post JSON,8KiB headers, reject compressed body/connection-upload idle5s cho local fake staging; actual evidence/giới hạn ở ENABLE report. |
| LP-S07 |S07 limiter |Reuse500/30/60 test defaults; không đổi threshold/SLA. Loopback cùng peer chia quota; sustained/fairness riêng. |
| LP-S08 |S08 key |>=32-byte independent per-run/shared-instance guard và recovery cần implement/evidence; không mở rotation. |
| LP-S09 |S09 code/grant |60 phút/1 exchange đã duyệt; grant<=15m<=code giữ; server enforcement/lost-response rehearsal còn ENABLE. |
| LP-S10 |S10 logs |No bodies/secrets/aggregate-only, restricted artifacts; negatives và removal proof chưa test policy mới. |
| LP-S11 |S11 clock/store |Same local host clock; backward/outage/deadline fail-closed/no reset; actual recovery chưa verify/không clock SLA. |
| LP-S12 |S12 release |Scoped implementation/assignments/controls/sign-off phải đạt; default real503, không approve-all bean. |

Transport values đã được duyệt riêng ở LP-D05 của follow-up ENABLE. PostInput raw
JSON310000 chars, WebsiteInput16384, exchange1024; phải test Unicode/escaped JSON/
chunked/byte limit trước allocation. Không đổi limits toàn Auth/Donation/Event
hoặc22 endpoints/DTO để xử lý task policy.

## 7. Exact source gaps và handoff ENABLE

| ID | File/method | Compatibility gap cần xử lý, chưa sửa |
|---|---|---|
| LP-E01 |[WebsiteSharingPolicy](../src/main/java/com/company/project/module/website/support/WebsiteSharingPolicy.java).requireApproved/limiterSecret; [Unapproved policy](../src/main/java/com/company/project/module/website/support/UnapprovedWebsiteSharingPolicy.java) |Global two-method gate không context audience/run/revision; scoped admission, không đổi approve-all. |
| LP-E02 |[WebsiteServiceImpl](../src/main/java/com/company/project/module/website/service/impl/WebsiteServiceImpl.java).update/publish; [PostServiceImpl](../src/main/java/com/company/project/module/website/service/impl/PostServiceImpl.java).publish; [sharing service](../src/main/java/com/company/project/module/website/service/impl/WebsiteSharingServiceImpl.java).site/posts/post |Chặn PUBLIC cả write/guest SQL/count/restore, scope/revision guard, giữ authenticated ACL. |
| LP-E03 |WebsiteSharingServiceImpl.create/exchange; [CreateAccessCodeRequest](../src/main/java/com/company/project/module/website/dto/request/CreateAccessCodeRequest.java) |Default7d/max30d/maxUses1000 khác local1h/1use; explicit expiry và code issuance/scope check server-side; giữ grant15m. |
| LP-E04 |[GuestWebsiteController](../src/main/java/com/company/project/module/website/controller/GuestWebsiteController.java); [WebsiteInput](../src/main/java/com/company/project/module/website/support/WebsiteInput.java); [PostInput](../src/main/java/com/company/project/module/website/support/PostInput.java) |Char check sau String không ingress byte/decompression/timeouts; reviewed controls + wire tests. |
| LP-E05 |Lifecycle/guarded harness |Không retention purge proof7 ngày; owned-run expiry/close/inventory/disposal, không generic purge SQL/admin API. |
| LP-E06 |[WebsiteAccessLimiter](../src/main/java/com/company/project/module/website/support/WebsiteAccessLimiter.java); [WebsiteSecrets](../src/main/java/com/company/project/module/website/support/WebsiteSecrets.java) |Preserve129 rows/committed quota/key>=32/actual peer; guard/restart/clock/store recovery no shortcuts. |
| LP-E07 |Existing test beans/native HTTP runners |Test-global policy không là scoped implementation; cần actual local policy và third default app503, preconnection guard. |
| LP-E08 |[OPS checklist](clan-web-ops-01-acceptance-checklist.md) |Assignments/intake/manifest/transport/evidence/release sign-off; DB hiện tại/schema/quyền mới approval riêng. |

Gaps là khác biệt với lựa chọn policy mới, không core bug đã sửa. ENABLE giữ22
API/DTO/lifecycle/owner-member/schema/migration; chỉ policy/control liên quan.
Không Java/config/SQL/DB thay đổi trong SHARING-POLICY-01.

## 8. Acceptance gốc cho ENABLE (24 case PLANNED tại POLICY-01)

Bảng dưới giữ baseline docs-only, không phải current PASS sheet. Mapping actual
evidence/partial/NOT TESTED ở [ENABLE report](sharing-enable-01-verification.md);
không mark toàn24 PASS từ regression hoặc historical LOAD.

| ID | Assertion cần chạy | Trạng thái |
|---|---|---|
| SP-01 |Default/no policy/missing manifest503, PRIVATE và stop hợp lệ giữ. | PLANNED |
| SP-02 |Sai bind/port/run/effective config refuse trước non-owned connection/Flyway, không8080/15433/5432. | PLANNED |
| SP-03 |New fake DB/scope/revision; ngoài manifest hoặc chưa review không mở. | PLANNED |
| SP-04 |PUBLIC audience change/Website/Post publish denied/no partial mutation. | PLANNED |
| SP-05 |Guest site/list/detail/count PUBLIC sẵn/restore không leak, PROTECTED phải grant. | PLANNED |
| SP-06 |Explicit expiry<=3600s/maxUses1; absent/>1h/>1 use reject server-side. | PLANNED |
| SP-07 |Native single-use race một200/một404, một grant/use/audit. | PLANNED |
| SP-08 |Grant<=15m<=code; expired/revoked/foreign scope/grant-as-JWT denied status/data. | PLANNED |
| SP-09 |Lost response/re-exchange không reset/replay, revoke/new-code controlled. | PLANNED |
| SP-10 |HTTP fake owner/member/outsider register/verify mock/login; ACTIVE/current owner; invalidJWT401. | PLANNED |
| SP-11 |Unpublish/revoke/owner inactive/null deny subsequent reads; both orders/counts. | PLANNED |
| SP-12 |Grant không module khác/private reference/contact/media/CMS permissions. | PLANNED |
| SP-13 |Independent key>=32, missing/short/mismatched run/key refuse/no secret/reuse JWT-OTP key. | PLANNED |
| SP-14 |Actual peer127.0.0.1; spoof Forwarded/X-Forwarded-* không chọn shard/authority. | PLANNED |
| SP-15 |Shared30/shard/global counters across owned JVM/restart,129 rows bounded/no reset. | PLANNED |
| SP-16 |Missing budget/DB outage/clock rollback/deadline fail-closed, no local fallback. | PLANNED |
| SP-17 |Reviewed byte/header/GET/chunked/compressed/timeouts before allocation, valid Unicode bounds giữ. | PLANNED |
| SP-18 |Log/console/APM/response negatives no secrets/digest/body, no-store/no-referrer. | PLANNED |
| SP-19 |Closed restore retains revokes/holds, reconciles later stops, deadline không extend. | PLANNED |
| SP-20 |Deadline close/inventory/cleanup proof; copy/restart không kéo dài retention. | PLANNED |
| SP-21 |Cleanup foreign/reused path/PID/DB refuse; research/Downloads/currentDB/IntelliJ untouched. | PLANNED |
| SP-22 |Owner unavailable/DB incident close only owned app, independent intake trước reopen. | PLANNED |
| SP-23 |Actual scoped policy HTTP/native, third default app503/provider mock; H2 không PG proof. | PLANNED |
| SP-24 |Full UTC build/source-migration integrity/aggregate report; không falsely PASS operational gates. | PLANNED |

Kết luận: scope/TTL/uses/retention/topology đã chốt cho local fake staging;
Follow-up ENABLE đã được giao implement/test controls, với LP-D05 được duyệt.
Assignments/activation evidence vẫn cần review riêng; không mở production/dữ liệu
thật hoặc rollout DB hiện tại. Các đoạn chưa implement phía trên mô tả baseline
POLICY-01, không phủ nhận implementation/evidence mới ở ENABLE report.
