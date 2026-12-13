# BE coverage — web Batch 03 — 2026-12-13

Input commit: `f9a7d1da55c4b4b8293ef332297968d4d7e168dc`. Branch: `codex/be-coverage-90-20261212`. Người dùng cho phép commit/push trực tiếp lên đúng nhánh; không force-push, merge hoặc deploy.

## Kết quả chính

Thêm **75 phương thức / 160 lượt test nghiệp vụ**, trong **6 file test mới**. Focused **160/160 PASS**; fresh full H2 **5.432/5.432 PASS**. Tất cả test cũ được giữ nguyên cả source và testcase identity. Chỉ test BE, memory và tài liệu bàn giao thay đổi.

Full JaCoCo: **LINE 26,171/28,276 = 92.555524%**, **BRANCH 13,354/16,480 = 81.031553%**. Chưa đạt mục tiêu 90% BRANCH; cần thêm **1,478 nhánh**, với ngưỡng 14.832/16.480 giữ nguyên. Coverage check **NOT RUN** vì các lệnh là measurement với skip check tường minh; không suy BUILD SUCCESS thành gate 90% PASS.

## Các quyết định nghiệp vụ được bổ sung

| Phần | Methods | Ca thực thi | Nội dung và trạng thái được bảo vệ |
|---|---:|---:|---|
| FamilyRelationship |14|48|Khoảng hôn phối/tuổi cha mẹ từ nguồn ngày chưa chắc chắn; cảnh báo chỉ owner; quyền/scope/role; counterpart đúng người/con/cây; rollback primary fact/audit/tree khi counterpart bị từ chối.|
| GenealogyExcel |26|45|Unknown name/duplicate/profile semantics; episode; đủ hai cha mẹ và đúng hôn phối; ID sibling; giới hạn export/candidate; owner/actor/version replay; rollback người/tên phụ/quan hệ đã flush và retry cùng command.|
| DonationFinancial |15|21|Hướng dẫn trả tiền đúng donor/intent; binding receipt/time; correction 0 hoặc tăng; stale campaign; lựa chọn REFUND; phân trang ledger theo clan; replay sau lock kiểm lại quyền hiện tại.|
| Report |20|46|Xử lý uniqueness/reference đúng mã; replay theo khóa fingerprint lịch sử; thu hồi quyền; nội dung scrubbed; monotonic lifecycle time; retry metadata có giới hạn và không retry ghi.|

Chi tiết từng phương thức và kết quả nghiệp vụ: [requirements.md](requirements.md), [requirements.json](requirements.json). Đối chiếu số lượt source/runtime: [case-inventory.json](case-inventory.json), [focused-validated.json](focused-validated.json), [full-validated.json](full-validated.json).

Các integration test không có outer test transaction che khuất commit của request. Negative writes so sánh scoped JDBC snapshots sau response. Ca lỗi counterpart kiểm đúng rollback quan hệ đầu, history và revision cây. Ca lỗi audit Excel kiểm trực tiếp trong transaction rằng members/alias/edge đã flush, rồi sau HTTP 409 xác minh dữ liệu trở về nguyên trạng và retry cùng file/version/hash/key thành công.

Unit tests giữ rõ ranh giới chứng minh: repository/policy faults, transaction-manager callbacks và state của đối tượng mock không phải bằng chứng persisted rollback hoặc khóa/concurrency PostgreSQL. Capacity test đọc/ghi workbook thật nhưng repository result/Specification được mock; không phải benchmark cơ sở dữ liệu sát trần.

## Lịch sử chạy thực tế

| Run | Maven exit | XML reports | Tests | Failure/error/skip | Giây |
|---|---:|---:|---:|---|---:|
|`batch03-baseline-h2-01`|1|0|0|0/0/0|4.597|
|`batch03-baseline-h2-02`|0|289|5272|0/0/0|659.143|
|`batch03-focused-01`|0|6|160|0/0/0|124.55|
|`batch03-full-h2-01`|0|295|5432|0/0/0|714.558|

`batch03-baseline-h2-01` dừng trước test: Java runtime mặc định không có `lib/ct.sym`, nên compiler báo `release version 17 not supported`. Không coi 0 tests / 0 errors là PASS. Sau khi cài JDK Temurin 21.0.10+7 đầy đủ và đối chiếu archive checksum, baseline mới được chạy ở build/report/JaCoCo directory hoàn toàn mới.

Các run thành công đều `clean install`, exit 0 / BUILD SUCCESS; không gộp focused với full, không gộp exec data hoặc cộng lại các lượt thất bại. [commands.json](commands.json) ghi từng mảng lệnh thực thi và [results.json](results.json) ghi counters thực tế.

Runtime: Maven 3.9.9, Temurin 21.0.10+7, javac release 17, JaCoCo 0.8.15, UTC; dependency cache offline. ByteBuddy 1.14.13 agent nạp sẵn. Maven Xmx 1024m; test JVM Xmx 2048m / metaspace 768m. TEMP/TMP/TMPDIR/java.io.tmpdir cùng thư mục riêng từng run; JWT/OTP test keys sinh trong memory và không ghi vào bàn giao. Baseline thành công dùng cache/min-idle mặc định; focused/full dùng cờ tiến trình context cache 8 và Hikari minimum-idle 0. Không sửa POM, timeout, crypto, thresholds, exclusions hoặc test selection của full H2.

## Counters JaCoCo

| Metric | Baseline mới | Full Batch 03 | Covered delta |
|---|---:|---:|---:|
|LINE|26,118/28,276 = 92.368086%|26,171/28,276 = 92.555524%|+53|
|BRANCH|13,247/16,480 = 80.382282%|13,354/16,480 = 81.031553%|+107|

Missed còn lại: **2,105 LINE**, **3,126 BRANCH**. Mẫu số vẫn 28.276 LINE / 16.480 BRANCH.

| Class ưu tiên | BRANCH trước | BRANCH sau | Tăng covered | LINE sau |
|---|---:|---:|---:|---:|
|`FamilyRelationshipServiceImpl`|113/148 = 76.351351%|144/148 = 97.297297%|+31|258/258 = 100.000000%|
|`GenealogyExcelServiceImpl`|117/150 = 78.000000%|148/150 = 98.666667%|+31|200/202 = 99.009901%|
|`DonationFinancialServiceImpl`|162/191 = 84.816754%|179/191 = 93.717277%|+17|338/342 = 98.830409%|
|`ReportServiceImpl`|181/210 = 86.190476%|203/210 = 96.666667%|+22|291/292 = 99.657534%|

[coverage-comparison.json](coverage-comparison.json) lưu tất cả class thay đổi counters, kể cả ngoài bốn class ưu tiên. Delta toàn bundle là số quan sát giữa hai run, không tự gán mọi thay đổi đường chạy ở class khác cho test mới. Các cờ cache của baseline/full khác như ghi trên; production bytecode vẫn bằng nhau. Cụ thể, bốn class ưu tiên tăng tổng cộng 101 covered BRANCH; ngoài nhóm này còn có `AuthServiceImpl` tăng 1 BRANCH và `SubscriptionSePayServiceImpl` tăng 1 BRANCH / 5 LINE. Hai biến thiên ngoài phạm vi này được giữ trong bảng so sánh, không quy thành hiệu quả của test mới.

Ba CSV [be-classes.csv](be-classes.csv), [be-missed-methods.csv](be-missed-methods.csv), [be-missed-branches.csv](be-missed-branches.csv) được sinh lại từ duy nhất XML full cuối đã hoàn tất. [coverage-summary.json](coverage-summary.json) và validator độc lập đối chiếu report/package/source/class counters; LINE của nested classes không được cộng đè để đổi mẫu số.

So sánh với artifact web Batch 02 cùng input: 1.728 source/POM và 1.410 production .class đều giống nhau; baseline mới chỉ giảm một covered BRANCH tại `AuthServiceImpl` (121 → 120), LINE class giữ nguyên. [baseline-versus-historical.json](baseline-versus-historical.json) ghi đối chiếu này. Đây là biến thiên đường chạy đã thấy trước khi thêm test Batch 03.

Mốc người dùng cung cấp cho input là 5.272 H2 và 69 PostgreSQL finance PASS, LINE 92,38% / BRANCH 80,41%. Đây là xác minh của AI local; bảng trên dùng số nguyên từ baseline mới trong phiên này. Không suy ngược numerator từ tỷ lệ làm tròn của local.

## Tính toàn vẹn

- **1728 file src/POM gốc** không đổi; chỉ thêm 6 test, thành 1734 file. Tất cả 2056 tracked files ngoài memory khớp input tại kiểm tra scope; các tài liệu Batch 03 là mới.
- Source fingerprint trước/sau mỗi run thành công khớp. Tất cả production Java/resource/POM, SQL, FE, assertions cũ và hai bugfix đã có ở input đều giữ nguyên.
- Cả 1.410 production .class giống nhau giữa baseline/focused/full; không đổi mẫu số hoặc bytecode để tăng coverage.
- Focused/full cùng **515 test.class** và hash inventory. Full giữ đủ 5.272 baseline testcase identities; đúng 160 ca mới khớp 75 phương thức, không missing/duplicate/retry/flaky/skip.
- Evidence JSON không sao chép XML properties, raw log, secret hoặc raw runtime testcase parameter text; invocation identity được băm trong validator độc lập. Case inventory giữ các biến thể synthetic khai báo trong source để reviewer đối chiếu. `SHA256SUMS` dùng bytes đã stage của Git. Các đường dẫn checksum tính từ repository root; có thể đối chiếu bằng `sha256sum -c docs/testing/be-coverage-web-20261213/web-batch-03/SHA256SUMS` trên checkout LF.

## Chưa xác minh và bước AI local review

**Chưa chạy trong Batch 03:** `pg-main`, `pg-finance`, `pg-bank`, `pg-clan`; runner nghiệm thu chung và gate 90% không skip; provider/bank/S3 thật, FE hoặc deploy. Runtime kiểm không có postgres/initdb/pg_ctl/psql, Docker/Podman/pwsh; không có PG16 disposable đúng guard được cung cấp. Không bypass guard. 69 finance local là kết quả input, không phải kết quả web của commit này.

[acceptance-plan.json](acceptance-plan.json) chỉ nâng H2 minimum 5.272 → 5.432, giữ 43 native classes và minima main 323 / finance 69 / bank 22 / clan 18. [acceptance-plan-validation.json](acceptance-plan-validation.json) chỉ xác nhận cấu trúc plan, không chạy nghiệm thu. Các integration class mới không tự được kế thừa trong subclass native; chạy thêm trên PostgreSQL cần setup guard phù hợp.

1. Fetch/pull đúng nhánh, kiểm SHA bàn giao trong chat và diff từ input; review sáu file mới cùng oracles/snapshots.
2. Chạy focused sáu class: kỳ vọng 160 ca. Chạy fresh full H2 không selector trên output directory mới: kỳ vọng 5.432 ca, zero failure/error/skip; đối chiếu counters nguyên thay vì chỉ tỷ lệ làm tròn.
3. Chạy native theo plan trên PG16 test sở hữu riêng; nếu cần chứng minh native cho ca H2 mới, bổ sung setup/harness đúng guard. Không lấy mock hoặc H2 làm bằng chứng khóa/trigger PostgreSQL.
4. Tiếp tục các nhánh nghiệp vụ trong CSV mới. Nghiệm thu cuối phải có cùng compilation, đủ 5 nhóm và check 90% LINE + BRANCH không skip. Không gộp run từ source/bytecode khác.

Phạm vi phiên này kết thúc ở commit/push nhánh bàn giao để AI local review. Không merge/deploy.
