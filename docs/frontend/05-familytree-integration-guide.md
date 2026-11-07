# Familytree — Hướng dẫn tích hợp Frontend

> Đối chiếu source ngày 2026-10-20, trên working tree hiện tại.
> Phạm vi: **51 endpoint của module familytree**. Ví dụ dùng ID giả lập, phải thay bằng ID lấy từ API.
> Đây là tài liệu contract từ code; không phải kết quả kiểm thử trình duyệt, S3 thật hoặc môi trường triển khai.

## 1. Cách đọc và phạm vi

Đọc tài liệu này trước để nối màn hình và xử lý trạng thái. Tra bảng field, kiểu dữ liệu, giới hạn và response theo từng endpoint trong:

| Tài liệu chi tiết | Nội dung | Endpoint |
|---|---|---:|
| [Cây, thành viên, tìm kiếm, graph, kinship](05-familytree-trees-members.md) | CRUD hồ sơ, ngày gia phả, settings, graph, tìm kiếm, archive/restore | 16 |
| [Quan hệ, thứ tự anh em, liên kết tài khoản](05-familytree-relationships.md) | Quan hệ cha–con/vợ–chồng; xác nhận liên kết tài khoản | 12 |
| [Proposal, privacy và audit](05-familytree-privacy-proposals.md) | Đề xuất, duyệt, yêu cầu gỡ định danh, lịch sử | 9 |
| [Phát hiện trùng, review và merge](05-familytree-duplicates-merge.md) | Hai quy trình riêng: đánh giá trùng và gộp hồ sơ | 7 |
| [Nguồn chứng cứ và file](05-familytree-evidence.md) | Metadata chứng cứ, upload/verify/download | 7 |

**Life Events thuộc module `event`**, xem [09-event.md](09-event.md). Không có route `/family-trees/{id}/life-events` hoặc `/timeline` trong familytree. Ngày sinh, ngày mất và ngày giỗ được lưu trên hồ sơ; tạo sự kiện/lịch kỷ niệm là luồng khác.

## 2. Kết nối, JWT và response

- Base URL dev thông thường: `http://localhost:8080`; prefix `/api/v1`. Dùng biến cấu hình FE cho URL triển khai.
- Tất cả 51 endpoint cần `Authorization: Bearer <accessToken>`. Token truy cập website công khai không thay thế token tài khoản cho familytree.
- Request có body dùng `Content-Type: application/json`.
- Không gửi JWT của backend khi PUT file hoặc mở URL S3 có chữ ký.
- `WebConfig` hiện cho phép origin dạng `*`, các method GET/POST/PUT/PATCH/DELETE/OPTIONS, mọi header; không dùng credentials cookie. Cần kiểm tra preflight thực tế qua proxy/Spring Security trên môi trường FE; nếu dùng Vite proxy thì proxy `/api` tới backend.
- Ngày dạng `yyyy-MM-dd` là ngày lịch, giữ nguyên chuỗi; không chuyển qua UTC bằng `new Date(...).toISOString()` rồi cắt ngày.
- `Instant` thường có hậu tố `Z`; `LocalDateTime` không mang offset. Cần thống nhất timezone hiển thị với cấu hình môi trường; không tự gắn `Z` vào mọi timestamp.

Response thành công:

```json
{
  "status": 200,
  "message": "Success",
  "data": {},
  "timestamp": "2026-10-20T10:00:00"
}
```

Lỗi nghiệp vụ:

```json
{
  "status": 409,
  "message": "Profile has changed",
  "errorCode": "VERSION_CONFLICT",
  "timestamp": "2026-10-20T10:00:00"
}
```

Lỗi Bean Validation có thể có `data` là map field → message và không có `errorCode`. Lỗi query/JSON cũng có thể không có `errorCode`. `ApiResponse` bỏ các thuộc tính null ở lớp wrapper; không được bắt buộc mọi response luôn có `data` và `errorCode`.

| Trường hợp | FE xử lý |
|---|---|
| HTTP 200/201 | Đọc `body.data` |
| POST tạo cây | HTTP **201**, nhưng `body.status` hiện là **200**; dựa vào HTTP status |
| POST duplicate review | HTTP 201 khi tạo bản review, 200 khi cập nhật |
| HTTP 204 | Thành công, không gọi `response.json()` |
| HTTP 400 | Hiện lỗi nhập liệu; có map field thì gắn lỗi vào form |
| HTTP 401 | Chuyển qua luồng refresh/login hiện có |
| HTTP 403 | Không có quyền thực hiện |
| HTTP 404 | Không tồn tại **hoặc không được phép xem**; không suy ra hồ sơ đã bị xóa |
| HTTP 409 | Xử lý theo `errorCode`; không tự gửi lại thao tác ghi |
| HTTP 500/503 | Giữ bản nháp form, báo lỗi; với thao tác có thể đã đổi trạng thái, GET lại trước khi thử tiếp |

Phân trang thường dùng:

```ts
interface PageResponse<T> {
  content: T[];
  pageNumber: number; // bắt đầu từ 0
  pageSize: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}
```

Mặc định `page=0&size=20`, đa số tối đa 100; duplicate review list tối đa **50**. Suggestions trả mảng, graph và kinship không phân trang. Search có kiểu trang riêng ở mục 7.

## 3. Quyền và cách bật/tắt chức năng

Owner là người sở hữu lưu tại `clan.owner_id`, **không phải** một giá trị `ClanRoleType`. Các role hiện có là `CLAN_ADMINISTRATOR`, `CLAN_MANAGER`, `CLAN_MEMBER`; không role nào tự cấp quyền sửa gia phả.

Trong bảng, X nghĩa là có quyền khi đáp ứng phạm vi dữ liệu và trạng thái tài khoản/membership. “Outsider” là người không thuộc clan, không phải Owner.

| Screen / Activity | No JWT / outsider | Clan Admin | Clan Manager | Clan Member | Owner |
|---|:---:|:---:|:---:|:---:|:---:|
| Tree Workspace — đọc cây trong clan | — | X | X | X | X |
| Đọc hồ sơ/quan hệ `MEMBERS_ONLY` được phép xem | — | X | X | X | X |
| Đọc hồ sơ/quan hệ `RESTRICTED` | — | — | — | — | X |
| Tạo cây, thêm/sửa hồ sơ, thêm/sửa quan hệ | — | — | — | — | X |
| Archive / restore / xóa đủ điều kiện | — | — | — | — | X |
| Search / suggestions / graph / kinship | — | X | X | X | X |
| Gửi proposal được hỗ trợ | — | X | X | X | X |
| Đọc proposal | — | Của mình* | Của mình* | Của mình* | X |
| Approve / reject / request changes | — | — | — | — | X |
| Ghi sibling order / metadata chứng cứ | — | — | — | — | X |
| Đọc chứng cứ được phép xem | — | X | X | X | X |
| Duplicate candidates / review / merge / recovery | — | — | — | — | X |
| Đọc audit metadata | — | — | — | — | X |

`*` Người gửi vẫn phải đọc được các hồ sơ/quan hệ mà proposal tham chiếu. Các chức năng account link và privacy có ngoại lệ quyền theo chủ thể, xem mục 11–12.

**Giới hạn hiện tại cần FE biết:**

1. `FamilyTreeResponse` không có `visibility`, `ownerId`, `isOwner` hay `permissions`. `ClanResponse` hiện cũng không có owner; `MembershipResponse` có role nhưng không có cờ owner. Không suy ra Owner từ `roleName` hoặc `CLAN_ADMINISTRATOR`. Màn hình có nút quản trị cần nguồn quyền do BE cung cấp/thống nhất; khi chưa có, dùng trạng thái quyền “chưa xác định” và không tự cấp quyền ghi.
2. Không có `RESTRICTED` ở cấp **toàn cây** trong model hiện tại. `RESTRICTED` áp dụng cho hồ sơ, quan hệ, tên khác, sibling order và evidence.
3. `familyTreeId` là phạm vi cây; `memberId` là hồ sơ gia phả; `userId` là tài khoản đăng nhập. Ba khái niệm này không thay thế cho nhau. Một hồ sơ gia phả có thể không có tài khoản.
4. `FamilyMemberResponse.userId` hiện không được mapper điền. Kiểm tra liên kết bằng API account-links, không dùng field này để kết luận có/không có link.
5. FE ẩn nút theo quyền để hỗ trợ người dùng; backend luôn là nơi kiểm tra cuối cùng.

## 4. Danh mục đầy đủ 51 endpoint

Mọi path dưới đây bắt đầu bằng `/api/v1`. `{treeId}`, `{id}`, `{memberId}` phải thay bằng ID thật.
“Đọc” nghĩa là đọc trong phạm vi được cấp, không phải đọc công khai.

| # | Method | Path | Mục đích / quyền chính |
|---:|---|---|---|
| 1 | POST | `/family-trees` | Tạo cây — Owner |
| 2 | GET | `/family-trees` | Cây theo `clanId` — đọc |
| 3 | GET | `/family-trees/{id}` | Chi tiết cây — đọc |
| 4 | PATCH | `/family-trees/{id}/settings` | Cấu hình danh xưng/ngày giỗ — Owner |
| 5 | DELETE | `/family-trees/{id}` | Xóa cây đủ điều kiện — Owner |
| 6 | POST | `/family-members` | Tạo hồ sơ — Owner |
| 7 | GET | `/family-members` | Danh sách theo `familyTreeId` — đọc |
| 8 | GET | `/family-members/{id}` | Chi tiết hồ sơ — đọc |
| 9 | PATCH | `/family-members/{id}` | Sửa hồ sơ — Owner |
| 10 | DELETE | `/family-members/{id}` | Xóa hồ sơ đủ điều kiện — Owner |
| 11 | GET | `/family-trees/{treeId}/members/search` | Tìm kiếm và filter |
| 12 | GET | `/family-trees/{treeId}/members/suggestions` | Gợi ý tên |
| 13 | GET | `/family-trees/{treeId}/graph` | Node/edge để vẽ |
| 14 | GET | `/family-trees/{treeId}/kinship` | Quan hệ và danh xưng |
| 15 | POST | `/family-trees/{treeId}/members/{id}/archive` | Archive hồ sơ — Owner |
| 16 | POST | `/family-trees/{treeId}/members/{id}/restore` | Restore hồ sơ — Owner |
| 17 | POST | `/family-trees/{treeId}/relationships` | Tạo quan hệ — Owner |
| 18 | PATCH | `/family-trees/{treeId}/relationships/{id}` | Sửa quan hệ — Owner |
| 19 | GET | `/family-trees/{treeId}/relationships/{id}` | Đọc quan hệ |
| 20 | GET | `/family-trees/{treeId}/relationships` | Danh sách quan hệ |
| 21 | POST | `/family-trees/{treeId}/sibling-orders` | Khai báo thứ tự — Owner |
| 22 | GET | `/family-trees/{treeId}/sibling-orders` | Danh sách thứ tự |
| 23 | DELETE | `/family-trees/{treeId}/sibling-orders/{id}` | Xóa khai báo — Owner |
| 24 | POST | `/family-trees/{treeId}/account-links` | Đề xuất link — Owner |
| 25 | GET | `/family-trees/{treeId}/account-links` | Link của user đích / tất cả với Owner |
| 26 | GET | `/family-trees/{treeId}/account-links/{id}` | Chi tiết link — user đích/Owner, có quyền đọc hồ sơ |
| 27 | POST | `/family-trees/{treeId}/account-links/{id}/confirm` | Chỉ tài khoản đích xác nhận |
| 28 | POST | `/family-trees/{treeId}/account-links/{id}/revoke` | Tài khoản đích hoặc Owner thu hồi |
| 29 | POST | `/family-trees/{treeId}/proposals` | Gửi đề xuất — người đọc được dữ liệu |
| 30 | GET | `/family-trees/{treeId}/proposals` | Đề xuất của mình / Owner xem tất cả |
| 31 | GET | `/family-trees/{treeId}/proposals/{id}` | Chi tiết đề xuất |
| 32 | POST | `/family-trees/{treeId}/proposals/{id}/review` | Owner duyệt |
| 33 | GET | `/family-trees/{treeId}/history` | Audit metadata — Owner |
| 34 | POST | `/family-trees/{treeId}/privacy-requests` | Owner hoặc người có self-link CONFIRMED |
| 35 | GET | `/family-trees/{treeId}/privacy-requests` | Người yêu cầu xem của mình / Owner |
| 36 | GET | `/family-trees/{treeId}/privacy-requests/{id}` | Chi tiết theo người yêu cầu/Owner |
| 37 | POST | `/family-trees/{treeId}/privacy-requests/{id}/process` | Xử lý gỡ định danh — Owner |
| 38 | GET | `/family-trees/{treeId}/members/{memberId}/duplicate-candidates` | Gợi ý trùng — Owner |
| 39 | GET | `/family-trees/{treeId}/duplicate-reviews/preview` | Xem trước đánh giá cặp trùng — Owner |
| 40 | POST | `/family-trees/{treeId}/duplicate-reviews` | Ghi quyết định đánh giá — Owner |
| 41 | GET | `/family-trees/{treeId}/duplicate-reviews` | Danh sách đánh giá — Owner |
| 42 | GET | `/family-trees/{treeId}/merge-preview` | Xem trước gộp — Owner |
| 43 | POST | `/family-trees/{treeId}/merge` | Thực hiện gộp — Owner |
| 44 | GET | `/family-trees/{treeId}/merge-records/{id}` | Snapshot để xử lý thủ công — Owner |
| 45 | POST | `/family-trees/{treeId}/evidence` | Tạo chứng cứ — Owner |
| 46 | PUT | `/family-trees/{treeId}/evidence/{id}` | Thay metadata chứng cứ — Owner |
| 47 | GET | `/family-trees/{treeId}/evidence/{id}` | Đọc chứng cứ |
| 48 | GET | `/family-trees/{treeId}/evidence` | Danh sách, có filter `memberId` |
| 49 | POST | `/family-trees/{treeId}/evidence/{id}/upload-url` | Xin URL PUT — Owner |
| 50 | POST | `/family-trees/{treeId}/evidence/{id}/verify-file` | Xác minh file — Owner |
| 51 | GET | `/family-trees/{treeId}/evidence/{id}/download-url` | Xin URL GET — người đọc được chứng cứ |

**Chưa có API:** sửa tên/description/avatar của cây sau tạo; archive/restore toàn cây; DELETE quan hệ; DELETE evidence; sửa/resubmit/cancel proposal thủ công; đọc review comment; tự động undo merge. Không dựng request tới các route suy đoán.

## 5. Luồng Tree Workspace và form thành viên

### 5.1 Mở workspace

1. Có `clanId` từ màn hình clan.
2. `GET /family-trees?clanId=10&page=0&size=20`.
3. Người dùng chọn cây; dùng `tree.id` làm `treeId`.
4. GET chi tiết cây để lấy settings, đồng thời GET graph và danh sách/search nếu màn hình cần.
5. Click node → `GET /family-members/{node.id}` để lấy profile đầy đủ và **member version**.
6. Đổi cây, đăng xuất hoặc đổi tài khoản → hủy request cũ và xóa cache thuộc phạm vi cũ.

Không dùng graph node làm form chỉnh sửa trực tiếp: node chỉ là dữ liệu vẽ sơ đồ, không có toàn bộ profile hoặc version của member.

### 5.2 Tạo cây và hồ sơ tối thiểu

`POST /family-trees`:

```json
{"clanId":10,"name":"Gia phả họ Nguyễn","description":"Chi trưởng"}
```

Lấy `data.id` của cây vừa tạo. `POST /family-members`:

```json
{
  "familyTreeId":100,
  "fullName":"Nguyễn Văn An",
  "gender":"MALE",
  "lifeStatus":"ALIVE",
  "visibility":"MEMBERS_ONLY",
  "birthDate":{"calendar":"SOLAR","precision":"YEAR","qualifier":"EXACT","year":1950}
}
```

Không gửi `userId` để gán tài khoản. `fullName` vẫn bắt buộc dù `unknownName=true`; FE cần cho nhập nhãn hồ sơ theo quy ước nhóm.

### 5.3 Sửa hồ sơ

GET chi tiết trước, giữ `version`. PATCH chỉ các field muốn đổi:

```json
{"expectedVersion":3,"biography":"Thông tin đã đối chiếu gia phả","hometown":null}
```

- Bỏ field = giữ giá trị cũ; `null` = yêu cầu xóa giá trị nếu field cho phép null.
- `names` là **thay toàn bộ** danh sách tên khác. Không gửi riêng một alias rồi mong backend append.
- Không copy nguyên response thành body: `id`, `version`, flags archive/privacy, `mergedIntoId`, field trạng thái tính toán không phải field chỉnh sửa.
- Với ngày legacy và structured, nên chọn structured cho FE mới. Khi PATCH chỉ một dạng, server loại dạng còn lại trước khi chuẩn hóa; nếu gửi cả hai thì phải khớp.
- `generationLevel` là dữ liệu hồ sơ nhập tay, không phải khoảng cách thế hệ tính từ `rootMemberId` trong search.

### 5.4 Ngày tháng và trạng thái sống

| Nhu cầu | Cách gửi |
|---|---|
| Biết ngày dương lịch đầy đủ | `SOLAR / DAY / EXACT`, year + month + day |
| Chỉ biết năm | `SOLAR / YEAR / EXACT`, chỉ year; không tự thêm 01/01 |
| Chỉ biết tháng/năm | `SOLAR / MONTH / EXACT`, year + month |
| Ngày âm lịch | `LUNAR`, giữ nguyên thông tin nguồn; không tự coi là ngày dương |
| Khoảng ngày | `SOLAR / UNKNOWN / RANGE`, có ít nhất một `rangeStart` hoặc `rangeEnd` |
| Không rõ lịch/ngày | `UNSPECIFIED / UNKNOWN / UNKNOWN`, có thể thêm `rawText` |
| Ngày giỗ hằng năm | `deathAnniversary`: `DAY / EXACT`, month + day, **không có year** |

Ví dụ ngày giỗ:

```json
{
  "calendar":"LUNAR",
  "precision":"DAY",
  "qualifier":"EXACT",
  "month":3,
  "day":15,
  "leapMonth":false,
  "rawText":"15 tháng 3 âm lịch"
}
```

`ALIVE` không đi kèm deathDate/deathAnniversary. Có deathDate và lifeStatus `UNKNOWN` thì server chuyển `DECEASED`. Backend chặn các mâu thuẫn ngày đã xác định; không tự bổ sung ngày tháng còn thiếu. Response `anniversarySchedulingStatus=NOT_SCHEDULED` không phản ánh đầy đủ lịch event đã tạo; dùng API event cho nghiệp vụ lên lịch.

### 5.5 Archive, restore và xóa

- Archive/restore dùng POST với `{"expectedVersion":3}` từ member.
- Archive giữ dữ liệu; list member thường không trả người đã archive. Owner dùng search/graph với `includeArchived=true` để tìm lại.
- Restore hồ sơ đã merge trả `MEMBER_MERGED`; gỡ định danh không phải archive có thể đảo ngược.
- DELETE member/tree trả 204 khi thành công; không có `expectedVersion` trên hai endpoint này.
- Member có alias, evidence, quan hệ, sự kiện, media hoặc tham chiếu DB khác có thể bị chặn `MEMBER_IN_USE`. Xóa cây có thành viên/proposal/history bị chặn `TREE_IN_USE`.

## 6. Quan hệ và thứ tự anh chị em

`POST /family-trees/100/relationships`:

```json
{
  "fromMemberId":490,
  "toMemberId":500,
  "relationshipType":"PARENT_CHILD",
  "parentageKind":"BIOLOGICAL",
  "parentRole":"FATHER",
  "visibility":"MEMBERS_ONLY",
  "sourceNote":"Đối chiếu gia phả bản năm 1990"
}
```

- `fromMemberId` là cha/mẹ, `toMemberId` là con. `parentRole` là vai trò của người ở đầu `from`.
- `parentageKind`: `BIOLOGICAL`, `ADOPTIVE`, `LEGAL`; `parentRole`: `FATHER`, `MOTHER`, `UNSPECIFIED`.
- `sourceNote` bắt buộc. `status` mặc định `ACCEPTED` khi Owner tạo trực tiếp.
- Form tạo mới dùng `PARENT_CHILD`, `SPOUSE`, `PARTNER`, `GUARDIAN`, `FOSTER_CARE`, `SIBLING_ASSERTION`, `ANCESTOR_ASSERTION`, `OTHER`.
- Các enum legacy `ADOPTIVE_PARENT`, `ADOPTIVE_CHILD`, `SIBLING`, `GRANDPARENT_GRANDCHILD` bị invariant từ chối; không đưa vào dropdown tạo mới.
- Tối đa một cha ruột `FATHER` và một mẹ ruột `MOTHER` ACCEPTED trên mỗi người con; không suy diễn thành giới hạn tổng cộng hai quan hệ cha–con.
- Quan hệ tự liên kết/cross-tree không hợp lệ. Vòng lặp tổ tiên, trùng quan hệ, xung đột cha/mẹ hoặc ngày sinh trả 409 với mã riêng.
- PATCH dùng `expectedVersion` của **quan hệ**, không phải cây hoặc member.
- Không có DELETE quan hệ. Owner có thể sửa `status` theo nghiệp vụ, nhưng `DISPUTED`/`REJECTED` không đồng nghĩa xóa.

Vợ/chồng:

```json
{
  "fromMemberId":500,
  "toMemberId":501,
  "relationshipType":"SPOUSE",
  "partnershipState":"ACTIVE",
  "validFrom":{"calendar":"SOLAR","precision":"YEAR","qualifier":"EXACT","year":1975},
  "sourceNote":"Giấy đăng ký kết hôn"
}
```

Backend có thể đảo thứ tự ID để chuẩn hóa quan hệ đối xứng. Không dựa vào thứ tự ID để suy ra “chồng/vợ”.
`episode` phân biệt các lần quan hệ; bỏ trống khi tạo partnership thì server sinh UUID. Khi retry sau lỗi mạng, kiểm tra lại dữ liệu trước, vì POST lần nữa có thể tạo episode mới.

Warnings `UNUSUAL_BIOLOGICAL_PARENT_AGE_REVIEW_SOURCE` và `PARTNERSHIP_PERIODS_MAY_OVERLAP` là cảnh báo cần xem nguồn, **không phải lỗi chặn**. Response list quan hệ đi qua mapper trực tiếp nên không bảo đảm có warnings giống GET detail/create/update.

Nếu ngày sinh chưa xác định thứ tự anh em, Owner POST `/sibling-orders`:

```json
{
  "parentId":490,
  "olderMemberId":500,
  "youngerMemberId":502,
  "sourceNote":"Bản gia phả ghi An là anh",
  "visibility":"MEMBERS_ONLY"
}
```

Hai người phải cùng là con của parent qua PARENT_CHILD ACCEPTED. Không giới hạn riêng cha/mẹ ruột ở API này. DELETE sibling order gửi `expectedVersion` trên **query**.

## 7. Search, graph và kinship cho màn hình

### 7.1 Search

```http
GET /api/v1/family-trees/100/members/search?q=Nguyen%20An&page=0&size=20
GET /api/v1/family-trees/100/members/suggestions?q=Nguyen&limit=10
GET /api/v1/family-trees/100/members/search?referenceMemberId=490&direction=DESCENDANTS&maxDepth=10
GET /api/v1/family-trees/100/members/search?rootMemberId=490&generationFrom=1&generationTo=3
```

- `q` tối đa 255 ký tự/8 token; suggestions tối đa 20 kết quả.
- Với `referenceMemberId`, phải chọn **đúng một** trong `direction` hoặc `relationType`. Search direction chỉ nhận `ANCESTORS`/`DESCENDANTS`, dù graph còn có `FAMILY`.
- Generation filter cần `rootMemberId` và ít nhất một bound; root + không có bound cũng không hợp lệ.
- Không gửi `sort`, `treeId` query, `_t` cache-buster hay field filter tự nghĩ ra vào endpoint có allowlist.
- Debounce và hủy request cũ là cách FE triển khai; tránh kết quả tìm kiếm cũ ghi đè kết quả mới.

```ts
interface MemberSearchPage<T> {
  content: T[];
  pageNumber: number;
  pageSize: number;
  totalElements: number | null;
  totalPages: number | null;
  last: boolean | null;
  scopedTotalElements: number;
  completeness: "SCOPE_COMPLETE" | "LIMIT_REACHED";
  graphVersion: number | null;
  generationDistances: Record<string, number[]>;
}
```

Khi bị giới hạn, không dùng `null` như 0 và không hiển thị scoped total thành tổng cả cây. `generationDistances` có thể có nhiều khoảng cách cho một người.
`matchedBy`: `FULL_NAME_EXACT`, `NORMALIZED_NAME`, `ALIAS`, `TOKENS`, `LIST`; không phải `"NAME"`.

### 7.2 Graph

```http
GET /api/v1/family-trees/100/graph?focusMemberId=500&direction=FAMILY&depth=3&maxNodes=500&maxEdges=1000
```

| Tham số | Mặc định | Giới hạn |
|---|---|---|
| `focusMemberId` | Không có | Hồ sơ được phép đọc |
| `direction` | `FAMILY` | FAMILY / ANCESTORS / DESCENDANTS |
| `depth` | 3 | 0–20 |
| `maxNodes` | 500 | 1–1000 |
| `maxEdges` | 1000 | 1–4000 |
| `includeArchived` | false | true chỉ Owner |

- Graph trả `nodes`, `edges`, `version`, `limitReached`, `hasMore`, `completeness`; backend không trả tọa độ layout.
- Edge graph dùng **`type`, `kind`, `role`**; API relationship dùng **`relationshipType`, `parentageKind`, `parentRole`**. Cần adapter nếu dùng chung component.
- Graph chỉ dùng cạnh ACCEPTED và dữ liệu caller được đọc. Không có node/cạnh không đồng nghĩa dữ liệu không tồn tại.
- Có focus: `depth` giới hạn phạm vi. `hasMore=true` có thể chỉ vì còn người ngoài depth, dù `completeness=SCOPE_COMPLETE`.
- Không focus: lấy các node đầu theo ID, giới hạn maxNodes; direction/depth không biến đây thành truy vấn từ một tổ tiên mặc định.
- `limitReached=true`/`LIMIT_REACHED` → hiển thị thông báo chưa đầy đủ; thu hẹp focus hoặc điều chỉnh giới hạn. Không có cursor “next graph page”.
- `version` của graph là version cây. `edges[].version` là version quan hệ. Node không có version hồ sơ.

### 7.3 Kinship

```http
GET /api/v1/family-trees/100/kinship?fromMemberId=500&toMemberId=502&mode=BLOOD&maxDepth=20&maxPaths=5
GET /api/v1/family-trees/100/kinship?fromMemberId=500&toMemberId=501&mode=FAMILY&asOf=2026-10-20&kinshipVocabulary=SOUTHERN&kinshipJuniorAddress=CON
```

`maxDepth` 1–40, `maxPaths` 1–20; tối đa 20 relations trong response. `asOf` mặc định ngày hiện tại theo Asia/Ho_Chi_Minh.

| Field / trạng thái | Cách dùng trên FE |
|---|---|
| `relations[].fromCallsTo` | Người FROM gọi người TO như thế nào |
| `relations[].toCallsFrom` | Chiều ngược lại |
| `fromToDescription`, `toFromDescription` | Giải thích theo từng chiều |
| `paths`, `commonAncestorIds`, `pathNodes` | Hiển thị đường đi làm căn cứ |
| `missingFacts` | Hiển thị dữ kiện còn thiếu/xung đột; không che bằng một nhãn chắc chắn |
| `temporalState` | Mức xác định của quan hệ theo thời điểm; có thể NOT_APPLICABLE |
| `RESOLVED` | Có kết quả trong dữ liệu được phép xem |
| `AMBIGUOUS` | Dữ kiện/thời điểm/thứ tự còn mâu thuẫn hoặc chưa chắc |
| `UNDETERMINED` | Chưa xác định được; không hiển thị “không có quan hệ” |
| `SEARCH_LIMIT_REACHED` | Có thể chưa đầy đủ; không coi kết quả rỗng là kết luận |

`mode=BLOOD` xét huyết thống; `FAMILY` bổ sung các quan hệ gia đình. `relations[].basis` có thể là `BIOLOGICAL`, không đồng nhất với query `mode=BLOOD`.
Override vocabulary/juniorAddress qua query chỉ ảnh hưởng lần truy vấn này; muốn lưu phải PATCH settings.
`ruleSetVersion` có dạng `vn-descriptive-northern-chau-v5`, thay đổi theo policy/vocabulary/juniorAddress. FE đọc giá trị trả về, không hardcode.

Từ v3, đường trực hệ đủ 3 cạnh cha–con dùng danh xưng cụ/chắt, kể cả policy `DESCRIPTIVE` vì không cần suy thứ bậc anh chị em. Ví dụ FROM → cha → mẹ của cha → cha của bà nội: `fromCallsTo="cụ ông nội"` (NORTHERN/CENTRAL), hoặc `"ông cố nội"` (SOUTHERN); `toCallsFrom="chắt"`. Mô tả vẫn là `"tổ tiên cách 3 thế hệ"` / `"hậu duệ cách 3 thế hệ"`. Tiêu đề danh xưng và nhãn “gọi là” dùng trường `*Calls*`; phần giải thích dùng `*Description`. Đảo FROM/TO thì đảo hai chiều tương ứng. Query `CON` không đổi chắt thành con.

Từ v4, trực hệ cách 4 thế hệ dùng kỵ ông/kỵ bà (SOUTHERN: ông sơ/bà sơ), chiều ngược chút; cách 5 thế hệ dùng tổ tiên bên nội/ngoại, chiều ngược chít. “Tổ tiên” là tên gọi chung, số 5 vẫn được giải thích riêng. Mở rộng nhánh bên: ông bác/ông chú/bà cô…, hàng cụ/kỵ có chữ “họ”, anh em họ lệch đời dùng vai so với tổ tiên cùng thế hệ của người trẻ; cùng đời vẫn là anh/chị/em họ dù nguồn chung xa 4–5 thế hệ. Xem [quy tắc và nguồn đối chiếu](../kinship-four-five-generations-2026-11-01.md).

Danh xưng lấy vai cha/mẹ từ đường chứng minh, không suy từ tên, tuổi hoặc số đời nhập tay. Thiếu vai thì dùng trung tính; có cả tuyến nội và ngoại thì bỏ hậu tố nội/ngoại. Proof thiếu cạnh hoặc bị cắt giữ mô tả; đường nuôi/pháp lý giữ chú thích cơ sở gia đình. Thứ bậc mâu thuẫn không chọn bác/chú/cậu. `AGE_ORDER` cho cousin lệch đời so tuổi hai người ở cùng thế hệ, không dùng tuổi người trẻ để đổi vai. Khoảng cách trực hệ trên 5 vẫn giữ mô tả khoảng cách.

Đối chiếu cách gọi: [An Chi — cụ miền Bắc và ông/bà cố miền Nam](https://petrotimes.vn/tu-nguyen-cua-nhung-tu-chi-quan-he-than-toc-103257.html), [VDict — chắt là con của cháu](https://vdict.com/ch%E1%BA%AFt,3,0,0.html). CENTRAL dùng “cụ” làm cách gọi mặc định chung, không khẳng định bao phủ mọi địa phương.

## 8. Version và làm mới dữ liệu sau thao tác

| Thao tác | Version phải lấy từ đâu |
|---|---|
| PATCH settings | `FamilyTreeResponse.version` |
| PATCH member, archive, restore | `FamilyMemberResponse.version` |
| PATCH relationship | `FamilyRelationshipResponse.version` hoặc graph edge version |
| DELETE sibling order | `SiblingOrderResponse.version` → query expectedVersion |
| Confirm/revoke account link | `AccountLinkResponse.version` |
| Review proposal | `ProposalResponse.version`; payload PATCH còn có version riêng của đối tượng |
| PUT evidence / upload-url | `EvidenceResponse.version` |
| Verify file | `EvidenceFileResponse.evidenceVersion` từ upload-url |
| Process privacy | `PrivacyRequestResponse.version` và `.memberVersion` mới nhất |
| Merge | treeVersion + source.version + target.version từ merge-preview |
| Duplicate review | 3 version context + review.version hoặc -1 + snapshotKey từ preview |

Khi gặp `VERSION_CONFLICT`: giữ bản nháp, GET lại dữ liệu/preview, cho người dùng đối chiếu và xác nhận. Không tự sửa `expectedVersion` rồi gửi lại thay đổi cũ.

| Sau thành công | Những dữ liệu FE nên đánh dấu cũ rồi tải lại nếu đang hiển thị |
|---|---|
| Tạo/sửa/archive/restore/delete member | Profile, list/search/suggestions, graph, kinship, duplicate candidates, tree detail |
| Tạo/sửa relationship, sibling order | Quan hệ, graph, kinship, search theo quan hệ, tree detail |
| Settings | Tree detail, kinship, preview kỷ niệm nếu liên quan |
| Approve proposal | Proposal + đối tượng được sửa + các dữ liệu liên quan ở trên |
| Merge | Hai profile, list, graph, kinship, evidence, links, proposals, duplicate review/preview |
| Privacy process | Privacy request, profile, graph/list, evidence và URL đã giữ trong UI |
| Evidence write/upload/verify | Evidence detail/list, tree detail khi cần version |
| Account link / duplicate review write | Danh sách/chi tiết tương ứng, tree detail và preview phụ thuộc version |

Một lần sửa hồ sơ có thể thay đổi version cây. Không giữ merge-preview lâu rồi giả định vẫn dùng được. Khóa cache nên chứa account/clan/tree và toàn bộ filter, mode, asOf, vocabulary, includeArchived.

## 9. Proposal và audit

Member gửi đề xuất sửa hồ sơ:

```json
{
  "action":"PATCH_MEMBER",
  "targetId":500,
  "title":"Bổ sung quê quán",
  "payload":{"expectedVersion":3,"hometown":"Nam Định"}
}
```

Owner GET proposal detail rồi POST `/proposals/{id}/review`:

```json
{"expectedVersion":0,"decision":"APPROVED","comment":"Đã đối chiếu nguồn"}
```

Hai version này khác nhau: `payload.expectedVersion` của member; version review của proposal.

| Action | targetId | Payload |
|---|---|---|
| PATCH_MEMBER | ID member | Body PATCH member, có expectedVersion |
| CREATE_RELATIONSHIP | Bỏ/null | Body tạo quan hệ, **không có status** |
| PATCH_RELATIONSHIP | ID relationship | Các field PATCH + expectedVersion, **không có status** |

Luồng trạng thái:

```text
POST proposal → PENDING
PENDING + APPROVED        → áp dụng dữ liệu và APPROVED trong cùng transaction
PENDING + REJECTED        → REJECTED
PENDING + REQUEST_CHANGES → DRAFT
```

- Tạo proposal thành công không bảo đảm approve sẽ hợp lệ: dữ liệu và version có thể đổi; rule quan hệ được kiểm tra khi áp dụng.
- `payloadJson` trong response detail là **chuỗi JSON**; parse để trình bày, không chạy như code.
- List trả `payloadJson=null` cho **cả Owner và non-owner**; cần GET detail để có payload.
- Chỉ hỗ trợ 3 action trên; chưa có proposal tạo/xóa member, archive, sửa evidence hoặc event.
- Chưa có API sửa/resubmit proposal DRAFT. Muốn gửi nội dung đã sửa thì tạo proposal mới.
- `comment` của review được lưu nhưng chưa có field/endpoint trả lịch sử review comment. FE hiện chỉ hiển thị trạng thái đề xuất từ API, chưa thể dựng đầy đủ màn hình “phản hồi người duyệt”.
- Audit Owner đọc `/history`; `oldValue`/`newValue` là chuỗi JSON metadata, thường `{"version":3}`. Không dùng để dựng diff đầy đủ hồ sơ hoặc chức năng undo.

## 10. Phát hiện trùng, review và merge

### 10.1 Đánh giá trùng không phải merge

1. GET duplicate-candidates của member, dùng `limit` 1–50.
2. Hiển thị `signals`, `warnings`, `rankingScore`; điểm không phải phần trăm xác suất cùng người.
3. Chọn cặp → GET duplicate-reviews/preview với memberAId/memberBId.
4. Render nút theo `allowedActions` và gửi đúng context preview, không tự tạo snapshotKey.

Ví dụ TypeScript dựng body từ preview thật:

```ts
const body = {
  memberAId: preview.memberAId,
  memberBId: preview.memberBId,
  action: "CONFIRM",
  expectedTreeVersion: preview.treeVersion,
  expectedAVersion: preview.aVersion,
  expectedBVersion: preview.bVersion,
  expectedReviewVersion: preview.review?.version ?? -1,
  detectionMethod: preview.detectionMethod,
  snapshotKey: preview.snapshotKey,
};
```

POST yêu cầu đúng 9 field, không query dư. `DISMISS` → REJECTED, `CONFIRM` → CONFIRMED, `REOPEN` → PENDING. CONFIRMED chưa gộp hồ sơ; không tự mở hành động merge.
`sourceMemberId`/`duplicateMemberId` trong review được chuẩn hóa theo ID; không phải hướng source/target người dùng chọn khi merge.

### 10.2 Merge

1. Chọn **source sẽ bị archive** và **target giữ lại**.
2. GET `/merge-preview?sourceMemberId=501&targetMemberId=500`.
3. Hiện source/target/projectedTarget, referenceCounts, warnings và conflicts.
4. Có conflict thì không gửi merge. `preferSourceFields` thay đổi → lấy preview mới.
5. Nếu `consentRevocationRequired`, yêu cầu người dùng xác nhận thu hồi link nguồn.
6. POST `/merge` với versions của preview vừa xem.

```json
{
  "sourceMemberId":501,
  "targetMemberId":500,
  "expectedTreeVersion":42,
  "expectedSourceVersion":1,
  "expectedTargetVersion":3,
  "preferSourceFields":["biography"],
  "revokeSourceConsent":false
}
```

Sau thành công, điều hướng tới target và lưu mergeRecordId nếu cần xem snapshot. Source vẫn giữ ID nhưng đã archive/mergedIntoId; không có nút “undo tự động”. Review duplicate trước đó không tự trở thành MERGED chỉ vì endpoint merge được gọi.

## 11. Account link

1. Owner POST `/account-links` với `{"memberId":500,"targetUserId":102}`.
2. User đích GET danh sách/chi tiết của mình để lấy link version.
3. Chính user đích POST `/{id}/confirm` với expectedVersion.
4. User đích hoặc Owner có thể revoke với version hiện tại.

Owner không xác nhận thay tài khoản khác. Non-owner đích phải có membership ACTIVE và đọc được hồ sơ MEMBERS_ONLY tại các bước yêu cầu quyền đọc.
Một member chỉ có một link CONFIRMED; một tài khoản chỉ có một link CONFIRMED trong cùng cây. Link CONFIRMED không cấp quyền sửa gia phả trực tiếp.

## 12. Privacy request

Owner hoặc user có self-link CONFIRMED gửi request với memberId/reason. Đây không phải thao tác DELETE member.

Owner GET request mới nhất, rồi POST process:

```json
{
  "expectedVersion":0,
  "expectedMemberVersion":3,
  "externalCopiesHandled":true,
  "confirmation":"REMOVE_DIRECT_IDENTIFIERS"
}
```

`externalCopiesHandled` là xác nhận của người thực hiện, không phải điều backend tự kiểm chứng. Không tự tick mặc định trên UI.

| Status | Hành vi FE |
|---|---|
| PENDING | Chờ Owner xử lý |
| REQUIRES_MANUAL_REVIEW | Hiển thị cần rà soát; không báo đã xóa |
| PROCESSING | Hiển thị đang xử lý; đọc purgeNotBefore và GET lại version trước lần process tiếp theo |
| COMPLETED | Đã gỡ định danh trực tiếp trong phạm vi xử lý; không mô tả là xóa sạch mọi bản sao |

Khi có file private, hold được lưu trước và có thời gian chờ khoảng 6 phút để URL đã cấp hết hiệu lực. Không phải một request nền chắc chắn tự hoàn tất: cần gọi lại process sau thời điểm chờ với version mới. GET chỉ đọc trạng thái.
Nếu storage lỗi, hold có thể đã được lưu; luôn GET lại trước khi retry.
Quyền xem privacy request là Owner/người tạo request, không nhất thiết theo quyền đọc profile hiện tại; không áp dụng máy móc guard “phải đọc được member” cho màn hình theo dõi request của chính người dùng.

## 13. Evidence và upload file

1. POST evidence với memberId/title/sourceType; visibility mặc định **RESTRICTED**.
2. POST `/{id}/upload-url` với expectedVersion, contentType, fileSize.
3. PUT bytes của File/Blob tới `data.url`, dùng httpMethod/requiredHeaders trả về.
4. POST `/{id}/verify-file` với **evidenceVersion từ upload-url**.
5. Chỉ khi VERIFIED mới xin `/{id}/download-url` để mở file.

MIME được hỗ trợ: `application/pdf`, `image/jpeg`, `image/png`, `image/webp`. Dung lượng 1–26.214.400 byte.
Không upload multipart FormData vào signed URL; không gửi filename thay vì bytes; không thêm Authorization của backend.
Nếu requiredHeaders có `Content-Length`, trình duyệt tự quản lý header này: gửi đúng File/Blob có size đã khai báo, không ép set forbidden header. Các signed header khác phải giữ đúng.

URL PUT hiện có hạn 5 phút, URL GET 60 giây; dùng expiresAt trả về. URL GET **không phải token dùng một lần**; không lưu làm đường dẫn lâu dài hoặc chia sẻ công khai. S3 CORS cần được cấu hình trên môi trường triển khai, không được bảo đảm chỉ bởi WebConfig backend.

PUT metadata evidence là thay thế, không PATCH: gửi lại memberId/title/sourceType/visibility/relationshipIds cần giữ cùng expectedVersion. Không chuyển evidence sang member khác bằng API này.
LEGACY_UNVERIFIED không tải được qua download-url; không tự tìm URL cũ để vượt qua luồng verify.

## 14. Các mã lỗi FE cần xử lý

Các mã dưới đây là lỗi nghiệp vụ 409 trừ khi ghi rõ. Khi errorCode không có, fallback theo HTTP status và message.

| Mã | Ý nghĩa / xử lý |
|---|---|
| VERSION_CONFLICT | Dữ liệu đã đổi; tải lại và đối chiếu bản nháp |
| GENEALOGY_CONFLICT | Ràng buộc DB xung đột; tải lại dữ liệu, không auto retry |
| MEMBER_IN_USE / TREE_IN_USE | Còn tham chiếu; thông báo không thể xóa cứng |
| MEMBER_ARCHIVED / MEMBER_INACTIVE | Hồ sơ không đủ điều kiện chỉnh sửa/tham chiếu |
| MEMBER_MERGED | Hồ sơ đã gộp; mở target nếu được phép |
| MEMBER_STATE_UNCHANGED | Đã ở trạng thái archive/restore được yêu cầu |
| PRIVACY_REMOVAL_CANNOT_RESTORE / MEMBER_PRIVACY_HOLD | Hồ sơ thuộc luồng gỡ định danh; không coi là archive thông thường |
| PARENT_CONFLICT | Vai trò cha/mẹ ruột ACCEPTED đã có |
| PARENT_DATE_CONFLICT | Ngày sinh cha/mẹ ruột mâu thuẫn với con |
| DUPLICATE_RELATIONSHIP | Quan hệ ACCEPTED đã tồn tại theo khóa nghiệp vụ |
| ANCESTRY_CYCLE | Thao tác tạo vòng lặp tổ tiên |
| ORDER_SELF / ORDER_PARENT_GROUP_REQUIRED | Khai báo thứ tự sai đối tượng/không chung parent hợp lệ |
| ORDER_DUPLICATE / ORDER_CYCLE | Thứ tự trùng hoặc tạo vòng lặp |
| LINK_TARGET_CANNOT_READ / LINK_EXISTS | Tài khoản đích không đọc được hoặc link bị trùng |
| LINK_NOT_PENDING / LINK_REVOKED | Không thể chuyển trạng thái link như yêu cầu |
| PROPOSAL_NOT_PENDING | Không còn đề xuất đang chờ để duyệt |
| DUPLICATE_CONTEXT_CHANGED / DUPLICATE_NOT_A_CANDIDATE | Lấy lại preview và đối chiếu cặp |
| STATE_UNCHANGED | Quyết định review không thay đổi; tải lại trạng thái |
| DUPLICATE_SCAN_LIMIT_REACHED / MERGE_LIMIT_REACHED | Vượt ngân sách xử lý; không coi là không có kết quả |
| SOURCE_CONSENT_REVOCATION_REQUIRED | Merge cần xác nhận thu hồi liên kết nguồn |
| RECOVERY_UNAVAILABLE | Không có snapshot phục hồi khả dụng |
| PRIVACY_REQUEST_EXISTS / PRIVACY_ALREADY_COMPLETED | Dùng request hiện có, không tạo/xử lý lặp |
| PRIVACY_REFERENCE_LIMIT | Vượt phạm vi xử lý privacy |
| EVIDENCE_UPLOAD_REQUIRED / EVIDENCE_FILE_UNVERIFIED | Chưa hoàn tất upload/verify |
| EVIDENCE_FILE_EXISTS / EVIDENCE_ALREADY_VERIFIED | File đã có/đã xác minh; tải lại evidence |
| EVIDENCE_UPLOAD_METADATA_CHANGED / EVIDENCE_FILE_MISMATCH | File hoặc metadata không khớp; không tự báo upload xong |
| BAD_REQUEST (400) | Input sai; sửa form/query |
| ACCESS_DENIED (403) / RESOURCE_NOT_FOUND (404) | Xử lý quyền/phạm vi, không cố gọi endpoint khác để lấy dữ liệu ẩn |
| SERVICE_UNAVAILABLE (503) | Storage chưa sẵn sàng hoặc lỗi; giữ thao tác ở trạng thái chưa hoàn tất |

Merge preview còn có mảng conflicts cụ thể như `PROFILE_INVALID`, `MERGE_ORDER_CONFLICT`, `MERGE_FOREIGN_EVENT_REFERENCE`; render cả danh sách, xem tài liệu merge để biết thêm.

## 15. Ví dụ API client

Ví dụ dùng Fetch của trình duyệt, baseUrl là origin hoặc chuỗi rỗng nếu dùng dev proxy. Hàm không tự retry POST/PATCH.

```ts
export class FamilytreeApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string | undefined,
    message: string,
    public readonly details: unknown,
  ) {
    super(message);
  }
}

export async function familytreeRequest<T>(
  baseUrl: string,
  accessToken: string,
  path: string,
  options: {
    method?: "GET" | "POST" | "PATCH" | "PUT" | "DELETE";
    body?: unknown;
    signal?: AbortSignal;
  } = {},
): Promise<T | undefined> {
  const response = await fetch(`${baseUrl}/api/v1${path}`, {
    method: options.method ?? "GET",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      Accept: "application/json",
      ...(options.body === undefined ? {} : { "Content-Type": "application/json" }),
    },
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    signal: options.signal,
    cache: "no-store",
  });
  if (response.status === 204 && response.ok) return undefined;

  const text = await response.text();
  let envelope: {
    data?: T;
    message?: string;
    errorCode?: string;
  } | undefined;
  try {
    envelope = text ? JSON.parse(text) : undefined;
  } catch {
    throw new FamilytreeApiError(response.status, undefined, "Response không phải JSON", undefined);
  }
  if (!response.ok) {
    throw new FamilytreeApiError(
      response.status,
      envelope?.errorCode,
      envelope?.message ?? "Không thực hiện được yêu cầu",
      envelope?.data,
    );
  }
  return envelope?.data;
}
```

Tích hợp refresh/login từ [01-auth.md](01-auth.md) ở lớp quản lý phiên chung. Với lỗi mạng của thao tác ghi, có thể server đã hoàn tất: GET lại trạng thái trước khi người dùng thử tiếp.

## 16. Checklist nghiệm thu với FE

- [ ] Token thiếu/hết hạn xử lý đúng; 404 do không được xem không lộ hồ sơ.
- [ ] Member/Admin/Manager không tự có nút ghi vì tên role; nguồn xác định Owner đã được thống nhất.
- [ ] Tạo profile không gửi userId; ngày chỉ biết năm không bị đổi thành 01/01.
- [ ] PATCH không gửi toàn bộ response; names thay toàn bộ được form giải thích rõ.
- [ ] Hai tab sửa cùng member: tab cũ nhận 409 và giữ bản nháp.
- [ ] Thêm cha ruột thứ hai hoặc vòng lặp hiển thị đúng lỗi.
- [ ] Graph adapter dùng đúng type/kind/role; hỗ trợ hasMore/LIMIT_REACHED.
- [ ] Kinship hiển thị đúng chiều FROM/TO, AMBIGUOUS/UNDETERMINED và missingFacts.
- [ ] Search bỏ query dư; nullable totals không biến thành “0 kết quả”.
- [ ] Proposal dùng đúng hai loại version; không hiển thị review comment không có trong response.
- [ ] Account link chỉ user đích confirm; link không mở quyền sửa genealogy.
- [ ] Review trùng và merge là hai thao tác riêng; merge lấy preview mới.
- [ ] Archive khác delete/merge/privacy; source đã merge không hiện nút restore khả dụng.
- [ ] Upload raw file → verify dùng version mới → download URL ngắn hạn.
- [ ] Privacy PROCESSING/REQUIRES_MANUAL_REVIEW không hiện “đã xóa”; lỗi storage được GET lại trạng thái.
- [ ] Đổi tài khoản/cây xóa cache cũ; sau mutation làm mới graph/kinship đang hiển thị.

## 17. Căn cứ đối chiếu và phần chưa kiểm chứng runtime

Các contract trong bộ tài liệu được đối chiếu với:

- [Controllers](../../src/main/java/com/company/project/module/familytree/controller) — method/path, query, HTTP status.
- [Request DTO](../../src/main/java/com/company/project/module/familytree/dto/request) và [response DTO](../../src/main/java/com/company/project/module/familytree/dto/response) — field, enum, kiểu dữ liệu.
- [Authorization](../../src/main/java/com/company/project/module/familytree/support/FamilyTreeAuthorization.java), service impl và validator — quyền, state, version, business rule.
- [GenealogyExceptionHandler](../../src/main/java/com/company/project/module/familytree/exception/GenealogyExceptionHandler.java), GlobalExceptionHandler — HTTP/error envelope.

Lượt viết tài liệu không chứng minh kết nối browser, CORS proxy, S3 thật hay end-to-end với dữ liệu triển khai. Các điểm cần BE/product bổ sung để FE hoàn thiện: nguồn capability/Owner; API đọc review feedback nếu cần màn hình phản hồi; nghiệp vụ sửa/resubmit proposal; danh mục sourceType hiển thị nếu muốn chuẩn hóa.

Từ v5, thiếu thứ bậc nhưng đã biết giới tính và bên cha/mẹ thì trả các danh xưng có thể dùng, ví dụ `bác hoặc chú (anh/em trai của cha)`. Giữ `PARENT_SIBLING_ORDER_UNAVAILABLE`; FE không chọn một phương án thay server. Mô tả dùng giới tính đã biết; DESCRIPTIVE, nguồn mâu thuẫn và bộ từ chưa đủ vẫn giữ quy tắc mô tả.


### Tra cứu quan hệ cấp clan

`GET /api/v1/clans/{clanId}/kinship?settingsTreeId=...&fromMemberId=...&toMemberId=...`

`settingsTreeId` bắt buộc, là cây thuộc clan dùng để chọn policy/vocabulary/juniorAddress; không giới hạn hai hồ sơ vào cây đó. Các tùy chọn mode/asOf/maxDepth/maxPaths/includeArchived/kinshipVocabulary/kinshipJuniorAddress như API một cây. Chưa hỗ trợ `linkedClanId`.

Response có `clanId`, `settingsTreeId`, FROM/TO, mode/asOf/status/message/ruleSetVersion, vocabulary/juniorAddress, `relations`, `pathNodes`, `memberTreeIds` (memberId → treeId), `pathTrees` (treeId → name/version) và `limitReached`. Chỉ trả nguồn của các hồ sơ có trong pathNodes; phiên bản từng cây trên đường dẫn không phải version toàn clan. Không có trường `graphVersion` hoặc `treeId` đại diện toàn clan.

Endpoint và cây cấu hình phải thuộc clan được phép đọc; hồ sơ ẩn/ngoài clan trả 404, includeArchived vẫn chỉ dành owner. Hồ sơ ẩn giữa đường không được làm cầu nối. Chưa có liên kết giữa hai cây thì trả UNDETERMINED; không tự ghép người cùng tên. API một cây tiếp tục giữ phạm vi cũ. Phần ghi liên kết và migration vẫn phải được triển khai trước khi có đường xuyên cây thật.
