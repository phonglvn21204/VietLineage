# Bàn giao BE coverage cho AI web — 13/12/2026

Repository: https://github.com/phonglvn21204/VietLineage

Nhánh tiếp tục: `codex/be-coverage-90-20261212`. Người dùng yêu cầu AI web code trực tiếp trên nhánh GitHub này; AI local chuyển sang review và kiểm chứng. Không cần gửi ZIP/patch qua lại. Không merge hoặc deploy.

## Mốc đã chạy thật

| Phạm vi | Kết quả | Coverage |
| --- | --- | --- |
| H2 Phase K, `mvn clean install` | 4939/4939, 283 XML reports, 0 failure/error/skip | LINE25832/28276 =91,36%; BRANCH12901/16480 =78,28% |
| PostgreSQL16.16 snapshot I2 | 404/404, 43 reports, 0 failure/error/skip | Main323, finance41, bank22, clan18; chưa phải gate90% |

Đã đối chiếu SHA256 cả1410 main class files của H2K và nativeI2: khớp hoàn toàn. Source test hai snapshot khác nhau, vì J/K chỉ thêm test H2. Không cộng4939+404 thành số test duy nhất của toàn hệ thống: native subclasses có ca kế thừa.

H2K source fingerprint trong checkout Windows: `83035fb4169551874483583a36225e9fd44ae4e0c731287b5f3856701f2e6874`. NativeI2 source fingerprint: `e311cb80a8fd526f015582b1fd2b7fcbc8718b4c3b10367f31a14983821e26bb`. Đây là fingerprint bytes của input cục bộ tại lúc chạy, không phải Git commit SHA; cần đo lại trên checkout web, đặc biệt khi khác LF/CRLF.

Baseline có bỏ qua coverage check để đo số; **chưa đạt nghiệm thu90%**. Với mẫu số H2 hiện tại còn thiếu1931 covered branches để đạt90% nhánh. Gate cuối dùng coverage gộp cùng một build, không lấy số H2 này làm kết luận cuối.

## Source đã có

- Đã tích hợp và review Batch1–3 cùng các đợt local A–K; không áp lại ZIP/patch cũ trên nhánh này.
- Chỉ BE; FE và SQL migration đã apply không bị sửa.
- Hai production fix có bằng chứng: Event lấy shared clan lock trước tree để tránh deadlock FK/clan/tree PostgreSQL; subscription start mới/lapsed truncate MICROS để tránh DB làm tròn vào tương lai. Giữ nguyên paid-through của renewal.
- Lỗi subscription được tái hiện trong các lượt API lặp:1/200 rồi3/200 FAIL; regression xác định7 ca trước sửa5 FAIL, sau sửa7/7 PASS;200/200 API diagnostic sau sửa PASS. Các lần lặp không thuộc tổng4939 và annotation tạm đã khôi phục.
- Native fixtures đã đồng bộ hook authorization/lock, migration inventory hiện hành và schema GLK đã nghỉ. Không đổi payload SQL hoặc hạ yêu cầu kết quả tài chính.

## File để AI web chọn test tiếp

- `be-classes.csv`: missed lines/branches theo class, sau K.
- `be-missed-methods.csv`: method, descriptor và dòng nguồn còn thiếu.
- `be-missed-branches.csv`: đường dẫn Java, dòng và counters nhánh; đối chiếu source thật trước khi chọn case.
- `phase-k-validated.json`, `native-phase-i2-full-validated.json`, `main-bytecode-match.json`: tóm tắt kiểm chứng.
- `acceptance-plan.json`:1 full H2 group và4 native groups với43 class đúng inventory đã chạy. Cập nhật `minTests` khi thêm test; không bớt class để làm xanh.
- `next-batch-drafts/*.java.txt`:4 bản nháp về FamilyBranch, SuccessionCouncil, ClanMembership và WebsitePublication. **Chưa compile/chưa chạy, không thuộc baseline4939.** Review kỹ fixture/contract, chuyển vào package test tương ứng nếu dùng; sửa lỗi bản nháp trước khi nhận PASS. Đây là tài liệu đầu vào, không phải test đã tích hợp.

Ưu tiên nhánh nghiệp vụ còn thiếu: GenealogyImportPlanning73, SuccessionServiceImpl53, BankHub44, MemberLifecycle44, FamilyBranch37, EventFinance36, GenealogyImportWriter36, FamilyRelationship35, Excel33, ClanService31, WebsiteService31, SuccessionAccess31. Những con số này là missed branches H2; phải đối chiếu native và source. Không chạy theo DTO equals/hashCode sinh tự động.

## Cách làm tiếp trên GitHub

1. Đọc `AGENTS.md`, toàn bộ `memory.md`, style guide và tài liệu liên quan. Xác nhận remote HEAD của đúng nhánh trước khi sửa; không bắt đầu từ main hoặc base44b5c34 cũ.
2. Chạy lại baseline phù hợp runtime hiện có. Local đã verify JDK21.0.10, Java release17, Maven3.9.9, JaCoCo0.8.15 và JVM UTC. Dùng test-only `JWT_SECRET`, `OTP_PEPPER` từ env; không ghi giá trị vào source/log bàn giao.
3. Mỗi đợt chọn các requirement/nhánh còn thiếu, viết expected result độc lập, dùng unit tests cho logic và integration/native cho DB/lock/race. Không viết trùng test cũ hoặc suy ra concurrency từ mock.
4. Chạy focused rồi full build; cập nhật `memory.md` bằng kết quả thật. Có thể dùng `mvn -B -ntp -Duser.timezone=UTC -DexcludedGroups=postgres-concurrency -Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true -Dvietlineage.coverage.check.skip=true clean install` khi đo baseline. Gắn nhãn baseline; không dùng skip flag cho nghiệm thu.
5. Commit/push từng đợt đã review trên đúng nhánh này theo yêu cầu mới của người dùng. Báo commit SHA, số test và coverage thật. Nếu thiếu JDK/Maven/PostgreSQL hoặc quyền ghi, ghi BLOCKED/NOT RUN; không khai PASS/90% và không tự chuyển lại workflow ZIP.
6. Khi đủ coverage, chạy `scripts/coverage-run.py init/group/finish` với `--mode acceptance`, một compile và mọi group bắt buộc. Dùng thư mục run mới ngoài checkout; trên Windows build/output phải cùng drive với source. Native có guard TEMP/root/role/port/data_directory riêng: provision DB disposable đúng guard, không bỏ guard cho cloud chạy được. Các nhóm chưa chạy phải ghi NOT RUN và giao AI local kiểm chứng.

Không hạ90% LINE/BRANCH, không đổi exclusions/mẫu số, skip test, nới assertion/timeout, giảm crypto hoặc thêm getter/equals tests để lấp số. Production chỉ sửa khi có bug tái hiện cùng regression. Giữ invariant trong transaction/lock; không sửa migration đã apply, không dùng DB vận hành, không force-push, merge hoặc deploy.

## Evidence cục bộ và kiểm chứng sau bàn giao

Raw logs/XML/JaCoCo còn ở `E:\SEP_490\target\be-completion-d0cc8f20f272437b8e082890a527a185` trên máy local; không mặc định AI web đọc được đường dẫn đó. Chỉ các bảng/JSON nêu trên được đưa vào Git. Không commit raw test logs có header/token tạm.

Đã clean-stop cả5 PG16 cluster test, xác minh `pg_ctl status` exit3, control state `shut down` và không còn `postmaster.pid`. Không đụng PostgreSQL vận hành. AI local sẽ pull đúng commit AI web báo, review diff, chạy hồi quy/native và trả findings trên cùng nhánh.
