# REPORT-OPS-M02 - Checklist dữ liệu, khóa và restore

Ngày 15/10/2026. **DRAFT; M02 CHƯA NGHIỆM THU VẬN HÀNH, REPORT THẬT ĐÓNG.**

Đọc cùng [chính sách M02](report-ops-m02-data-lifecycle-policy.md) và
[quy trình M01](report-ops-m01-case-routing.md). M02 không chọn thời hạn, key
provider, người truy cập hay quyền mới thay nhóm; không chạy cleanup/migration.

## 1. Gate cần nhóm duyệt và chứng minh

| ID | Điều kiện | Hiện tại |
|---|---|---|
| M02-G01 | Mục đích, phạm vi I01–I08, người chịu trách nhiệm/kênh theo M01 | CHƯA PHÂN CÔNG/CHƯA DUYỆT |
| M02-G02 | Giá trị R01–R08, anchor, thời gian legacy, exception/review horizon | CHƯA CHỌN; không hạn mặc định |
| M02-G03 | Xác minh chủ thể, tìm phạm vi ngoài target, quyền scrub hợp lệ | CHƯA THIẾT KẾ/DUYỆT |
| M02-G04 | Free-text scrub/retry/crash/race giữ lifecycle/context/audit/request invariants | CHƯA IMPLEMENT POLICY WORKFLOW |
| M02-G05 | Cách xử lý metadata/fingerprint/identity/FK và purge cuối hạn | CHƯA DUYỆT THAY ĐỔI MODEL/SCHEMA |
| M02-G06 | Key custody/generation/rotation/compromise/retirement, restore dependencies | CHƯA CÓ REAL ADAPTER/CUSTODIAN |
| M02-G07 | Log/APM/proxy/export/crash dump inventory, access, hạn lưu và disposal proof | CHƯA KIỂM CHỨNG VẬN HÀNH |
| M02-G08 | Backup/WAL/object copies, journal tin cậy không mất khi restore cũ | CHƯA IMPLEMENT/DIỄN TẬP |
| M02-G09 | Restore quarantine chặn cả đọc/ghi/provider trước reconcile, fail-closed khi thiếu bằng chứng | CHƯA CÓ REPORT ADMISSION CONTROL |
| M02-G10 | Test native/temp và diễn tập con người, residual risk, M01/M03–M05 và sign-off | CHƯA ĐẠT; không auto-enable |

Từ ngữ gate/ledger/key state ở tài liệu không thêm bảng, enum, scheduler, API
hay quyền vào backend. Roster nhân sự cũng không tự cho đọc DB/key/Report.

## 2. Ca nghiệm thu đề xuất

Tất cả **M02-T01..T24 là PLANNED / NOT TESTED cho policy/workflow M02**.
Các invariant nền đã có test được map riêng ở phần 3, không có nghĩa workflow
hay vận hành xóa dữ liệu thật đã PASS. Chỉ fixture giả, key giả và DB TEMP mới
sau scope/schema approval riêng; không in raw free text/token/key/digest.

| ID | Tình huống | Assertion bắt buộc khi được triển khai |
|---|---|---|
| M02-T01 | Thiếu thời hạn, custodian hoặc approval | Không mở intake/worker/policy thật, không tự dùng 7 ngày Sharing hoặc vô hạn |
| M02-T02 | Profile privacy COMPLETED, Report còn description/note | Kết quả phân biệt từng phạm vi; không giả full erasure hoặc báo scrub hoàn tất |
| M02-T03 | Privacy hold/hide target chỉ che response | Assert DB còn/đã scrub theo trạng thái thực, không suy từ DTO null |
| M02-T04 | Owner có conflict hoặc operator chỉ có tên trong roster yêu cầu scrub | Không cấp đọc/xóa/review bằng role label/JWT chia sẻ/SQL; không tự RESOLVED |
| M02-T05 | Subject được nhắc trong Report target khác; link bị thu hồi | Quy trình chứng minh scope đầy đủ theo thiết kế đã duyệt hoặc ghi gap; không đoán theo tên/legacy user_id |
| M02-T06 | Scrub description và tất cả notes hợp lệ | Null/marker đúng, version tăng một lần mỗi mutation, history+audit atomic, status/context/request binding giữ |
| M02-T07 | Chỉ-note, scrub lặp hoặc request retry sau crash | Không phá timestamp/seal/deferred checks, không nhân version/event khi không mutation, không restore text |
| M02-T08 | Lỗi giữa update text và append history/audit | Rollback toàn mutation; không báo đã xóa nếu partial; retry không mất audit/context |
| M02-T09 | Scrub đua start/conclude/replay/hold/merge | Physical transactions/latch/both orders trên PostgreSQL; state/version hợp lệ, không revive text hoặc deadlock/500 bất ngờ |
| M02-T10 | Đến hạn terminal text, metadata còn trong hạn riêng | Chỉ scrub phạm vi duyệt, không xóa receipt/context hoặc kéo dài hạn do changed_at mới |
| M02-T11 | Case mở quá tuổi, owner vắng hoặc không reviewer độc lập | Escalation theo M01, không auto kết luận/giữ vô hạn/reset timer; giữ đóng nếu thiếu quy trình |
| M02-T12 | Đòi xóa identity/history/audit/actor hoặc request binding | Guard vẫn chặn; chỉ thiết kế purge mới sau approval, không disable trigger/CASCADE để qua test |
| M02-T13 | Replay cùng payload sau scrub, key cũ vẫn hợp lệ | Cùng case/current receipt theo ACL, không phục hồi content/history, không lấy plaintext từ DB để dựng lại |
| M02-T14 | Rotation trong khi có dữ liệu key cũ | New request dùng active key đúng policy; old replay dùng đúng saved key ID, không rewrite immutable digest |
| M02-T15 | Historical key thiếu, bị thu hồi hoặc sai payload | Không fallback key mới/unkeyed hash/tạo case mới; unavailable/mismatch đúng contract được duyệt |
| M02-T16 | Hủy HMAC key khi plaintext còn hoặc backup còn cần replay | Không claim cryptographic erasure; kiểm dependency, không hủy/chấp nhận restore thiếu control |
| M02-T17 | Không còn dependency, retire key và mọi bản sao | Có approval/inventory/disposal proof phù hợp; không hứa zeroization JVM tuyệt đối |
| M02-T18 | Phục hồi backup cũ chứa text trước scrub | Cô lập trước đọc/ghi/provider, reconcile với journal mới hơn, assert DB/API không revive rồi mới xét release |
| M02-T19 | Journal/key policy/checkpoint thiếu, cũ, mất hoặc sai scope | Restore NO-GO; restart hoặc bật default503 không thay admission gate đọc |
| M02-T20 | Log/APM/proxy/export chứa giả lập token/note/body | Assertion không rò ở từng lớp đã inventory; evidence không lưu nguyên dữ liệu cần xóa |
| M02-T21 | Đến hạn backup/WAL/object version/export | Kiểm mọi copy/chain/dependency và hạn xóa; stopped/ACL/VACUUM/expiry flag không thay disposal proof |
| M02-T22 | LEGACY_UNTRUSTED/trường cũ có PII, timestamp thiếu zone hoặc clock boundary | Inventory cả legacy reason/audit cũ; không nâng trust/backfill tự động. Test UTC/Asia cùng Instant và anchor đã chọn, không reset tuổi bởi copy/restore |
| M02-T23 | Ngoại lệ giữ dữ liệu hết hạn hoặc bị lạm dụng | Có scope/reason/approver/expiry/review; privacy hold không tự thành retention hold, không mở ACL |
| M02-T24 | Full purge/ẩn danh nhưng còn IDs/FK/context/backups | Không đánh dấu anonymous/all-copies-disposed nếu còn khả năng liên kết hoặc copy; nêu rõ residual risk và gap thiết kế |

## 3. Bằng chứng hiện có và điều chưa chứng minh

| Test/receipt đã có | Chứng minh trong fixture hiện tại | Không chứng minh |
|---|---|---|
| ReportFoundationTest.fingerprintBindsPrincipalClanPayloadAndKeyButIgnoresObjectFieldOrder | HMAC helper bind input/key/principal/clan | Custody/rotation/revocation/encryption/erasure vận hành |
| ReportApiIntegrationTest.replayDoesNotNeedCurrentTargetOrNewIntakeButMissingHistoricalKeyFailsClosed | Saved binding dùng key cũ; key unavailable fail-closed | Chính sách hết hạn replay hoặc adapter key thật |
| ReportApiIntegrationTest.realPrivacyHoldAndCompletionHideTextButDoNotPretendRetainedReportWasScrubbed | Redaction và description còn retained sau privacy flow giả | Hook Report scrub, xóa notes/logs/backup |
| ReportPostgresFoundationTest.canonicalIdentityAndRequestBindingCannotChange | Native trigger bảo vệ canonical binding | Được phép tự sửa/xóa binding khi đến hạn |
| ReportPostgresFoundationTest.actorsAndSealedContextsCannotBeExtendedEditedOrDeleted | Sealed context/actor integrity | Danh tính đã được ẩn danh hoặc quyền purge |
| ReportPostgresFoundationTest.retainedTombstoneAndHistoryRestoreIntoNewDbWithoutDeletingEvidence | Fixture SQL scrub/tombstone có thể restore giữ fingerprint dữ liệu | Workflow scrub được cấp quyền hoặc reconcile deletion phát sinh sau backup |
| REPORT-01D: retained Report restore/default-policy HTTP, native SQL probes | Archive/rows/schema/sequence và ACL/default-policy trên fixture ở lượt 01D | Backup expiry/purge/real key/restore admission control M02 |

Nguồn test: [foundation](../src/test/java/com/company/project/module/moderation/ReportFoundationTest.java),
[API](../src/test/java/com/company/project/module/moderation/ReportApiIntegrationTest.java),
[native foundation](../src/test/java/com/company/project/module/moderation/ReportPostgresFoundationTest.java),
[Report 01D](report-01d-http-verification.md). Các lượt PG16.15/HTTP 01D là lịch sử
riêng; không gán thành lượt chạy mới hoặc chứng nhận policy M02.

## 4. Kiểm tra tài liệu và regression phiên M02

Hai docs mới + memory, không source/config/schema/ERD mới. H2 fast
`mvn clean install` UTC/halt-on-DDL-error/provider mock trên snapshot TEMP riêng:
**1782/1782 PASS, 129 suites, 0 failure/error/skipped, BUILD SUCCESS**, 10:09,
runner exit 0. XML/log/summary khớp, không lỗi DDL; 799 đầu vào không đổi, so với
M01 cũng không đổi gồm 17 file SQL. Loại trừ rõ 20 file suite mang tag
`postgres-concurrency`, không lấy H2 làm native acceptance.

Bằng chứng tại `%TEMP%\vietlineage-report-m02-1792056652386\summary.json` và
`h2-fast.log`. Không thêm test runtime M02 hoặc chạy mới PostgreSQL/curl;
10 gate và 24 ca policy vẫn chưa nghiệm thu, không real policy/cleanup/DB rollout.

## 5. Phiếu phê duyệt chưa điền

| Mục | Trạng thái |
|---|---|
| Mục đích/phạm vi, chủ thể dữ liệu và người có thẩm quyền | CHỜ DUYỆT |
| Giá trị/anchor R01–R08 và exception policy | CHƯA CHỌN |
| Mã vai trò custodian/reviewer/operator, kênh riêng và quyền thực tế | CHƯA PHÂN CÔNG/THIẾT KẾ |
| Key provider, log/backup inventory, disposal và restore controls | CHƯA CHỌN/IMPLEMENT |
| Change request scrub/purge/schema/authority và test evidence | CHƯA DUYỆT |
| M02-G01..G10, M02-T01..T24, rủi ro còn lại và sign-off | CHƯA NGHIỆM THU |
| Mở intake hoặc xử lý dữ liệu thật | KHÔNG; giữ default503/UNKNOWN/no real action |

Không lưu thông tin nhận dạng thật, bí mật hoặc dữ liệu case vào phiếu trong Git.
Không điền approval thay nhóm. Duyệt policy không tự là lệnh apply DB, chạy xóa,
restart backend, phát khóa thật, gửi provider hoặc commit/push.
