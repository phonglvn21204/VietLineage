# GEN-PRIV-PERF-01: kiểm chứng và sửa truy vấn privacy scrub

Ngày kiểm chứng: 16/10/2026. Phạm vi: xử lý sibling-order assertion trong
`MemberPrivacyServiceImpl.scrub()`, nối tiếp chẩn đoán còn mở của DUP-01A.
Không thêm endpoint, quyền, schema, index, migration hay cơ chế merge mới.

## Kết luận và phạm vi sửa

Đã tái hiện truy vấn cũ timeout trên PostgreSQL 16.15 với dữ liệu giả đã commit.
Repository reader dùng cho scrub vô tình nhận EntityGraph của reader graph:
tải ba hồ sơ parent/older/younger trong khi scrub chỉ sửa sourceNote và visibility
của assertion. Khi thống kê bảng chưa có, planner có thể chọn nested-loop bất lợi.

Bản sửa chỉ thay hai file main:

- `SiblingOrderAssertionRepository.findIncidentToMember()`: JPQL cùng điều kiện OR
  theo ba FK; không EntityGraph, không tải các hồ sơ liên quan.
- `MemberPrivacyServiceImpl.scrub()`: gọi reader mới, giữ nguyên Page 20.001,
  ngưỡng 20.000, dirty checking/version, note/visibility, hold, quyền và hai-phase
  transaction/storage của flow hiện hành.

Không thêm bộ lọc archived/visibility/tree vào truy vấn erasure: hold đã archive
nguồn, nhưng các assertion tham chiếu nguồn vẫn phải được làm sạch. Reader
`findAll(spec, page)` với EntityGraph cũ vẫn giữ nguyên cho graph/kinship/merge.
Không dùng bulk update để bỏ qua version/auditing. Không thay POM/config/SQL.

## Chẩn đoán có đối chứng

Cụm native PostgreSQL 16.15 hoàn toàn mới, loopback 15442, chỉ dữ liệu giả.
Diagnostic áp schema V1 có sẵn vào DB mới; không áp migration lên DB đang dùng.

Fixture SQL có đúng **10.062 family_members đã commit, 0 sibling_order_assertions**.
Trước đo, cả hai bảng có `reltuples=-1, relpages=0`. SQL cũ lấy từ log chẩn đoán
DUP-01A, thay bind bằng ID giả và giữ limit 20.001; truy vấn hẹp giữ cùng predicate.

| Đo riêng SQL | Kết quả |
|---|---|
| EXPLAIN cũ trước ANALYZE | Ba member index scan không có Index Cond trong nested loops; estimated width 34.145 |
| EXPLAIN hẹp trước ANALYZE | Không join member; estimated width 1.088 |
| EXPLAIN ANALYZE cũ trước thống kê | Timeout 8 giây, SQLSTATE 57014; wall 8.099 ms |
| EXPLAIN ANALYZE hẹp cùng trạng thái | Execution Time 0,028 ms; wall 40 ms |
| SQL cũ sau ANALYZE đối chứng | Execution Time 0,121 ms; wall 37 ms |
| SQL hẹp sau ANALYZE đối chứng | Execution Time 0,025 ms; wall 36 ms |

Sau ANALYZE, truy vấn cũ bắt đầu từ bảng assertion rỗng; các join member không
được thực thi. Row count sau probe vẫn 10.062/0. ANALYZE chỉ chạy trên cụm giả.

Đây là nguyên nhân đã chứng minh trong điều kiện tái hiện, không khẳng định biết
thống kê tại thời điểm lượt DUP-01A lịch sử bị dừng. Không kết luận PostgreSQL/JIT
bug, không suy ra số vòng lặp thực tế từ plan cũ bị hủy, không coi một phép đo là
SLA. Execution Time do EXPLAIN báo không phải toàn thời gian API hay kết nối.

Cơ sở đọc bằng chứng: PostgreSQL phân biệt plan estimates với số liệu thực thi
trong [Using EXPLAIN](https://www.postgresql.org/docs/16/using-explain.html);
vai trò thống kê và ANALYZE được mô tả tại
[Statistics Used by the Planner](https://www.postgresql.org/docs/16/planner-stats.html).
Timeout chỉ là guard trong test, theo
[Client Connection Defaults](https://www.postgresql.org/docs/16/runtime-config-client.html),
không phải cấu hình vận hành mới.

## Regression và test mới

`MemberPrivacySiblingOrderIntegrationTest`: **6 ca**, chạy cả H2 và PostgreSQL,
không có outer test transaction; dữ liệu batch được commit trước gọi flow:

1. Scrub cả ba vai trò, chỉ một lần/assertion; FK giữ nguyên, version tăng một;
   assertion không liên quan và các hồ sơ khác không bị thay đổi.
2. Tập assertion rỗng vẫn hoàn tất; SQL reader không join member.
3. Content/count/paging dùng cùng OR; một dòng legacy trùng hai vai trò không bị
   đếm/lấy hai lần. Đây là fixture DB để kiểm tra reader, không khẳng định API
   tạo sibling cho phép quan hệ legacy đó.
4. Reader graph cũ vẫn eager-load đủ ba hồ sơ như trước.
5. Đúng 20.000 assertion hoàn tất, giữ đủ dòng, note được làm sạch,
   visibility RESTRICTED và version tăng.
6. 20.001 trả 409 PRIVACY_REFERENCE_LIMIT: hold/archive vẫn bền vững; transaction
   scrub rollback alias/note/version, chưa xóa trực tiếp định danh; request PROCESSING.

StatementInspector test-only chỉ quan sát SQL, không đổi SQL; bắt reader/count
của assertion và assert không có JOIN. Helper không thuộc main/JAR.

`MemberPrivacyPostgresPerformanceIntegrationTest`: **1 ca native-only**, tag
`postgres-concurrency` để dùng cùng runner PostgreSQL hiện có, không phải ca race:

- Chỉ nhận URL DB ngẫu nhiên do runner sở hữu ở loopback 15442; chặn DB ngoài scope.
- Thêm 10.062 profile giả không liên quan bằng transaction commit; xác minh không
  có outer test transaction và dữ liệu tồn tại trước flow.
- Gọi submit/process privacy thực bằng MockMvc; storage mock, process 200 COMPLETED,
  hồ sơ đích đã xóa định danh, 10.062 filler không bị hold/erasure.
- Test-only statement_timeout 8 giây và assertTimeout 15 giây cho process.
- Cleanup sau toàn bộ đo/assert mới ANALYZE trên DB giả rồi xóa riêng filler của
  test theo batch 500/transaction. Cleanup không nằm trong thời gian API đo được.
- Không sửa emailVerified/hash, không dùng dữ liệu cá nhân hay provider thật.

## Lượt kiểm chứng thực tế

Giữ nguyên log đỏ, không sửa lịch sử để báo tất cả đều xanh:

- **Trước sửa main**: H2 21 unit PASS; native 22 ca, **1 failure**, process thực
  mong đợi 200 nhưng nhận 500 do timeout. BUILD FAILURE, exit 1.
- **Sau sửa main, chẩn đoán đầu**: H2 100 PASS; native 101 ca,
  **0 failure/1 error** trong cleanup fixture. Process đã 200 COMPLETED trong
  98 ms, nhưng cả lượt native vẫn BUILD FAILURE. Chỉ sửa cleanup test như trên;
  không có bản sửa business logic thứ hai.
- Các lượt xanh cuối và clean-install được ghi riêng bên dưới.

| Lượt cuối | Tests | Suites | Fail/Error/Skip | BUILD |
|---|---:|---:|---|---|
| H2 focused regression | 100 | 9 | 0/0/0 | SUCCESS |
| PostgreSQL 16.15 legacy focused | 101 | 10 | 0/0/0 | SUCCESS |
| H2 focused trong lượt fresh | 6 | 1 | 0/0/0 | SUCCESS |
| PostgreSQL 16.15 fresh focused | 7 | 2 | 0/0/0 | SUCCESS |
| H2 toàn suite, clean install lượt đầu | 1933 | 141 | 1/0/0 | FAILURE |
| H2 chẩn đoán ReportQuotaHttpIntegrationTest chạy riêng, source không đổi | 1 | 1 | 0/0/0 | SUCCESS |
| H2 toàn suite, clean install UTC kiểm tra tái lập, source không đổi | 1933 | 141 | 0/0/0 | SUCCESS |

Native legacy process đo được **91 ms**, fresh **115 ms**, với 10.062 filler đã
commit. Đây là thời gian toàn process MockMvc trên fixture cụ thể, không phải
curl/network E2E, không phải benchmark tải hay SLA production. Tổng native legacy
có 25 unit tests DUP và 76 integration tests (MockMvc hoặc repository/DB trực
tiếp); không diễn giải 101 ca đều là HTTP hoặc đều chạy SQL.

Focused regression gồm privacy, lifecycle/merge, duplicate, sibling-order,
FamilyTreeSecurity và AUTH-01. Lượt fresh chỉ chạy hai class privacy mới, không
phải toàn regression fresh.

Full H2 lượt đầu hoàn tất 1.933 ca: 1.932 PASS, 1 FAIL tại
`ReportQuotaHttpIntegrationTest.stagedAuthenticationOpenCapReplayAndValidationAccounting`,
dòng 127: charge sau lỗi response mong đợi 1 nhưng thực tế 0. Không có test error,
skip hoặc DDL error; 141 XML có UTC/halt-on-DDL-error. Source 842 inputs không đổi.
Maven exit 1, chưa tạo JAR trong lượt này. Parser tổng kết ban đầu chỉ nhận prefix
INFO nên LogXmlMatch=false khi Maven ghi tổng kết lỗi bằng prefix ERROR; phải
đối chiếu dòng ERROR tổng cuối với XML, không diễn giải là thêm test failure.

Ca Report trên chạy riêng một lượt trên snapshot mới cùng source thì 1/1 PASS,
BUILD SUCCESS; JAR không chứa test helper. Chưa xác minh được root cause của
failure trong toàn suite, không kết luận do fix privacy, clock hay lỗi production.
Không sửa Report hoặc bỏ qua ca này để lấy kết quả xanh. Một lượt toàn suite
kiểm tra tái lập trên source không đổi đã hoàn tất **1.933/1.933 PASS, 141 suites,
BUILD SUCCESS, exit 0, 03:02**. Ca Report đó cũng PASS trong lượt này. Đây là
failure không tái hiện trong hai lượt kiểm tra tiếp theo, không phải bug đã tìm
nguyên nhân hoặc đã sửa. Giữ cả lượt đỏ, chẩn đoán riêng và lượt xanh cuối.

Full H2 dùng `mvn clean install "-Duser.timezone=UTC"`, halt-on-DDL-error và
scheduler Event tắt. Cố ý loại **23 file native-tagged postgres-concurrency**;
không phải full H2 unfiltered hoặc full PostgreSQL. 141 XML xác nhận UTC/halt-DDL,
XML/log/summary khớp; 0 DDL error. 842 POM/src inputs và inventory byte-identical
trước/sau build; JAR có controller DUP hiện hữu, **0 test helper**. Đối chiếu lại
tổng kết prefix ERROR của lượt full đỏ với XML cũng khớp 1.933/1/0/0.

## Cô lập và bằng chứng

Mọi lượt native dùng binary PostgreSQL **16.15** có sẵn, initdb/pg_ctl tạo cụm mới
ở loopback 15442, trust role chỉ trong cụm test do runner sở hữu. Flyway/validate
legacy (`postgres`) hoặc fresh (`postgres,postgres-fresh-upgrade`, guard test)
theo runner, không đổi migration. Các cụm test đã dừng, port 15442 không còn
listener. Không kết nối DB hiện tại
15433/5432, không restart/kill IntelliJ, không gọi SMS/email/storage/bank thật.

Các snapshot build riêng gồm **842 POM/src inputs** trên source bàn giao, khớp
byte trước/sau native. Giữ nguyên runner và toàn bộ 19 SQL có sẵn trong src.

Bằng chứng private/ignored trong `E:/SEP_490/target/`:

- `privacy-perf01-eab623061e634cd5bb3461acfcd1457c`: baseline, EXPLAIN JSON,
  stats/row count/SQL probe và log timeout đỏ.
- `vietlineage-donation01f-privacy-perf01-before-20261016`: real-flow trước fix.
- `vietlineage-donation01f-privacy-perf01-after-20261016`: process xanh nhưng
  cleanup đỏ, giữ nguyên kết quả.
- `vietlineage-donation01f-privacy-perf01-after2-20261016`: focused legacy cuối.
- `vietlineage-donation01f-privacy-perf01-fresh-20261016`: focused fresh cuối.
- `privacy-perf01-h2-final-1cceaabc2b8442ef90d48dcc1446c30a`: clean-install riêng.
- `privacy-perf01-report-diagnostic-226f783ae9744b00bb0ca53dc73a4159`: Report chạy riêng.
- `privacy-perf01-h2-confirm-2606824796bf48a2ba3bd1199bf8e584`: toàn suite kiểm tra tái lập.

Không coi target là kho lưu bằng chứng dài hạn; không đưa fixture, DB hoặc log
thô vào Git. Không stage/commit/push; giữ research untracked và các thay đổi từ
task trước. Gate Report/sharing và bank/proof thật không thay đổi.

Kiểm tra bàn giao: baseline 842 inputs chỉ đổi hai main file nêu trên và memory;
POM/src chỉ thêm hai test class. Không thiếu file, cả 19 SQL src giữ nguyên hash;
842 POM/src của lượt build xanh khớp workspace sau build. Bảy file thuộc phần
việc này: hai main, hai test, báo cáo này, follow-up báo cáo DUP và memory.
UTF-8 strict/no BOM, không conflict marker/trailing whitespace trên bảy file;
`git diff --check` exit 0 (chỉ cảnh báo chuyển LF/CRLF, không đổi config để che).
Scan 740 log/XML/txt của các lượt này không thấy JWT lexeme; không phải audit
secret/PII toàn diện. Không còn JVM/cluster do lượt này sở hữu, không kill app khác.

Git cuối: branch `feat/clan-member-onboarding`, HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72` không đổi; 15 tracked modified,
65 untracked entries (bao gồm work từ trước), staged 0; research tracked 0 và
`research/` vẫn untracked. Không commit hoặc push.

## Giới hạn còn lại

**NOT TESTED**: full PostgreSQL regression, curl standalone, native Asia timezone,
tải đồng thời/SLA, quy mô assertion hàng triệu, fuzzy/precision-recall DUP.
Test này không chứng minh PostgreSQL race hay deadline dưới cạnh tranh.

Failure Report quota nêu trên cần theo dõi/điều tra riêng nếu tái hiện; nguyên
nhân vẫn UNKNOWN. Không coi lần chạy lại xanh là bằng chứng failure ban đầu đã
được sửa hoặc module Report đã được nghiệm thu bổ sung.

Flyway hiện tại có cảnh báo PostgreSQL 16.15 mới hơn phạm vi vendor đã kiểm thử
(đến PostgreSQL 15). Hai lượt native vẫn migrate/validate và chạy test thành công;
không diễn giải đó là chứng nhận hỗ trợ chính thức. Không nâng dependency ngoài
phạm vi để che cảnh báo này.

Bản sửa loại bỏ việc đọc hồ sơ dư ở scrub; không thay thế autovacuum/ANALYZE vận
hành hay bảo đảm mọi truy vấn privacy đã tối ưu. Nếu benchmark sau này chứng minh
cần index/schema, phải chốt scope và duyệt migration riêng, không tự thêm trong
task này. Durable confirm/reject và fuzzy/cross-tree vẫn ngoài DUP-01A.

