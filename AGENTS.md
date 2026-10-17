# Quy ước AI cho team VietLineage

> Áp dụng cho TẤT CẢ thành viên trong nhóm khi dùng bất kỳ AI coding tool nào trên project này — không riêng người tạo ra file này.
> Mọi AI làm việc trong thư mục này (Muse Spark, Codex, Cursor, Copilot, Gemini...) đều tuân thủ file này.
> File này được OpenCode/Codex/Cursor và hầu hết AI coding đọc tự động khi mở project.

## 1. Đọc trước — `memory.md` + tài liệu nền

- Đầu mỗi phiên, **đọc toàn bộ `memory.md`** ở thư mục gốc (bối cảnh, trạng thái, việc tiếp theo, lỗi đã biết, quyết định đã chốt) trước khi sửa code.
- Đọc thêm khi đụng phần việc liên quan:
  - Style code: `.agent/rules/code-style-guide.md`
  - Hiện trạng chi tiết codebase: `docs/codebase-report-2026-09-16.md`
- Kiến trúc backend là **modular monolith theo domain**: `common/*` cho hạ tầng dùng chung và `module/<domain>/*` cho nghiệp vụ. Module mới phải nằm dưới `com.company.project.module.<domain>` và theo slice `controller → dto → service → service/impl → repository → entity/enums → mapper` (kèm `validator/` cho input validator và `support/` cho calculator/authorization khi các lớp đó cần thiết).
- **Không tạo lại** các package layer toàn cục cũ như `com.company.project.controller`, `service`, `repository`, `entity`, `dto`, `mapper`, `exception`.
- Validation chia 2 loại: **input thuần** (shape payload, allowlist field, format URL/key, giới hạn token/page) đặt ở `module/<domain>/validator/`; **invariant phải chạy dưới lock cây/transaction** (version conflict, cycle, race, check toàn cây) giữ trong service — không tách khỏi lock.

## 2. Cập nhật sau — `memory.md`

- Cuối mỗi phiên **có thay đổi code**, cập nhật `memory.md`:
  - Dòng `Cập nhật lần cuối: <ngày> (<việc đã làm gọn 1-2 dòng>)`
  - Các mục liên quan: `TRẠNG THÁI HIỆN TẠI` / `VIỆC TIẾP THEO` / `LỖI ĐÃ BIẾT` / `QUYẾT ĐỊNH ĐÃ CHỐT`
- Chỉ ghi điều **đã làm và verify thật** (`mvn clean install` / `mvn test` đã chạy, số pass) — không suy đoán, không ghi việc dự định như đã xong.
- Phiên chỉ đọc / hỏi đáp (không đổi code): không cần cập nhật.

## 3. An toàn mặc định

- Chỉ commit/push khi được yêu cầu rõ. Không force-push.
- Không ghi secret, key, password vào code hay `memory.md` (chỉ ghi tên biến môi trường).
- Không xóa file migration đã apply; giai đoạn base hiện tại: không cộng dồn V2/V3 (xem quyết định trong `memory.md`).
- Build lại (`mvn clean install`) sau mỗi phần việc và báo số test trước khi sang phần tiếp theo.
