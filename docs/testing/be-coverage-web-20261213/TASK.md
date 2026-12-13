# Nhiệm vụ AI web: tiếp tục code trực tiếp trên nhánh BE coverage

Repository: https://github.com/phonglvn21204/VietLineage

Nhánh duy nhất được ghi: `codex/be-coverage-90-20261212`.

Người dùng yêu cầu chuyển từ trao đổi ZIP sang code trực tiếp trên nhánh GitHub. Yêu cầu mới cho phép commit/push công việc trên nhánh này, thay phần cấm commit/push trong các tin Batch1–3 cũ. Không force-push, merge hoặc deploy. AI local sẽ review và verify commit bạn bàn giao; trong lúc bạn code, AI local không đồng thời sửa nhánh.

Đọc trước `AGENTS.md`, toàn bộ `memory.md`, style guide và `docs/testing/be-coverage-web-20261213/README.md`. Lấy đúng remote HEAD hiện tại, báo SHA đầu vào, không quay lại các base/patch ZIP cũ hoặc sửa main.

Mốc AI local đã chạy: full H2 K4939/4939 PASS,0 failure/error/skip; LINE91,36%,BRANCH78,28%. NativeI2 đủ404/404 PASS,43 reports;1410 main class files khớp H2K. Chưa phải acceptance90%. Các số có nguồn trong thư mục bàn giao; source test H2/native khác nhau, không cộng thành tổng test hệ thống duy nhất.

Mục tiêu tiếp tục là90% cả LINE và BRANCH bằng test nghiệp vụ có oracle rõ. Dùng `be-classes.csv`, `be-missed-methods.csv`, `be-missed-branches.csv` sau K để chọn nhánh. Đọc test hiện hữu trước khi viết, lập requirement -> predicate/source line -> test -> expected result -> kết quả đã chạy. Không thêm test trùng hoặc getter/equals/hashCode để lấp số.

Có4 bản nháp trong `next-batch-drafts/*.java.txt`, chưa compile/chưa chạy và chưa tích hợp. Có thể review, sửa fixture/API theo source thật rồi đưa vào package `src/test/java` tương ứng. Không mặc định bản nháp đúng, không gọi chúng PASS hoặc cộng vào4939 trước khi chạy.

Ưu tiên nhiều domain: import planning/writer, succession/authority, branch/member lifecycle, financial command/BankHub, event finance, relationship/Excel, website. Giữ nguyên2 production fixes đã tái hiện về Event lock order và subscription precision. Bug production mới chỉ sửa khi có repro và regression; không đổi production để tăng coverage.

Sau mỗi đợt: focused tests, `mvn clean install` phù hợp phạm vi, đọc counters thật, cập nhật memory và commit/push đúng nhánh. Baseline có thể dùng `-Dvietlineage.coverage.check.skip=true` để đo dưới90%; phải ghi rõ baseline. Khi nghiệm thu phải bỏ skip, chạy runner acceptance và mọi native group với cùng một compile, zero failures/errors/skips. Không bỏ guard DB/TEMP/role/port hoặc thay test native bằng mock.

Không sửa FE, migration đã apply, exclusions/mẫu số, assertion, timeout hoặc crypto để làm xanh. Chỉ dùng dữ liệu test và DB disposable, không ghi secret.

Nếu môi trường web thiếu Java/Maven/PostgreSQL hoặc quyền push: ghi rõ BLOCKED/NOT RUN và nguyên nhân cụ thể; không khẳng định đã chạy/đạt90%. Gửi đúng commit hoặc diff đã chuẩn bị để AI local kiểm chứng, không tự quay về quy trình ZIP khi đã có quyền ghi nhánh.

Bàn giao cuối mỗi đợt: remote commit SHA, file đã đổi, requirement/test mapping, commands và số pass/fail/skip thực tế, coverage counters, phần NOT RUN và việc còn lại. Dừng ở trạng thái review được; không merge/deploy.
