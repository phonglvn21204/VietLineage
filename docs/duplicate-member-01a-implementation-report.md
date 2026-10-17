# DUP-01A: Phát hiện hồ sơ thành viên có khả năng trùng

## Phạm vi đã triển khai

API chỉ đọc, theo một hồ sơ nguồn trong một cây gia phả. Trả danh sách ứng viên,
lý do so khớp và cảnh báo để owner kiểm tra. Không tự gộp, sửa hồ sơ, tạo dữ liệu
`DuplicateSuggestion`, audit hoặc gọi provider bên ngoài. Không đổi schema/migration.

Đây là MVP so khớp tên chính xác sau chuẩn hóa có dữ kiện hỗ trợ, không phải mô
hình xác suất, thuật toán collective entity resolution hay bộ dò mọi lỗi chính tả.

## API

`GET /api/v1/family-trees/{treeId}/members/{memberId}/duplicate-candidates?limit=20`

- JWT của tài khoản ACTIVE và owner được lưu trong clan là bắt buộc. Thành viên
  thông thường không được sử dụng API này, tương tự quyền merge-preview/merge.
- `limit`: 1–50, mặc định 20. Không nhận tham số mở rộng scope, role hay archive.
- Response `data`: `treeId`, `treeVersion`, `sourceMemberId`, `sourceVersion`,
  `detectionMethod=EXACT_NORMALIZED_NAME_CONTEXT_V1`, `totalCandidates`, `limit`,
  `hasMore`, `candidates`.
- Mỗi ứng viên: `memberId`, `version`, `fullName`, `rankingScore`, `signals`,
  `warnings`. Không trả tài khoản, email, điện thoại, tiểu sử, chứng từ hay source note.
- Thứ tự: `rankingScore DESC, memberId ASC`. Xếp hạng toàn bộ ứng viên trước khi
  lấy top `limit`; `hasMore` không phải cursor/phân trang bền vững giữa các lần sửa.
- 401: thiếu/sai JWT hoặc tài khoản không ACTIVE; 403: member không có quyền owner;
  404: cây ngoài quyền hoặc hồ sơ nguồn không thuộc scope hợp lệ; 400: tham số sai.
- `Cache-Control: no-store` kế thừa header bảo vệ gia phả hiện có.

## Quy tắc so khớp V1

1. Chuẩn hóa bằng `VietnameseNameNormalizer.search`: Unicode, dấu, đ/Đ, chữ hoa
   và khoảng trắng. Không đổi tên hiển thị, không so từng họ/từ riêng lẻ.
2. Ít nhất một tên đầy đủ sau chuẩn hóa phải trùng: tên chính hoặc một alias của
   mỗi hồ sơ. Tên trùng đơn độc, cùng họ, cùng giới tính hoặc quê quán không đủ.
3. Phải có ít nhất một dữ kiện hỗ trợ trong bảng dưới.
4. Đưa ra cảnh báo mâu thuẫn; không tự quyết định dữ kiện nào đúng.

| Signal | Điểm ưu tiên |
|---|---:|
| Tên chính trùng sau chuẩn hóa | 40 |
| Alias trùng (khi tên chính không trùng) | 30 |
| Ngày sinh dương lịch chính xác trùng | +40 |
| Cùng năm sinh ghi nhận chính xác, khoảng ngày không tách rời | +15 |
| Ngày mất dương lịch chính xác trùng | +30 |
| Cùng hồ sơ cha/mẹ, cùng parentage kind và parent role | +25 |
| Cùng hồ sơ người phối ngẫu/partner | +20 |
| Khoảng ngày sinh/mất không giao nhau | -20 mỗi loại |
| Giới tính đã biết khác nhau | -10 |

Điểm chặn trong 0–100 chỉ để sắp thứ tự rà soát, **không phải phần trăm chắc chắn**.
Các trọng số là heuristic kỹ thuật của MVP, chưa hiệu chỉnh/đo precision-recall
trên bộ dữ liệu được gán nhãn; không tuyên bố độ chính xác nghiệp vụ đã được nghiệm thu.
Cùng năm có cảnh báo `PARTIAL_BIRTH_DATE_ONLY`, không biến thành cùng ngày sinh.
Ngày âm, xấp xỉ, trước/sau, range hoặc thiếu thành phần không trở thành ngày/năm
dương lịch trùng chắc chắn. Ngày có cấu trúc được ưu tiên hơn cột legacy; không
lùi về ngày legacy để tạo điểm khi ngày có cấu trúc không so sánh được.

Chỉ dùng quan hệ ACCEPTED. Cha/mẹ BIOLOGICAL, ADOPTIVE và LEGAL không bị đánh
đồng. SPOUSE/PARTNER được xét hai chiều, kể cả quan hệ lịch sử đã được chấp nhận;
không khẳng định còn hôn nhân tại hiện tại. Không suy huyết thống từ cùng họ/hôn
nhân. Cùng cha/mẹ có thể là anh chị em hoặc sinh đôi: luôn cảnh báo
`SHARED_FAMILY_IS_NOT_IDENTITY`. Có quan hệ trực tiếp giữa hai ứng viên cũng có
cảnh báo; merge validator hiện có vẫn quyết định hồ sơ có được gộp hay không.
Mọi ứng viên đều có `MANUAL_REVIEW_REQUIRED`.

## ACL, riêng tư và giới hạn

- Cùng `family_tree_id`; không dò cây khác kể cả cùng clan/owner.
- Loại archive, mergedInto, unknownName, erasurePending và directIdentifiersRemoved
  trước truy vấn nội dung/count; cũng loại alias và cạnh có đầu mút không hợp lệ.
- Owner có quyền xem dữ liệu RESTRICTED trong cây theo ACL hiện hành. Không có
  chế độ member, guest, admin giả hoặc quyền mới cho caller.
- Một transaction read-only REPEATABLE_READ cho toàn bộ snapshot. Kết quả là
  gợi ý tại snapshot đó, không cấp quyền merge và không bảo đảm snapshot tồn tại
  mãi sau một thay đổi privacy/quyền vừa commit.
- Trần đầu vào: 10.000 hồ sơ hợp lệ, 20.000 alias, 40.000 cạnh ACCEPTED hợp lệ.
  Nếu vượt bất kỳ trần nào, trả 409 `DUPLICATE_SCAN_LIMIT_REACHED`, không trả kết
  quả quét một phần rồi tuyên bố không có trùng. `totalCandidates` chỉ là số ứng
  viên của quy tắc V1 trong scope, không phải số hồ sơ thực sự trùng.

## Luồng sử dụng và giới hạn còn lại

Owner xem gợi ý, kiểm chứng chứng cứ rồi gọi merge-preview hiện có với hai ID.
Chỉ khi chấp nhận preview mới gửi merge explicit với version mới của tree/source/
target. Luồng merge hiện hữu vẫn revalidate graph, quyền và trạng thái; API mới
không bỏ qua hoặc thay thế bất kỳ kiểm tra đó.

Chưa có fuzzy/typo matching, so khác cây, scan mọi cặp toàn hệ thống, background
job, lưu quyết định từ chối/xác nhận hay hàng đợi review bền vững. Bảng scaffold
`duplicate_suggestions` không được sử dụng làm workflow trong MVP này. Vì vậy một
gợi ý đã xem vẫn có thể xuất hiện lại. FE chưa được triển khai. Không diễn giải
không có ứng viên là bằng chứng hồ sơ duy nhất.

## Kiểm thử

Kết quả thực chạy ngày 16/10/2026; dữ liệu tổng hợp, storage xử lý privacy được
mock. Không dùng DB hiện tại, restart IntelliJ hay gọi provider thật.

| Lượt cuối trên source bàn giao | Tests | Suites | Fail/Error/Skip | BUILD |
|---|---:|---:|---|---|
| H2 focused | 49 | 3 | 0/0/0 | SUCCESS |
| PostgreSQL 16.15 focused, profile postgres/legacy | 49 | 3 | 0/0/0 | SUCCESS |
| H2 fast `mvn clean install`, UTC, halt-on-DDL-error | 1927 | 140 | 0/0/0 | SUCCESS |

Ba suite mới: `MemberDuplicateMatcherTest` 21, `MemberDuplicateServiceImplTest` 4,
`MemberDuplicateIntegrationTest` 24. Vì vậy 49 focused bao gồm 25 unit và 24 API
MockMvc, không phải 49 ca đều chạy SQL. API tests dùng DB thật theo profile.

Coverage: chuẩn hóa tên/alias, thiếu dữ kiện, khác họ tên, ngày chính xác/năm/
xấp xỉ/range/âm lịch/legacy không hợp lệ, cảnh báo mâu thuẫn, parentage kind/role,
quan hệ ACCEPTED/DISPUTED, partnership hai chiều, xếp hạng toàn cục trước limit,
ACL/ACTIVE/khác cây/RESTRICTED, archive/merge/hold/erasure/unknown name, read-only,
merge và privacy flow thật, giới hạn quét và tham số sai.

Riêng bulk budget case tạo 10.000 hồ sơ bằng JDBC trên DB test, cùng hồ sơ nguồn
thành 10.001, assert API trả đúng 409/errorCode và không có data thành công. Case
này dùng test transaction REPEATABLE_READ rồi rollback toàn fixture; MockMvc
tham gia transaction đó. Nó chứng minh truy vấn DB/count/trần quét, không chứng
minh commit visibility hoặc concurrency. Các API case còn lại không có outer
test transaction; state sau merge/privacy được đọc lại từ repository.

PostgreSQL dùng binary 16.15 đã có, `initdb`/`pg_ctl` tạo cụm mới trên loopback
15442, role trust chỉ trong cụm giả do runner sở hữu; Flyway/validate theo profile
postgres. Dùng diagnostic-only của runner hiện có với ba focused suite, không
sửa runner. Cả hai cụm chẩn đoán đã dừng; không kết nối DB 15433/5432.

Full H2 cố ý loại 22 file native-tagged `postgres-concurrency`, như baseline;
không báo là H2 unfiltered hoặc full PostgreSQL/race PASS. 140 XML xác nhận UTC
và halt-DDL, XML/log khớp, không DDL error. 840 POM/src inputs của build/native
snapshot giữ nguyên đến sau build; JAR có controller mới, không có test helper.
Cả 19 SQL có sẵn giữ nguyên raw hash.

NOT TESTED trong task này: full PostgreSQL regression, fresh-lineage rerun,
standalone curl của endpoint mới, native timezone Asia, load/so khớp fuzzy/
precision-recall và race snapshot-với-privacy chuyên biệt.

## Chẩn đoán và rủi ro chưa xử lý

Lượt đầu 46 focused PASS, sau đó mở rộng H2 99/8 suites PASS trên bản fixture
chưa cô lập bulk. Lượt PostgreSQL mở rộng cùng root đã hoàn tất 20 case trong
hai suite, rồi bị chậm ở `MemberPrivacyServiceImpl.scrub()` dòng 329: đọc
`SiblingOrderAssertionRepository.findAll` với entity graph parent/older/younger.
Quan sát runtime trên đúng cụm giả: 10.062 member, 0 sibling-order; truy vấn đang
active/CPU quá 100 giây, không thấy lock wait. Thread dump của đúng Surefire JVM
xác nhận stack ở scrub; không phải truy vấn detector mới. Full SQL được lưu
trong private PostgreSQL log. Chưa EXPLAIN/đo kế hoạch để xác minh nguyên nhân
thực thi chậm; không khẳng định do JIT, PostgreSQL bug hay sai DB.

Đã chủ động dừng riêng Surefire JVM của lượt đó sau khi xác nhận process ancestry;
runner kết thúc BUILD FAILURE/exit 1 và tự dừng cụm do nó sở hữu. **Không tính lượt
native này là 99 PASS**, không xóa log hoặc sửa logic privacy/repository cũ.

Chỉ sửa fixture bulk mới sang rollback riêng để không để lại 10.000 profile giả
cho các ca tích hợp khác. Lượt focused cuối 49/49 H2 và native, rồi full H2
1927/1927 là các lượt xanh sau thay đổi này. Đây là sửa cách cô lập test, **không
phải bản sửa hay nghiệm thu hiệu năng privacy trên dữ liệu lớn**. Rủi ro truy vấn
scrub ở quy mô đó còn mở và cần task đo/EXPLAIN riêng trước khi khẳng định SLA.

## File Và Bằng Chứng

- Main mới: `MemberDuplicateController`, `MemberDuplicateService`,
  `MemberDuplicateServiceImpl`, `MemberDuplicateMatcher`, hai response DTO và
  hai enum signal/warning, tất cả thuộc `module.familytree`.
- Main có sẵn sửa duy nhất: `MemberNameRepository` bổ sung
  `JpaSpecificationExecutor`; không đổi entity, writer merge/privacy hoặc ACL cũ.
- Ba test class mới nêu trên; báo cáo này và memory cập nhật. Không POM/config/
  migration/ERD/Report/Donation/Event/research change trong phần việc này.
- Evidence private/ignored: `E:/SEP_490/target/duplicate01a-d453815c85ae4b3e9992d9aa5b8b3b8b`
  (focused đầu), `E:/SEP_490/target/vietlineage-donation01f-duplicate01a-legacy-20261016`
  (lượt native bị dừng, giữ log),
  `E:/SEP_490/target/vietlineage-donation01f-duplicate01a-legacy2-20261016`
  (focused cuối) và
  `E:/SEP_490/target/duplicate01a-h2-final-7720f77dadbf402bb411bbf4f9bbb1e3`
  (clean install cuối, XML/summary/JAR). Không coi target là kho lưu bền vững.
- Branch `feat/clan-member-onboarding`, HEAD `7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`
  giữ nguyên; chưa stage/commit/push, `research/` vẫn untracked.

## Cập Nhật Nối Tiếp: GEN-PRIV-PERF-01 (16/10/2026)

Chẩn đoán privacy phía trên là lịch sử tại thời điểm bàn giao DUP-01A, không phải
kết luận hiện tại sau task kế tiếp. GEN-PRIV-PERF-01 đã tái hiện timeout SQL cũ
trên PostgreSQL 16.15 khi bảng chưa có thống kê, với 10.062 member đã commit và
0 sibling-order; bỏ ba join dư riêng cho reader scrub, không đổi reader graph,
quyền, transaction hoặc schema. Native focused legacy 101/101 và fresh 7/7 PASS;
process thực đo 91 ms/115 ms trên hai lượt xanh, không phải SLA hay curl E2E.
Xem [báo cáo GEN-PRIV-PERF-01](genealogy-privacy-perf-01-implementation-report.md)
để phân biệt phép đo SQL, flow thực, lượt cleanup đỏ và các giới hạn còn lại.
Các số PASS/NOT TESTED trong phần DUP-01A phía trên vẫn là kết quả lịch sử của
chính task đó; không thay bằng số của task mới hoặc xóa bằng chứng đỏ.
