# REPORT-OPS-M03 - Checklist quota, transport và concurrency

Ngày 15/10/2026. **DRAFT; CHƯA NGHIỆM THU M03, INTAKE THẬT ĐÓNG.**

Đọc cùng [contract M03](report-ops-m03-abuse-resource-contract.md),
[M01](report-ops-m01-case-routing.md), [M02](report-ops-m02-data-lifecycle-policy.md).
[P01..P24 M03-TEST-01](report-ops-m03-test-01-parameters.md) đã duyệt riêng thông
số test; [schema S01..S08](report-ops-m03-quota-schema-plan.md) đã được duyệt
foundation4bảng/V9-freshV6/guard6, chỉ PG16 TEMP mới. Theo dõi actual evidence
tại [verification](report-ops-m03-quota-foundation-verification.md), không coi
schema/accounting PASS là hoàn tất toàn bộ gate bên dưới.
Không tự điền phần thiếu, bật limiter, chạy tải trên backend hiện
tại, test dữ liệu thật hoặc bật policy để hoàn tất checklist.

## 1. Gate còn thiếu

| ID | Điều cần duyệt/chứng minh | Hiện tại |
|---|---|---|
| M03-G01 | Q01–Q04 có số, window/burst/fairness/scope/ordering | P02–P10 ĐÃ DUYỆT TEST, CHƯA ĐẠT GATE THỰC THI |
| M03-G02 | Accounting attempt và commit-case, retry/rollback/postcommit outcome | CASE LEDGER ĐÃ IMPLEMENT; ATTEMPT ADAPTER CHƯA CÓ, CHƯA ĐẠT TOÀN GATE |
| M03-G03 | Store durable/atomic đa scope, crash/restart/two-JVM, no local allow fallback | SCHEMA FOUNDATION ĐÃ DUYỆT; CRASH/TWO-JVM ADMISSION CHƯA ĐẠT |
| M03-G04 | Keys/TTL/cardinality/cleanup/capacity/overflow finite và privacy theo M02 | P20/P21 CHỈ CHO COUNTER GIẢ; CƠ CHẾ/REAL POLICY CÒN THIẾU |
| M03-G05 | Request bytes/header/URI/query/encoding/framing profile B01–B03 | CÁC CAP TEST ĐÃ DUYỆT, CHƯA ATTEST RUNTIME |
| M03-G06 | Idle/absolute/work/DB waits/in-flight/memory B04–B05 | P11/P15–P17 ĐÃ DUYỆT TEST, HEADER/CONNECT/POOL CÒN THIẾU |
| M03-G07 | Count/history/context/response bounded không truncate/thay ACL | RESPONSE1MiB ĐÃ DUYỆT TEST, GATE THỰC THI CHƯA ĐẠT |
| M03-G08 | Topology/proxy/peer identity/route scope và error ordering | LOOPBACK TEST ĐÃ CHỌN, FILTER/PRODUCTION M05 CHƯA CHỐT |
| M03-G09 | 429/503/413/431/414/timeout/Retry-After và headers đúng lớp | 429/413/503 ĐÃ DUYỆT TEST, CHƯA IMPLEMENT/NGHIỆM THU |
| M03-G10 | Metrics/log minimization, incident owner, counter/backup restore recovery | CHƯA M01/M02 SIGN-OFF |
| M03-G11 | Native PostgreSQL TEMP races + HTTP transport, source guard/provider mock | FOUNDATION PG/PHYSICAL-CONNECTION RACES ĐÃ CHẠY; HTTP QUOTA/TWO-JVM CHƯA |
| M03-G12 | Finite load scope, residual risks, schema/config rollout và operational sign-off | CHƯA DUYỆT; giữ đóng |

## 2. Ca kiểm thử đề xuất

**M03-T01..T32 đều PLANNED / NOT TESTED như policy/workflow M03.** Các test
parser/ACL/rollback hiện có không chứng minh rate limit hoặc byte/deadline mới.
Sau implementation/approval riêng, dùng fake users/key/policy, owned TEMP DB và
server khác 8080, không provider thật. Race dùng independent connection/TX,
barrier/latch có timeout, không outer test TX/sleep; assert DB sau commit và
status/body/headers thực. Transport cần socket/curl thật, không chỉ MockMvc.

| ID | Case | Assertion cần có |
|---|---|---|
| M03-T01 | Thiếu policy/con số/store approval, fixture positive tồn tại | Real intake vẫn503/UNKNOWN; không bật theo profile/env test hoặc default allow |
| M03-T02 | Request đúng cap byte và cap+1, UTF-8 đa byte/UTF-16 units/code points khác nhau | Inclusive byte bound theo profile,413 trước materialization; parser/field validation riêng, không suy từ 8192 String.length |
| M03-T03 | Header count/size/single Authorization, URI/query sát và vượt cap | Trusted layer reject431/414 theo profile, không echo header/JWT; chưa tới app không giả app JSON |
| M03-T04 | Chunked/no Content-Length/Expect100Continue/declared length không đại diện bytes thực | Actual streamed bytes bị chặn hữu hạn, không đọc toàn body hoặc chiếm memory không giới hạn |
| M03-T05 | Content-Encoding nén, MIME/charset/JSON invalid | Theo profile đã duyệt415/400, không decompress trước bound hoặc mở rộng DTO |
| M03-T06 | GET có body/query duplicate/unknown, malformed HTTP framing | App giữ400 khi đã tới app; conflicting framing bị connector reject theo profile, không tự viết HTTP parser |
| M03-T07 | Slow header/body, drip dưới idle hoặc client disconnect | Kiểm idle lẫn absolute bằng runtime thật; socket/worker được thu hồi theo profile, không suy client timeout là TX rollback |
| M03-T08 | JWT thiếu/sai/REFRESH/claims giả và key userId/header giả | Auth semantics giữ khi trong ingress bounds; không tạo counter clan/principal theo claims chưa verify, coarse reject không leak existence |
| M03-T09 | Foreign clan/report hoặc member dùng owner route | 401/403/404 đúng current ordering trong bounds; không bị dùng làm oracle/counter cardinality hoặc tiêu hao budget business của clan nạn nhân |
| M03-T10 | Retry replay đúng requestId/payload khi write quota hết | Current receipt200 nếu attempt/work/key/ACL cho phép; +0 case usage, attempt vẫn charge, không restore body/history |
| M03-T11 | Replay key khác payload hoặc duplicate-open đổi UUID | Existing409 không ghi case/history/usage mới; attempt cap vẫn bảo vệ HMAC/DB work |
| M03-T12 | Case terminal rồi gửi case mới, đổi key/password/deploy | Quota window không reset; case mới chỉ nhận nếu budget/policy thật cho phép |
| M03-T13 | Hai target tranh slot cuối của actor/clan, cùng và khác JVM | Đúng số winner theo cap; atomic multi-key, không overshoot/count-then-insert, loser429 hoặc503 theo failure thật |
| M03-T14 | Hai request cùng binding/open key tranh nhau | Một case/usage commit; loser replay hoặc409 đúng, không double charge qua TX recovery |
| M03-T15 | Audit/DB failure trước create commit | Case/history/audit/case usage rollback; attempt đã nhận không reset, không fake replay hoặc remap lỗi không liên quan |
| M03-T16 | Response/projection mất sau create commit | DB có case và usage đúng một lần dù HTTP lỗi; same-key retry không tạo thêm, không đếm theo201 |
| M03-T17 | Start/conclusion stale hoặc response mất sau commit | Không thêm case usage, command attempt vẫn tính; giữ version/ACL/state, không blind retry hoặc sửa reviewer |
| M03-T18 | Store timeout/lỗi/đầy/thiếu dependency | Affected operation503 fail-closed, khônglocal fallback/evict live counter, unrelated bug không fake429 |
| M03-T19 | Key churn theo path/UUID/claims/forwarded/IP, cleanup chạy khi full | Cardinality/scan bounded, unexpired budgets không reset, không tạo vô hạn rows hoặc bắn labels PII |
| M03-T20 | Window boundary/burst/clock skew hoặc policy revision đổi | Theo thuật toán đã duyệt, số nhận không vượt contract; không tin client timestamp, cap giảm không xóa usage |
| M03-T21 | Multi-key admission lock inversion/crash giữa reserve-finalize | All-or-none business accounting hoặc durable recovery đã duyệt; không deadlock/hanging/slot leak/allow trùng |
| M03-T22 | Restart hai JVM hoặc instance mới | Dùng shared usage/revision đúng policy, không reset theo RAM/deploy hoặc mỗi JVM được thêm quota |
| M03-T23 | Request nội bộ retry metadata40001 hoặc unique replay | Một HTTP attempt không bị charge lặp do retry nội bộ; command retry policy không tự mở rộng |
| M03-T24 | Large count/history/context/page/serialization | Giữ cap page/offset/ACL; không silently truncate actor history hoặc chuyển UNKNOWN thành SUFFICIENT, không trả list bị cắt như success hoặc suy lỗi response là command đã rollback |
| M03-T25 | In-flight/pool/query/lock/work budget hết | Bounded wait/memory/retry, kiểm outcome sau deadline; không tạo500 tùy ý hoặc cho request quay vòng vô hạn |
| M03-T26 | 429/503/413 và app errors | HTTP/body.status đúng lớp, no-store/no-referrer nếu profile yêu cầu, mã allowlist; Retry-After chỉ khi reset tin cậy, không negative/overflow/count bịa |
| M03-T27 | IP/NAT/proxy/trusted hop/direct connection | Không spoof Forwarded/XFF, phản ánh giới hạn fairness; không dùng IP làm danh tính/ngầm cấp role hoặc chia budget khác domain |
| M03-T28 | Log/APM/metrics khi payload/token/note/SQL chứa marker giả | Không raw data/PII/high-cardinality labels; chỉ sanitized evidence, M02 retention không bị bỏ qua |
| M03-T29 | Real default policy sau đầy đủ test giả | New intake/key vẫn503, assessmentUNKNOWN/actionunsupported; read ACL/receipt không bị coi mặc nhiên tắt bởi intake gate |
| M03-T30 | Filter scope/normalization/context path/HEAD/OPTIONS và domain khác | Guard không bị né với route hợp lệ, không tự mở method hoặc tác động OTP/Sharing/Donation/privacy; provider thật0 |
| M03-T31 | Restore quota store/backup cũ hoặc journal/revision thiếu | Không hồi usage thấp để nhận thêm trước reconcile; NO-GO khi thiếu proof, intake503 không thay restore read-admission M02 |
| M03-T32 | Clan/global cap và actor spam cố làm người khác mất kênh | Fairness/incident controls theo policy được duyệt, không lộ case count/ai báo hoặc thêm owner/admin exemption; chưa có người/kênh thì giữ NO-GO |

Sustained load, proxy/TLS/browser, arbitrary topology và production clock/capacity
không tự được duyệt bởi bảng này. Phải có fixture size, trần tải, môi trường và
điều kiện dừng cụ thể trước khi chạy; không gửi traffic thử lên IntelliJ 8080.

## 3. Mapping bằng chứng nền, không phải PASS cho M03

| Test hiện có | Chứng minh | Không chứng minh |
|---|---|---|
| ReportInputTest.rejectsTrailingJsonAndOversizedBody | Parser reject raw String lớn/trailing JSON | Ingress bytes, streaming/memory/slow-drip cap |
| ReportFoundationTest.pageBoundsRejectOverflowAndUnboundedOffset | Page/size/offset bounds | Query/response/runtime cost được giới hạn |
| ReportApiIntegrationTest.mismatchedRequestBindingAndDuplicateOpenCaseDoNotOverwriteOrLeak | Binding/open uniqueness và DTO privacy | Duplicate/replay attempt hoặc case quota được charge |
| ReportApiIntegrationTest.replayDoesNotNeedCurrentTargetOrNewIntakeButMissingHistoricalKeyFailsClosed | Replay lịch sử và missing-key503 | Replay rate limit, durable quota hoặc key policy thật |
| ReportRollbackIntegrationTest.failedAuditRollsBackCreateAndKeyCanBeRetriedWithoutFakeReplay | Domain/case-charge rollback và retry đúng | Attempt rate accounting/transport hoặc operational retention |
| ReportRollbackIntegrationTest.unrelatedIntegrityFailureIsNotConvertedToConflictOrLoggedWithSqlText | Unknown DB error không fake409/SQL leak | Store-error classifier/quota429 M03 đã tồn tại |
| ReportApiIntegrationTest.capacityOrPolicyFailureRollsBackInsteadOfTruncatingIntoSufficientCoverage | Context/policy failure không truncate trust | Limiter store finite/durable hoặc response cap đã có |
| ReportDefaultPolicyIntegrationTest.approvedAuthenticationAndTargetDoNotEnableRealIntakeOrCreateRows | Default fail-closed khi auth/target đúng | M03 real controls/operational sign-off |

Source: [Input](../src/test/java/com/company/project/module/moderation/ReportInputTest.java),
[foundation](../src/test/java/com/company/project/module/moderation/ReportFoundationTest.java),
[API](../src/test/java/com/company/project/module/moderation/ReportApiIntegrationTest.java),
[rollback](../src/test/java/com/company/project/module/moderation/ReportRollbackIntegrationTest.java),
[default policy](../src/test/java/com/company/project/module/moderation/ReportDefaultPolicyIntegrationTest.java).
[01D](report-01d-http-verification.md) native/HTTP là bằng chứng lịch sử riêng,
không gán thành quota/rate/transport/two-JVM/load acceptance của M03.

## 4. Kiểm tra phiên lập tài liệu

Hai docs mới + memory, không source/test/config/schema/ERD mới. H2 fast
`mvn clean install` UTC/halt-on-DDL-error/provider mock trên bản sao TEMP riêng:
**1782/1782 PASS, 129 suites, 0 failure/error/skipped, BUILD SUCCESS**, 10:02,
runner exit 0. XML/log/summary khớp, không lỗi DDL; hash 799 đầu vào không đổi,
so với M02 cũng không đổi gồm 17 file SQL. Loại trừ rõ 20 file suite tag
`postgres-concurrency`, không lấy H2 làm PostgreSQL acceptance.

Bằng chứng tại `%TEMP%\vietlineage-report-m03-1792057546696\summary.json` và
`h2-fast.log`. Không test runtime M03, PostgreSQL hoặc curl mới; 12 gate và
32 ca đề xuất vẫn chưa nghiệm thu, real Report tiếp tục đóng. Không benchmark
tải, real provider, current DB/IntelliJ changes hoặc commit/push.

Lượt ghi nhận thông số/schema plan sau đó: H2fast1782/129suites/0failure-error-
skipped/BUILD SUCCESS/08:59,799inputs và17SQL unchanged,20native files excluded,
runnerexit0. Không quota/schema/native/curl test mới. Receipt/evidence riêng ở
[schema plan](report-ops-m03-quota-schema-plan.md);32case/12gate vẫn chưa nghiệm thu,
18native cases mới cũng chỉ PLANNED, không cộng rerun vào số unique tests.

## 5. Phiếu duyệt chưa điền

| Mục | Trạng thái |
|---|---|
| Q01–Q08 và B01–B06, con số/window/burst/clock/profile | P01..P24 ĐÃ DUYỆT TEST; các mục chưa liệt kê vẫn chờ |
| M03-D01..D12, authority/store/schema/config và rollout scope | PARTIAL PARAMETERS APPROVED; SCHEMA/IMPLEMENT/ROLLOUT CHƯA DUYỆT |
| Counter/log/peer retention M02, reviewer/operator/kênh M01, topology M05 | CHƯA CHỐT |
| Native/transport/finite load plan, evidence và M03-G01..G12/T01..T32 | CHƯA IMPLEMENT/NGHIỆM THU |
| Mở real policy/intake hoặc provider | KHÔNG; giữ503/UNKNOWN/no real action |

Không tự điền chữ ký/người thật/PII/secret hoặc coi bản tài liệu là phê duyệt
schema. Duyệt contract không tự cho phép migration DB hiện tại, restart backend,
deploy quota, chạy tải, mở Sharing/Donation provider, commit hoặc push.
