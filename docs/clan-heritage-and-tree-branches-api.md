# Hồ sơ dòng họ và chi trên phả đồ — Backend

Ngày: 2026-12-09. Phạm vi: API nội bộ, chưa tích hợp frontend hoặc website khách.

FE tích hợp chi trên cây: xem [hướng dẫn API chi cho FE](family-branches-fe-api.md) để lấy DTO, payload/response mẫu, quy tắc ghép/thu gọn graph, phiên bản và API trưởng chi.

Nhập toàn cây/chi từ dòng họ khác: xem [API genealogy-imports](genealogy-imports-api.md). Việc nhập dùng luồng đồng ý riêng của hai chủ và trả chi đích để các API chi dưới đây tiếp tục hiển thị.

## Quyền và mô hình

- Tài khoản phải ACTIVE. Chủ dòng họ ghi; chủ hoặc membership ACTIVE đọc.
- CLAN_MANAGER không tự có quyền sửa hồ sơ nguồn gốc hoặc quản lý chi.
- Hồ sơ dòng họ độc lập với mô tả chung của Clan. Thủy tổ có thể thuộc bất kỳ cây nào của cùng clan.
- Chi thuộc một FamilyTree; người gốc và chi cha phải thuộc đúng cây đó. Một người chỉ neo một chi trong một cây, kể cả chi đã lưu trữ.
- Không thêm branch_id vào FamilyMember. Phạm vi mở rộng là phép chiếu quan hệ đã ACCEPTED, không phải kết luận tư cách thành viên chi hoặc cấp quyền.
- parentBranchId là phân cấp chi. Khi cập nhật chi, các gốc đã biết phải có đường cha/mẹ–con được xác nhận; thiếu gốc vẫn lưu được metadata. Phả đồ luôn lấy cạnh thật hiện tại, không tạo cạnh huyết thống từ phân cấp chi.
- Không tạo/xóa hồ sơ hay đổi quan hệ gia phả khi tạo, sửa hoặc lưu trữ chi. Không có nhập/tách cây khác, sinh sự kiện hoặc nhắc lịch trong API chi. Chức danh và kế nhiệm trưởng chi nằm trong [API chuyển giao quyền](clan-succession-api.md).

## Hồ sơ dòng họ

`GET /api/v1/clans/{clanId}/heritage-profile`

Trả clanId, version, configured, originHistory, ancestralHomeland, founderMemberId, founderName, founderNote, ancestralAnniversary, sourceNote, ancestralTemples và ancestralTombs. Hai danh sách địa điểm dùng LocationResponse hiện có.

Clan mới được tạo một hồ sơ trống cùng giao dịch. Migration tạo hồ sơ trống cho clan cũ, không diễn giải nội dung description. Trường hợp dữ liệu test/legacy chưa có row, GET trả bản trống version=0/configured=false và không ghi DB.

`PATCH /api/v1/clans/{clanId}/heritage-profile`

```json
{
  "expectedVersion": 0,
  "originHistory": "Nguồn gốc và lịch sử hình thành",
  "ancestralHomeland": "Địa danh bản quán, có thể là địa danh lịch sử",
  "founderMemberId": 120,
  "founderNote": "Ghi chú về thủy tổ hoặc việc chưa xác định được thủy tổ",
  "sourceNote": "Nguồn tư liệu do người cập nhật cung cấp",
  "ancestralAnniversary": {
    "calendar": "LUNAR",
    "precision": "DAY",
    "qualifier": "EXACT",
    "month": 3,
    "day": 10,
    "leapMonth": false
  },
  "templeLocationIds": [51],
  "tombLocationIds": [52, 53]
}
```

- Không gửi trường: giữ nguyên. Gửi null: xóa giá trị; với danh sách, null hoặc [] bỏ các liên kết của loại đó.
- expectedVersion bắt buộc, là số nguyên không âm. Lần cập nhật thành công tăng version; bản cũ trả 409.
- originHistory tối đa 20.000 ký tự; ancestralHomeland 500; founderNote/sourceNote 2.000. Chuỗi được strip; chuỗi rỗng thành null.
- Mỗi danh sách địa điểm tối đa 50 ID, không trùng trong cùng loại. Loại liên kết nhà thờ/mộ tổ là lựa chọn rõ của owner, không tự suy từ CEMETERY hoặc OTHER.
- Ngày dùng cấu trúc GenealogyDate hiện có, giữ lịch/độ chính xác/nguồn và cho phép thiếu năm. Đây là ngày giỗ dòng họ, không tự cập nhật ngày mất của thủy tổ và không tạo Event.
- Tham chiếu khác clan, hồ sơ đã archive/merged/đang xóa định danh hoặc đã xóa định danh không được gán mới.
- Khi đọc, founder bị hạn chế sẽ không lộ ID/tên cho người không có quyền; hồ sơ đã archive/merged/xử lý riêng tư không trả ID/tên kể cả cho owner. Địa điểm PRIVATE chỉ owner thấy. Không sao chép tên/địa chỉ nguồn vào hồ sơ dòng họ.
- founderNote, sourceNote và văn bản nguồn gốc là nội dung người dùng nhập riêng; việc ẩn tham chiếu không đồng nghĩa tự xóa toàn bộ văn bản đã nhập.

## Quản lý chi

Base: `/api/v1/family-trees/{treeId}`.

| Method và đường dẫn | Hành vi |
|---|---|
| POST /branches | Tạo chi, HTTP 201 |
| GET /branches | Danh sách có phân trang |
| GET /branches/{branchId} | Chi tiết |
| PATCH /branches/{branchId} | Cập nhật theo version, gồm lưu trữ/khôi phục |

Tạo chi:

```json
{"name":"Chi cả","description":"Ghi chú","rootMemberId":120,"parentBranchId":null}
```

rootMemberId/parentBranchId có thể bỏ trống. Không nhận status, treeId, clanId hoặc ownerId từ body tạo.

Cập nhật:

```json
{"expectedVersion":0,"name":"Chi cả","rootMemberId":120,"parentBranchId":14,"status":"ACTIVE"}
```

PATCH giữ trường không gửi; null bỏ root/parent/description. name không được null/rỗng, tối đa 255 ký tự; description tối đa 2.000. Status chỉ ACTIVE hoặc ARCHIVED.

Response: id, treeId, version, name, description, rootMemberId, parentBranchId, status, headUserId, leadershipVersion. Không cung cấp xóa cứng. Không lưu trữ chi khi còn chi con ACTIVE; không khôi phục chi con dưới chi cha ARCHIVED. Không cho vòng lặp/self-parent hoặc gốc trùng.

Danh sách nhận status, parentBranchId, page (>=0), size (1..100, mặc định 20); sort theo ID. Kiểm visibility trước phân trang và totalElements. Tham chiếu cha không được đọc sẽ không lộ qua response hoặc bộ lọc. Một cây tối đa 1.000 bản ghi chi ở bản đầu.

## Thu gọn và mở rộng trên phả đồ

```http
GET /api/v1/family-trees/7/branch-graph?focusMemberId=100&depth=3
GET /api/v1/family-trees/7/branches/14/graph?depth=2
```

Response:

```json
{
  "branchId": 14,
  "branchVersion": 0,
  "graph": {
    "treeId": 7,
    "version": 25,
    "focusMemberId": 120,
    "direction": "DESCENDANTS",
    "depth": 2,
    "nodes": [],
    "edges": [],
    "limitReached": false,
    "hasMore": true,
    "completeness": "SCOPE_COMPLETE"
  },
  "branches": [
    {"branchId":14,"version":0,"name":"Chi cả","rootMemberId":120,"parentBranchId":null,"collapsed":false,"expandable":false},
    {"branchId":15,"version":0,"name":"Nhánh thứ","rootMemberId":130,"parentBranchId":14,"collapsed":true,"expandable":true}
  ]
}
```

Ví dụ minh họa shape, không phải dữ liệu thật. graph dùng DTO node/edge của API graph hiện có.

- Tổng quan dừng ở gốc các chi ACTIVE, giữ người gốc và trả marker để mở chi. Nếu không có focusMemberId, bắt đầu từ các gốc của graph được phép xem, có thể là một rừng cây.
- Mở chi bắt đầu tại rootMemberId, mở hậu duệ của gốc đó và dừng tại gốc chi con/chi khác gặp trên đường. Bấm chi con gọi endpoint mở chi con.
- Phối ngẫu trực tiếp là ngữ cảnh bổ sung của những người trong tuyến đã chọn; không duyệt tiếp lên cha mẹ hoặc sang gia đình của phối ngẫu.
- Chi chưa có gốc không xuất hiện trong markers và chưa mở được. Archive chi bỏ điểm thu gọn, không archive người hoặc giấu hậu duệ.
- Chỉ dùng node/cạnh được phép đọc, cạnh ACCEPTED và cùng cây. Hồ sơ đã lưu trữ thông thường hiện thành nút nối có `archived=true`, tên cố định “Hồ sơ đã lưu trữ”, các dữ kiện riêng `null`; hậu duệ vẫn nối theo cạnh thật. Hồ sơ merged/đang xóa/đã xóa định danh không làm cầu nối; `RESTRICTED` vẫn theo quyền. Gốc chi lưu trữ chỉ hiện marker cho chủ; thành viên tiếp tục qua nút nối.
- depth 0..20; maxNodes 1..1000 (mặc định 500), maxEdges 1..4000 (mặc định 1000). Tổng quan depth mặc định 3; mở chi mặc định 2. Các tham số ngoài allowlist bị từ chối.
- hasMore bao gồm giới hạn độ sâu, các chi đang thu gọn hoặc chạm giới hạn. limitReached báo giới hạn tài nguyên; không coi kết quả đó là toàn bộ cây.
- Kiểm phân cấp khi ghi chi vẫn dùng snapshot giới hạn 10.000 người, 40.000 cạnh và 10.000 assertion thứ bậc; từ chối nếu nguồn bị cắt. Từ 10/12, luồng **xem** branch-graph/graph chi đọc theo phạm vi và ngân sách từng request, không tải snapshot toàn cây.
- Có thể đổi điểm xem bằng branch-graph?focusMemberId=...; endpoint này vẫn áp dụng điểm thu gọn chi. Tải tiếp trực tiếp dùng GET /branch-graph/members/{memberId}/expand với kind CHILDREN/PARTNERS, expectedVersion và cursor afterRelationshipId. Response bổ sung continuations, expansion và nextRootAfterId; hợp đồng chi tiết ở [tài liệu FE mục 5](family-branches-fe-api.md#5-canvas-tổng-quan-và-mở-rộng).
- FE sau này nối theo ID ổn định, không nhân bản người/cạnh. So sánh graph.version với tổng quan đang hiển thị; khác version thì tải lại tổng quan trước khi ghép. Thay đổi chi cũng tăng version của cây. Trạng thái mở/đóng là trạng thái xem, không ghi vào branch.
- API graph cũ không đổi contract hoặc tự thu gọn. Chưa mở các API mới cho khách website hay liên clan.

## Lỗi và tương tác lifecycle

- 400: payload/tham số sai; 401: chưa xác thực; 403: không có quyền ghi; 404: scope/tham chiếu không được đọc.
- 409 VERSION_CONFLICT: tải lại trước khi sửa.
- 409 BRANCH_CYCLE, BRANCH_ROOT_ALREADY_USED, BRANCH_ROOT_NOT_DESCENDANT, BRANCH_PARENT_ARCHIVED: sửa cấu trúc chi theo dữ kiện hiện có.
- 409 BRANCH_NOT_EXPANDABLE: chi đã lưu trữ hoặc chưa có điểm neo.
- 409 BRANCH_LIMIT_REACHED/BRANCH_GRAPH_LIMIT_REACHED: thao tác vượt giới hạn bản đầu.
- Merge-preview/merge trả conflict BRANCH_ROOT_IN_USE nếu một đầu đang neo chi. Owner phải đổi/bỏ điểm neo trước. HERITAGE_FOUNDER_IN_USE chặn nguồn đang được tham chiếu là thủy tổ; sửa tham chiếu trước khi gộp.
- Không cho xóa Location đang được hồ sơ dòng họ tham chiếu; LOCATION_IN_USE/409. FK bảo vệ cả race; không cascade xóa địa điểm.
- FK giữ chi khi xóa cây; DELETE cây đang có chi trả TREE_IN_USE/409.
- Audit chỉ ghi ID/version/action, không ghi tên, nguồn tư liệu hoặc địa chỉ riêng vào metadata/log.

## Migration và xác minh

Migration tiến: canonical/committee/local-donation V43 (heritage), V44 (branches); fresh V39/V40; local-donation-fresh V40/V41. Cập nhật guard/profile tương ứng. Không sửa V1, migration đã có hoặc file .env. Khi rollout cần kiểm tra SPRING_FLYWAY_TARGET đang ghim và đúng lịch sử DB; không đổi location/repair để chuyển lịch sử.

Bổ sung kế nhiệm ngày 09/12/2026 thêm `headUserId` và `leadershipVersion` vào response chi; chức danh không cấp quyền hệ thống. Các migration của chức danh là legacy V45, fresh V41, local-fresh V42. Từ 11/12/2026, chủ có thể bật quyền quản lý riêng cho trưởng chi qua `PUT /api/v1/family-trees/{treeId}/branches/{branchId}/management`. Migration quản lý chi là legacy V48, fresh V44, local-fresh V45. Xem [hợp đồng kế nhiệm](clan-succession-api.md) để chọn migration và API bổ nhiệm/chuyển chức danh.

Kiểm thử migration native opt-in: ClanHeritageBranchMigrationPostgresTest với -Dheritage.pg.enabled=true. Chỉ dùng cụm test PostgreSQL16 loopback 15479/user heritage_test, tự tạo/xóa DB có tên UUID riêng; không nhắm DB vận hành.

Kết quả thực chạy và giới hạn nghiệm thu được ghi tại memory.md; kết quả H2 không thay PostgreSQL native.

Xác minh sau pull origin/main 0d7d742 ngày 09/12/2026: H2 focused clean install 265/265 PASS, gồm đầy đủ hai test migration từng lỗi. Hai test được sửa theo số version hiện hành và khác biệt EOF whitespace giữa các lịch sử; không sửa SQL cũ hoặc loại test. PostgreSQL16.15 TEMP: clean install 29/29 PASS (5 migration lineage, 24 API), Hibernate validate và fresh guard đọc history thật. Container test đã dừng/tự xóa. Không tuyên bố full suite PASS; chưa sửa FE, áp DB vận hành hoặc commit/push. Logs target/migration-sync-check.log và target/migration-sync-pg16.log.
