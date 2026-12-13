# Tích hợp FE — Chi trên cây gia phả

Đối chiếu controller, DTO, validator, service và truy vấn phạm vi ngày **11/12/2026**. Các ví dụ dùng ID giả. Phạm vi tài liệu: quản lý chi, thu gọn/mở rộng và tải tiếp từng người. Mục 11 hướng dẫn tích hợp quyền sửa cây, sự kiện và thông báo của trưởng chi.

Nhập cây/chi giữa hai dòng họ dùng luồng riêng [genealogy-imports](genealogy-imports-api.md). Sau khi hoàn tất, dùng `targetTreeId/branchId` của kết quả để tải lại các API chi trong tài liệu này.

## 1. Mô hình FE cần dùng

**Chi thuộc cùng một cây gia phả.** Tạo chi là đặt tên nhóm và chọn người gốc để tổ chức cách xem; hồ sơ và quan hệ vẫn ở cây đó.

- `treeId`: ID cây; lấy từ cây đang xem. `GET /api/v1/family-trees/{treeId}` có `clanId` để gọi API chức danh trưởng chi.
- `branchId`: ID chi, khác `treeId` và ID người.
- `rootMemberId`: ID **hồ sơ gia phả** làm gốc mở rộng chi. Có thể chưa gán.
- `parentBranchId`: phân cấp quản lý giữa các chi cùng cây. Không phải một quan hệ cha/mẹ–con mới.
- `headUserId`: ID **tài khoản** đang giữ chức danh trưởng chi. Không dùng thay `rootMemberId`.
- Người/cạnh không có `branchId` để FE chia thành các tập rời nhau. Một người có thể xuất hiện trong nhiều kết quả mở rộng; phải ghép theo ID.
- Tạo/sửa/lưu trữ chi không chuyển người sang cây khác, không tạo/xóa người hoặc thay quan hệ. Nhập cây/chi từ dòng họ khác chưa nằm trong các endpoint này.

Hai phần UI dùng dữ liệu khác nhau:

| UI | Nguồn dữ liệu |
| --- | --- |
| Sidebar/danh sách/form quản lý chi | `/branches`, `/branches/{branchId}` |
| Canvas cây, nhãn chi và nút mở rộng | `/branch-graph`, `/branches/{branchId}/graph` |

Không dựng lại cây quan hệ từ `parentBranchId`. Cạnh vẽ trên canvas lấy từ `data.graph.edges`.

## 2. Xác thực, quyền và response chung

```http
Authorization: Bearer <accessToken>
Content-Type: application/json
```

`Content-Type` cần cho request có JSON body. Tài khoản phải ACTIVE; quyền được BE kiểm tra lại mỗi lần gọi.

| Thao tác | Người có quyền |
| --- | --- |
| Đọc danh sách/chi tiết/canvas | Chủ dòng họ hoặc membership ACTIVE của dòng họ chứa cây; có lọc quyền riêng tư |
| Tạo, sửa, lưu trữ, khôi phục chi | Chủ dòng họ |
| Bổ nhiệm trưởng chi trực tiếp | Chủ dòng họ |
| Sửa hồ sơ, quan hệ, tạo sự kiện và gửi thông báo trong chi | Trưởng chi được chủ dòng họ bật `managementEnabled` cho chi đó (mục 11) |

`CLAN_MANAGER` không có quyền quản lý chi chỉ vì là manager. Các cờ `canManageMemberProfiles`, `canManageEvents`, `canManagePosts` của Clan **không dùng làm cờ quyền sửa chi**. Contract hiện chưa có `canManageBranches` hoặc `ownerUserId` trong `ClanResponse`; FE cần dùng ngữ cảnh chủ dòng họ đã có của ứng dụng và xử lý 403 từ BE, không suy ra quyền này từ các cờ trên hoặc `headUserId`.

Response thành công được bọc:

```json
{
  "status": 200,
  "message": "Success",
  "data": {},
  "timestamp": "2026-12-09T12:00:00"
}
```

Với `fetch`, đọc `const envelope = await response.json()` rồi lấy `envelope.data`; với Axios nguyên bản, lấy `axiosResponse.data.data`. Nếu HTTP client chung đã unwrap envelope thì không unwrap lần hai.

- POST tạo chi trả **HTTP 201**, nhưng trường `status` trong envelope hiện vẫn là `200`. Dùng HTTP status/`response.ok` để xác định thành công.
- Bổ nhiệm trưởng chi trả **HTTP 204, không có body**; không gọi `response.json()` cho response đó.
- Các giá trị nullable cần được FE coi là có thể `null` hoặc thiếu, không ép thành `0`/chuỗi rỗng.

## 3. Danh sách endpoint

Base cho chi: **`/api/v1/family-trees/{treeId}`**.

| Method | Path tương đối | Kết quả |
| --- | --- | --- |
| GET | `/branches` | `PageResponse<FamilyBranchResponse>` |
| POST | `/branches` | `FamilyBranchResponse`, HTTP 201 |
| GET | `/branches/{branchId}` | `FamilyBranchResponse` |
| PATCH | `/branches/{branchId}` | `FamilyBranchResponse` mới |
| GET | `/branch-graph` | `BranchGraphResponse`, tổng quan có thu gọn chi |
| GET | `/branches/{branchId}/graph` | `BranchGraphResponse`, mở một chi |
| GET | `/branch-graph/members/{memberId}/expand` | `BranchGraphResponse`, lấy tiếp con/phối ngẫu theo cursor |

Không có DELETE chi hoặc endpoint ghi trạng thái mở/đóng canvas. Lưu trữ/khôi phục dùng PATCH; mở/đóng là trạng thái xem của FE.

Các thao tác quản lý cây, sự kiện và thông báo của trưởng chi được mô tả ở mục 11.

## 4. DTO chi và ba loại phiên bản

```ts
type BranchStatus = "ACTIVE" | "ARCHIVED";

interface FamilyBranchResponse {
  id: number;
  treeId: number;
  version: number;
  name: string;
  description: string | null;
  rootMemberId: number | null;
  parentBranchId: number | null;
  status: BranchStatus;
  headUserId: number | null;
  leadershipVersion: number;
  managementEnabled: boolean;
}

interface PageResponse<T> {
  content: T[];
  pageNumber: number;
  pageSize: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}
```

| Trường | Dùng ở đâu |
| --- | --- |
| `FamilyBranchResponse.version` | `expectedVersion` khi PATCH metadata/trạng thái chi |
| `BranchGraphResponse.branchVersion` / `Marker.version` | Phiên bản metadata chi được phản ánh trong slice/marker; không phải phiên bản cây |
| `BranchGraphResponse.graph.version` | `expectedVersion` khi tải tiếp; kiểm tra trước khi ghép các slice canvas |
| `FamilyBranchResponse.leadershipVersion` | `expectedVersion` khi bổ nhiệm trưởng chi |

Không thay thế các phiên bản cho nhau và không tự cộng version ở client. Lấy lại từ BE sau mỗi lần ghi. Việc bổ nhiệm/chuyển chức danh cũng có thể làm `branch.version` thay đổi.

### 4.1. Danh sách

```http
GET /api/v1/family-trees/7/branches?status=ACTIVE&page=0&size=20
GET /api/v1/family-trees/7/branches?parentBranchId=14&page=0&size=20
```

| Query | Mặc định / giới hạn |
| --- | --- |
| `status` | Không gửi: cả ACTIVE và ARCHIVED; gửi một trong hai giá trị |
| `parentBranchId` | Không gửi: mọi cấp chi; gửi ID: các chi con trực tiếp của ID đó |
| `page` | 0; số nguyên >= 0 |
| `size` | 20; từ 1 đến 100 |

Sắp xếp cố định theo ID tăng dần. Không gửi `sort`, `treeId`, `clanId` hoặc query khác; bị từ chối 400. Không có filter riêng chỉ lấy các chi cấp đầu: nếu cần, FE phải xử lý trên tập đã tải đủ trang và đã được phép xem. `parentBranchId=null` dạng chuỗi không phải cách yêu cầu chi cấp đầu.

Ví dụ `data` của response danh sách:

```json
{
  "content": [
    {
      "id": 14,
      "treeId": 7,
      "version": 3,
      "name": "Chi cả",
      "description": "Chi được neo tại hồ sơ ông A",
      "rootMemberId": 120,
      "parentBranchId": null,
      "status": "ACTIVE",
      "headUserId": 89,
      "leadershipVersion": 1
    }
  ],
  "pageNumber": 0,
  "pageSize": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

`totalElements` đã tính sau lọc quyền. Không dùng số đó làm tổng số chi thật của dòng họ. Một chi có thể không được trả về nếu người gọi không được đọc người gốc. `parentBranchId` có thể bị ẩn nếu chi cha không được phép đọc.

### 4.2. Tạo chi tại người đang chọn

```http
POST /api/v1/family-trees/7/branches
```

```json
{
  "name": "Chi cả",
  "description": "Ghi chú của chi",
  "rootMemberId": 120,
  "parentBranchId": null
}
```

| Body | Bắt buộc | Quy tắc |
| --- | --- | --- |
| `name` | Có | Chuỗi sau trim không rỗng, tối đa 255 ký tự |
| `description` | Không | Tối đa 2.000 ký tự; null/chuỗi rỗng lưu thành null |
| `rootMemberId` | Không | ID số nguyên dương của hồ sơ còn khả dụng trong đúng cây; null là chưa neo |
| `parentBranchId` | Không | ID số nguyên dương của chi cha trong đúng cây; null là không gán cha |

Không gửi `expectedVersion`, `status`, `id`, `treeId`, `clanId`, `headUserId` hoặc `ownerId` khi tạo. Chi mới là ACTIVE, `version=0`, chưa có trưởng chi và `leadershipVersion=0`.

Sau tạo thành công: lấy ID từ `data.id`, làm mới danh sách và tổng quan canvas. Chi có gốc tạo điểm thu gọn tại chính người đó; chi chưa có gốc chỉ hiện trong danh sách quản lý.

### 4.3. Chi tiết và cập nhật

```http
GET /api/v1/family-trees/7/branches/14
PATCH /api/v1/family-trees/7/branches/14
```

Ví dụ đổi tên, bỏ mô tả và đổi chi cha:

```json
{
  "expectedVersion": 3,
  "name": "Chi trưởng",
  "description": null,
  "parentBranchId": 12
}
```

- `expectedVersion` bắt buộc là số nguyên không âm, lấy từ chi tiết mới nhất.
- Trường không gửi giữ nguyên. `description`, `rootMemberId`, `parentBranchId` gửi null để bỏ giá trị.
- `name` không được null/rỗng; `status` chỉ ACTIVE hoặc ARCHIVED, không được null.
- ID trong body phải là số, ví dụ `120`; không gửi `"120"`.
- PATCH chỉ nhận `expectedVersion`, `name`, `description`, `rootMemberId`, `parentBranchId`, `status`. Không gửi nguyên object response vì các field đọc như `id`, `treeId`, `headUserId`, `leadershipVersion` sẽ bị từ chối.
- Một người gốc chỉ neo một chi trong cây, kể cả chi đã lưu trữ. Các gốc chi con/cha đã gán phải có đường cha/mẹ–con ACCEPTED nối từ gốc cha đến gốc con. Phân cấp chi không tự tạo đường quan hệ này.

### 4.4. Lưu trữ và khôi phục

```json
{"expectedVersion":3,"status":"ARCHIVED"}
```

```json
{"expectedVersion":4,"status":"ACTIVE"}
```

Hai ví dụ là các lệnh độc lập; luôn dùng version thực tế vừa đọc. Cần lưu trữ chi con ACTIVE trước chi cha; khi khôi phục, khôi phục cha trước con. Lưu trữ chi bỏ điểm thu gọn của chi trên canvas, không lưu trữ người hoặc giấu toàn bộ hậu duệ. Chi ARCHIVED không mở được qua endpoint `/graph` của chi đó.

## 5. Canvas tổng quan và mở rộng

### 5.1. Tổng quan

```http
GET /api/v1/family-trees/7/branch-graph?focusMemberId=100&depth=3&maxNodes=500&maxEdges=1000
```

Không gửi `focusMemberId`: BE bắt đầu từ các gốc được phép xem, có thể là nhiều cây con. Có gửi: bắt đầu từ người đó và đi xuống hậu duệ. Đây luôn là hướng `DESCENDANTS`; không nhận `direction`.

### 5.2. Mở một chi

```http
GET /api/v1/family-trees/7/branches/14/graph?depth=2&maxNodes=500&maxEdges=1000
```

BE tự lấy `rootMemberId` của chi làm focus. Endpoint này không nhận `focusMemberId`. Chi phải ACTIVE và có người gốc còn đọc được.

| Query | Tổng quan | Mở chi | Giới hạn |
| --- | --- | --- | --- |
| `focusMemberId` | Tùy chọn | Không hỗ trợ | ID người thuộc cây và được phép đọc |
| `depth` | Mặc định 3 | Mặc định 2 | 0..20; gốc ở độ sâu 0 |
| `maxNodes` | 500 | 500 | 1..1.000 |
| `maxEdges` | 1.000 | 1.000 | 1..4.000 |
| `expectedVersion` | Tùy chọn | Tùy chọn | Phiên bản **cây** đang hiển thị, không phải version chi; khác hiện tại trả 409 |
| `afterRootId` | Mặc định 0 | Không hỗ trợ | Lấy các gốc có ID lớn hơn cursor; khi >0 bắt buộc `expectedVersion`, không gửi `focusMemberId` |

Query khác allowlist bị từ chối 400, gồm `includeArchived`, `direction`, `page`, `size` trên endpoint graph. Dùng cursor theo gốc hoặc theo quan hệ bên dưới, không chia toàn bộ cây thành trang số.

Mặc định cũ được giữ để tương thích. FE nên chủ động gửi `depth=2&maxNodes=200&maxEdges=400` cho desktop, giảm ngân sách trên mobile; đây là mốc khởi đầu để đo thực tế. `depth=2` là người gốc và hai thế hệ dưới gốc, không phải “đời thứ 2” của dòng họ.

### 5.3. DTO graph của chi

```ts
interface BranchMarker {
  branchId: number;
  version: number;
  name: string;
  rootMemberId: number;
  parentBranchId: number | null;
  collapsed: boolean;
  expandable: boolean;
}

interface BranchGraphResponse {
  branchId: number | null;
  branchVersion: number | null;
  graph: FamilyGraphResponse; // DTO graph hiện có, các field được liệt kê bên dưới.
  branches: BranchMarker[];
  continuations: {
    memberId: number;
    childrenAfterRelationshipId: number | null;
    partnersAfterRelationshipId: number | null;
  }[];
  nextRootAfterId: number | null;
  expansion: {
    memberId: number;
    kind: 'CHILDREN' | 'PARTNERS';
    afterRelationshipId: number;
    nextAfterRelationshipId: number | null;
  } | null;
}
```

`branchId` và `branchVersion` ở cấp ngoài cùng là null trong response tổng quan; khi mở chi thì là ID/version chi đang mở. **Mảng `branches` là marker của slice vừa trả về, không phải toàn bộ danh sách chi.** Marker không có description, status, headUserId hoặc leadershipVersion; mở drawer thông tin bằng GET chi tiết.

Ví dụ **`data` rút gọn các field của node/edge** khi mở chi 14. Envelope chung đã mô tả ở mục 2:

```json
{
  "branchId": 14,
  "branchVersion": 3,
  "graph": {
    "treeId": 7,
    "version": 25,
    "focusMemberId": 120,
    "direction": "DESCENDANTS",
    "depth": 2,
    "nodes": [
      {"id":120,"fullName":"Ông A","gender":"MALE","lifeStatus":"UNKNOWN","archived":false},
      {"id":130,"fullName":"Con ông A","gender":"UNKNOWN","lifeStatus":"ALIVE","archived":false}
    ],
    "edges": [
      {"id":902,"version":0,"fromMemberId":120,"toMemberId":130,"type":"PARENT_CHILD","kind":"BIOLOGICAL","role":"FATHER"}
    ],
    "limitReached": false,
    "hasMore": true,
    "completeness": "SCOPE_COMPLETE"
  },
  "branches": [
    {"branchId":14,"version":3,"name":"Chi cả","rootMemberId":120,"parentBranchId":null,"collapsed":false,"expandable":false},
    {"branchId":15,"version":0,"name":"Chi con","rootMemberId":130,"parentBranchId":14,"collapsed":true,"expandable":true}
  ],
  "continuations": [
    {"memberId":130,"childrenAfterRelationshipId":902,"partnersAfterRelationshipId":null}
  ],
  "nextRootAfterId": null,
  "expansion": null
}
```

Trong ví dụ, muốn xem hậu duệ phía dưới người 130 thì gọi `/branches/15/graph`. `expandable=false` ở chi 14 không cấm FE thu gọn lại chi 14 đang mở.

Các field `FamilyGraphResponse`:

| Field | Kiểu / ý nghĩa |
| --- | --- |
| `treeId`, `version` | number; ID và phiên bản cây |
| `focusMemberId` | number hoặc null |
| `direction` | `DESCENDANTS` cho API chi |
| `depth` | number; độ sâu yêu cầu |
| `nodes` | Node[] được phép xem |
| `edges` | Edge[] được phép xem, hai đầu nằm trong nodes |
| `limitReached` | boolean; kết quả bị giới hạn tài nguyên |
| `hasMore` | boolean; còn nội dung do thu gọn, độ sâu hoặc giới hạn |
| `completeness` | `LIMIT_REACHED` hoặc `SCOPE_COMPLETE` |

Node dùng DTO hiện có: `id`, `fullName`, `gender`, `lifeStatus`, `birthYear`, `earliestBirth`, `latestBirth`, `earliestDeath`, `latestDeath`, `archived`, `mergedIntoId`, `avatarUrl`. Các mốc ngày là chuỗi ISO `YYYY-MM-DD` hoặc null; `birthYear` là number hoặc null. Gender: MALE/FEMALE/OTHER/UNKNOWN; lifeStatus: ALIVE/DECEASED/UNKNOWN/MISSING. Các trường mô tả/ngày/ảnh có thể không có giá trị; FE không tự bù bằng dữ liệu từ cache quyền cũ.

**Nút nối đã lưu trữ:** khi `archived=true`, graph chỉ trả `id`, `fullName="Hồ sơ đã lưu trữ"`, `archived=true`; giới tính, trạng thái sống, năm/ngày sinh mất, `mergedIntoId`, avatar đều `null`. Áp dụng cả với chủ dòng họ khi xem graph. FE vẽ nhãn “Đã lưu trữ”, giữ cạnh cha/mẹ–con theo ID, không mở trang chi tiết hoặc form sửa từ nút này cho thành viên. Chủ dòng họ dùng API hồ sơ/lifecycle theo quyền riêng. Sau khôi phục, tải lại graph theo `version` mới. Không tự nối con lên ông/bà hoặc lưu trữ hậu duệ.

Quy tắc nút nối áp dụng cho `/branch-graph`, `/branches/{branchId}/graph` và `/branch-graph/members/{memberId}/expand`. API graph cũ, tìm kiếm, quan hệ họ hàng và website công khai giữ chính sách lọc hồ sơ lưu trữ hiện hành; FE dùng API chi cho canvas cần giữ đường nối.

Nếu người lưu trữ là gốc chi ACTIVE, chủ vẫn thấy marker và có thể mở chi. Thành viên thường thấy nút nối và hậu duệ nhưng không nhận marker/tên chi tại gốc lưu trữ; dùng continuation tại nút nối để tải tiếp. GET chi đó vẫn chỉ dành cho chủ. Hồ sơ `RESTRICTED` vẫn bị ẩn với thành viên dù đã lưu trữ; `erasurePending`, `directIdentifiersRemoved` và `mergedInto` bị loại khỏi graph với mọi vai trò.

Edge dùng DTO hiện có: `id`, `version`, `fromMemberId`, `toMemberId`, `type`, `kind`, `role`, `partnershipState`, `episode`, `assertedGenerations`, `validFrom`, `validUntil`. `kind`, `role` và thông tin phối ngẫu có thể null tùy loại cạnh; giữ renderer quan hệ hiện có, không coi mọi edge là cha/mẹ–con. `validFrom`/`validUntil` là object nullable gồm `calendar`, `precision`, `qualifier`, `earliest`, `latest`; không phải một chuỗi ngày đơn.

Hành vi BE:

- Tổng quan giữ người gốc của chi ACTIVE rồi dừng duyệt hậu duệ tại đó.
- Mở chi duyệt hậu duệ từ gốc chi và dừng khi gặp gốc chi ACTIVE khác, kể cả chi không được gán `parentBranchId` dưới chi đang mở.
- Phối ngẫu trực tiếp được thêm làm ngữ cảnh; BE không đi tiếp lên cha mẹ hay sang gia đình khác qua phối ngẫu đó.
- Chỉ dùng hồ sơ/quan hệ được phép đọc và quan hệ ACCEPTED trong cùng cây. Hồ sơ lưu trữ thông thường vẫn là nút nối để hậu duệ không bị đứt khỏi cây. Hồ sơ bị hạn chế quyền riêng tư, đang xóa/đã gỡ định danh hoặc đã hợp nhất không làm cầu nối.
- `collapsed` nói về trạng thái của marker trong **response đó**. `expandable` cho biết còn quan hệ con trực tiếp chưa tải, kể cả khi node con đã có qua cha/mẹ khác; không phải số hậu duệ hoặc quyền sửa chi. `parentBranchId` trong marker chỉ có khi marker cha cũng nằm trong slice; dùng GET chi tiết để đọc phân cấp quản lý.
- `SCOPE_COMPLETE` vẫn có thể đi cùng `hasMore=true`: slice đủ trong phạm vi hiện tại nhưng còn chi thu gọn hoặc giới hạn độ sâu. Không coi đây là toàn bộ cây.
- Khi `limitReached=true`, hiển thị trạng thái tải giới hạn; không suy ra người/cạnh vắng mặt đã bị xóa. Có thể tăng giới hạn trong mức cho phép hoặc lấy tổng quan tại một focus cụ thể.

### 5.4. Tải tiếp tại từng người hoặc gốc chi

```http
GET /api/v1/family-trees/7/branch-graph/members/130/expand?kind=CHILDREN&expectedVersion=25&afterRelationshipId=902&limit=100
```

| Query | Quy định |
| --- | --- |
| `kind` | `CHILDREN` mặc định: quan hệ cha/mẹ → con trực tiếp; `PARTNERS`: SPOUSE/PARTNER ở cả hai chiều |
| `expectedVersion` | Bắt buộc, >=0, lấy từ `graph.version` của cây đang hiển thị |
| `afterRelationshipId` | >=0, mặc định 0; lấy từ continuation/page trước, không tự suy từ node ID |
| `limit` | Số **quan hệ**, mặc định 100, từ 1..500 |

Response vẫn là `BranchGraphResponse`. Mỗi page có người đang mở và các đầu mút của tối đa `limit` quan hệ, tối đa `limit+1` node; không tự duyệt tiếp xuống cháu hay gia đình phối ngẫu. Quan hệ xếp theo ID tăng dần để phân trang ổn định, không phải thứ tự sinh hoặc thứ bậc. FE dùng dữ kiện thứ bậc hiện có để bố trí.

- `continuations` chỉ chứa người còn quan hệ con/phối ngẫu chưa trả trong slice. Field cursor khác null thì hiện nút tương ứng; **0 là cursor hợp lệ**, không kiểm bằng truthiness. Không có field hoặc null nghĩa không có phần tiếp tương ứng trong phạm vi/quyền của response đó.
- Gọi endpoint trên với `childrenAfterRelationshipId` hoặc `partnersAfterRelationshipId`. Cursor ở slice tổng quan bắt đầu ngay trước quan hệ đầu tiên bị thiếu; page có thể chứa lại cạnh đã tải ở slice khác. Luôn deduplicate bằng edge ID, không bằng cặp người vì có thể có nhiều loại/episode.
- `expansion.nextAfterRelationshipId` khác null: tiếp tục cùng người, kind và version với cursor mới. Null: hết page của **người/kind đó**, không suy ra hết hậu duệ của các người mới nhận.
- Continuation của người/kind đang được phân trang được tính cho phần sau page hiện tại; các người khác vẫn tính trong slice hiện tại. FE giữ cursor theo `(treeId, version, memberId, kind)` và không để response tổng quan cũ ghi đè tiến độ mới. Retry cùng request trả cùng dữ kiện nếu version/quyền giữ nguyên, không tạo dữ liệu.
- Mở `CHILDREN` tại người gốc chi ACTIVE trả marker chi đó `collapsed=false`; các chi tại người con vẫn thu gọn. Mở `PARTNERS` không đánh dấu chi đã mở hậu duệ. Muốn mở nhiều tầng một lần vẫn dùng `/branches/{branchId}/graph?depth=2&expectedVersion=...`.
- Người chưa thuộc chi cũng có continuation, không cần tạo chi để tải thêm. Khi focus tổng quan nằm ngay tại gốc chi, tổng quan vẫn thu gọn chi đó; dùng endpoint mở chi hoặc mở người để đi tiếp.
- Không hỗ trợ `depth`, `maxNodes`, `maxEdges`, `page`, `size` ở endpoint expand. Không dùng endpoint này để lấy tổ tiên; việc duyệt tiếp ở đây hướng xuống con cháu và phối ngẫu trực tiếp.
- `hasMore`/continuation không tiết lộ số người bị ẩn. Hồ sơ lưu trữ thông thường được tiếp tục bằng ID nút nối; hồ sơ `RESTRICTED` ngoài quyền, merged, đang xóa riêng tư/đã gỡ định danh và cạnh ngoài quyền/không ACCEPTED không xuất hiện làm đầu mút hay cầu nối.

### 5.5. Tải tiếp các gốc rời nhau

Tổng quan không focus có thể chứa nhiều gốc. Nếu `nextRootAfterId` khác null, gọi lại `/branch-graph?afterRootId=<cursor>&expectedVersion=<version>` với ngân sách phù hợp rồi ghép slice. Gốc là người không có cha/mẹ qua quan hệ ACCEPTED **được phép xem trong cùng cây**; không khẳng định người đó là thủy tổ lịch sử. Không gửi `afterRootId>0` cùng focus.

### 5.6. Phạm vi truy vấn và giới hạn

Luồng xem `branch-graph`, graph chi và expand đọc các lớp quan hệ quanh focus/gốc đã chọn bằng truy vấn giới hạn; không tải snapshot 10.000 người/40.000 cạnh, không tải sibling assertions của toàn cây. Truy vấn continuation trả tối đa một cursor mỗi loại cho mỗi người được trả về. Phối ngẫu chỉ là ngữ cảnh; cạnh nối dẫn tới người mới được giữ trước cạnh bổ sung khi chạm `maxEdges`.

Đây không phải bảo đảm latency cố định: chi phí còn phụ thuộc độ rộng, độ sâu, ACL và dữ liệu thực. Danh sách metadata chi vẫn giới hạn 1.000; snapshot cho kiểm tra ghi, kinship, nhập gia phả và API graph cũ không thay đổi trong đợt này. Dữ kiện quan hệ loại khác được giữ giữa các node đã chọn trong ngân sách; expand CHILDREN/PARTNERS không phải API phân trang mọi loại dữ kiện quan hệ.

Migration index mới: canonical/committee/local-donation **V47**, fresh **V43**, local-donation-fresh **V44**. Chọn đúng lineage khi triển khai; không sửa hoặc repair lịch sử đã apply.

## 6. Luồng FE đề xuất

### Mở màn hình và mở/thu gọn chi

1. Lấy cây đang xem để biết `treeId`/`clanId`, tải tổng quan `/branch-graph`; sidebar tải `/branches?status=ACTIVE` theo trang riêng.
2. Vẽ `graph.nodes` và `graph.edges`. Gắn badge chi vào node có `id === marker.rootMemberId`, dùng `marker.name` làm nhãn.
3. Khi bấm mở marker có `expandable=true`, tải `/branches/{branchId}/graph?expectedVersion=<graph.version>`. Với người không có marker hoặc cần lấy tiếp khi chạm ngân sách, dùng continuation và endpoint expand. Giữ tổng quan hiện tại để còn thấy tổ tiên và các chi khác.
4. Chỉ ghép khi `treeId` và `graph.version` của response mới khớp tổng quan đang hiển thị. Lệch version: bỏ các slice cũ, tải lại tổng quan và chỉ mở lại chi nếu còn hợp lệ. Không trộn node/cạnh từ hai phiên bản cây.
5. Lưu slice theo chi hoặc `(memberId,kind,cursor)` và trang gốc; dựng canvas bằng hợp nhất node theo `node.id`, edge theo `edge.id`. Không nối trùng người bằng tên và không tự thêm edge từ phân cấp chi.
6. Khi thu gọn: bỏ slice của chi đó cùng các slice đã mở từ nó, rồi dựng lại hợp nhất các slice còn lại. Không xóa tất cả node hậu duệ trực tiếp khỏi canvas vì node có thể còn được dùng qua slice khác.
7. Ghi nhận nguồn mở của slice tại FE (`openedFrom` hoặc quan hệ tương đương) để thu gọn cả phần mở lồng nhau. Không chỉ dựa vào `parentBranchId`, vì điểm dừng mở rộng có thể là chi khác không nằm dưới phân cấp metadata đó.

Trạng thái mở của UI lấy từ các slice FE đang giữ. Một chi có thể đồng thời xuất hiện `collapsed=true` trong tổng quan và `collapsed=false` trong slice đã mở; bản tổng quan cũ không được ghi đè trạng thái mở hiện tại. Luôn có nút thu gọn khi slice chi đang được giữ, kể cả marker của slice đó có `expandable=false`.

Cache cần tách theo phiên đăng nhập, cây, focus, độ sâu, giới hạn và phiên bản. Khi đổi cây/phiên hoặc mất quyền, xóa dữ liệu và các request đang chờ của ngữ cảnh cũ. Dùng AbortController hoặc generation/request token để response chậm không ghép vào cây vừa đổi/thu gọn. Version không thay thế việc kiểm tra quyền; không giữ slice cũ khi request mới báo không còn quyền.

### Tạo/sửa chi từ node

1. Chủ dòng họ chọn một người trên cây → mở form, điền sẵn `rootMemberId` từ `node.id`.
2. Chọn chi cha từ danh sách thuộc cùng cây đã tải đủ trang; BE kiểm tra quan hệ và vòng lặp khi lưu.
3. Gửi đúng field tạo/PATCH, không gửi object node hoặc object response nguyên bản.
4. Thành công: thay bản chi bằng response mới, invalidate danh sách/chi tiết/tổng quan/các slice mở rộng của cây.
5. 409: giữ bản nháp của người dùng, đọc lại chi tiết và báo dữ liệu/cấu trúc đã đổi. Không tự ghi lại với version mới mà chưa đối chiếu.

Chi có `rootMemberId=null` nên hiện trạng thái “Chưa có điểm neo khả dụng” trong quản lý và chưa có nút mở rộng. Giá trị null có thể do tham chiếu không còn khả dụng, không luôn có nghĩa chủ chi chưa từng gán gốc. Canvas chỉ vẽ marker BE trả về, không tự khôi phục marker từ danh sách quản lý.

## 7. Trưởng chi

Các field đọc `headUserId`/`leadershipVersion` có trong GET chi tiết và danh sách, không có trong marker graph. Không gửi chúng vào POST/PATCH chi.

Chủ dòng họ bổ nhiệm trực tiếp:

```http
PUT /api/v1/clans/3/succession/branch-heads/14
```

```json
{
  "expectedVersion": 1,
  "candidateUserId": 90
}
```

- `clanId=3` lấy từ cây 7; chi 14 phải ACTIVE và thuộc dòng họ đó.
- `expectedVersion` ở đây lấy từ **`leadershipVersion`**, không lấy `branch.version`.
- `candidateUserId` là tài khoản ACTIVE, email đã xác minh, có membership ACTIVE trong dòng họ. Không gửi ID hồ sơ gia phả.
- Response 204: sau thành công GET lại chi tiết; làm mới cache chi và graph vì phiên bản có thể đổi. Chức danh không tự cấp quyền cây hoặc role quản trị.
- GET `/api/v1/clans/{clanId}/members?status=ACTIVE&page=0&size=20` là nguồn ID thành viên cho chủ dòng họ. DTO dùng `userId`; không có tên/email/emailVerified trong DTO membership, nên danh sách ACTIVE chưa bảo đảm ứng viên đã xác minh email. BE vẫn kiểm lại khi bổ nhiệm. Không giả định `headUserId` là ID người để gọi API hồ sơ gia phả.
- Đổi người giữ chức danh làm hồ sơ kế nhiệm đang mở cùng chi mất hiệu lực và thu hồi chỉ định cũ. Không gọi API bổ nhiệm chỉ để cập nhật tên/mô tả chi.
- API hiện yêu cầu ứng viên cụ thể; không có lệnh bỏ trống trưởng chi bằng `candidateUserId:null`.

Kế nhiệm dự phòng của chi dùng designation/request có `branchId` theo [hợp đồng chuyển giao quyền](clan-succession-api.md). Đây là luồng khác với thao tác chủ dòng họ bổ nhiệm trực tiếp; kết quả của kế nhiệm chi vẫn chỉ đổi chức danh.

## 8. Lỗi và cách xử lý

Ví dụ lỗi nghiệp vụ:

```json
{
  "status": 409,
  "message": "Branch operation conflicts with the current genealogy",
  "errorCode": "VERSION_CONFLICT",
  "timestamp": "2026-12-09T12:00:00"
}
```

Không phải mọi lỗi validation/xác thực đều có `errorCode` hoặc `data`. Luôn xử lý được theo HTTP status và thông báo dự phòng.

| HTTP / errorCode | FE xử lý |
| --- | --- |
| 400 | Kiểm tra field/query, ID dạng số, enum, độ dài và giới hạn page/depth; không tự gửi lại |
| 401 | Xử lý đăng nhập/refresh theo HTTP client chung; xóa dữ liệu nếu phiên kết thúc |
| 403 | Dừng thao tác ghi, làm mới ngữ cảnh quyền; không coi manager/trưởng chi là owner |
| 404 | Cây/chi/người không tồn tại hoặc không còn được phép đọc; bỏ dữ liệu cũ tương ứng, không hiển thị lại từ cache |
| 409 `VERSION_CONFLICT` | Khi ghi: đọc chi tiết mới và đối chiếu bản nháp. Khi tải tiếp: bỏ cursor/slice cũ, tải tổng quan mới; không tự thay version rồi tiếp tục cursor cũ |
| 409 `BRANCH_CYCLE` | Chi không được tự làm cha hoặc tạo vòng lặp |
| 409 `BRANCH_ROOT_ALREADY_USED` | Người đã neo chi khác, kể cả chi ARCHIVED; chọn/bỏ gốc khác |
| 409 `BRANCH_ROOT_NOT_DESCENDANT` | Gốc chi con không có đường cha/mẹ–con ACCEPTED từ gốc chi cha; kiểm dữ kiện hoặc bỏ phân cấp |
| 409 `BRANCH_PARENT_ARCHIVED` | Lưu trữ con trước cha; khôi phục cha trước con |
| 409 `BRANCH_NOT_EXPANDABLE` | Chi đã ARCHIVED hoặc chưa có gốc; tải lại chi tiết/tổng quan |
| 409 `BRANCH_LIMIT_REACHED` | Cây đạt giới hạn 1.000 bản ghi chi, tính cả chi ARCHIVED/chưa neo |
| 409 `BRANCH_GRAPH_LIMIT_REACHED` | Nguồn graph vượt giới hạn để kiểm tra cấu trúc; giảm depth của canvas không giải quyết được lỗi kiểm tra này |
| 409 `BRANCH_ROOT_IN_USE` khi merge người | Một đầu merge đang neo chi; chủ dòng họ đổi/bỏ điểm neo trước rồi preview lại |
| 409 `TREE_IN_USE` khi xóa cây | Cây còn chi, kể cả chi lưu trữ; không có xóa cứng chi trong contract hiện tại |

## 9. Checklist tích hợp FE

- Tạo chi tại một người → tổng quan giữ người đó, thu gọn hậu duệ; mở chi → hiện hậu duệ và dừng tại chi tiếp theo.
- Mở chi lồng nhau rồi thu gọn cha → bỏ đúng slice, không nhân đôi người/cạnh hoặc mất node còn dùng ở slice khác.
- Hai response khác `graph.version`, đổi cây khi request đang chạy, hoặc thu gọn trước khi request mở trả về → response cũ không được ghép vào canvas mới.
- Chi chưa neo không có marker; chi ARCHIVED vẫn đọc/quản lý được theo quyền nhưng không mở được bằng `/graph` của chi.
- PATCH bỏ qua/null có hành vi khác nhau; không gửi field đọc; 409 không tự ghi đè bản mới.
- Thành viên/manager chỉ được đọc theo quyền; dữ liệu bị ẩn và count phân trang không bị khôi phục từ cache.
- Bổ nhiệm dùng `User.id` và `leadershipVersion`, xử lý body rỗng 204, đọc lại `managementEnabled` trước khi hiện thao tác sửa cây.
- `hasMore`, `limitReached` và `completeness` hiển thị đúng phạm vi, không báo “đã tải toàn bộ cây” chỉ vì `SCOPE_COMPLETE`.
- Mở tiếp một người nhiều trang: giữ mọi cạnh, không nhân đôi node; cursor 0 hoạt động; null kết thúc đúng người/kind.
- Người con đã có qua cha/mẹ khác vẫn nhận đủ cạnh còn thiếu; root pagination không bỏ gốc rời nhau.
- Lưu trữ người ở giữa tuyến: nút nối và hậu duệ vẫn hiện, dữ kiện riêng của người đó được che; gốc chi lưu trữ theo đúng quyền; khôi phục rồi tải lại version mới.
- Cursor cũ gặp 409 phải bỏ cả slice/cursor; request bị thu hồi quyền không khôi phục dữ liệu từ cache.

## 10. Trạng thái triển khai và nguồn đối chiếu

Đợt 10/12 bổ sung BE mở tiếp theo người, root cursor, continuation và truy vấn phạm vi; chưa triển khai UI. Migration tạo chi là legacy V44 / fresh V40 / local-fresh V41; chức danh là legacy V45 / fresh V41 / local-fresh V42; index truy vấn mới là legacy V47 / fresh V43 / local-fresh V44. Trước khi FE dùng DTO mới, triển khai BE và schema theo đúng lineage. Chưa áp migration lên DB vận hành trong đợt này.

Đã đối chiếu với:

- [FamilyBranchController](../src/main/java/com/company/project/module/familytree/controller/FamilyBranchController.java)
- [BranchInput](../src/main/java/com/company/project/module/familytree/validator/BranchInput.java)
- [FamilyBranchServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyBranchServiceImpl.java)
- [BranchGraphReader](../src/main/java/com/company/project/module/familytree/support/BranchGraphReader.java)
- [BranchGraphRepository](../src/main/java/com/company/project/module/familytree/repository/BranchGraphRepository.java)
- [FamilyGraphResponse](../src/main/java/com/company/project/module/familytree/dto/response/FamilyGraphResponse.java)
- [FamilyBranchIntegrationTest](../src/test/java/com/company/project/module/familytree/controller/FamilyBranchIntegrationTest.java)
- [BranchGraphContinuationIntegrationTest](../src/test/java/com/company/project/module/familytree/controller/BranchGraphContinuationIntegrationTest.java)
- [SuccessionController](../src/main/java/com/company/project/module/clan/controller/SuccessionController.java)

Tham khảo thêm [hợp đồng hồ sơ dòng họ và chi](clan-heritage-and-tree-branches-api.md), [chuyển giao quyền dự phòng](clan-succession-api.md). Kết quả kiểm thử BE ghi ở `memory.md`.

## 11. Quyền trưởng chi, sự kiện và thông báo trong chi

Các ví dụ dùng `B = /api/v1/family-trees/{treeId}/branches/{branchId}` và `E = /api/v1/clans/{clanId}/events`. Gửi Bearer token và `Content-Type: application/json` cho các lệnh có body. Đọc kết quả trong `data`.

### Bật quyền và sửa gia phả

Sau khi bổ nhiệm, chủ dòng họ đọc `GET B` rồi gọi `PUT B/management` với `{"expectedVersion":3,"enabled":true}`. Dùng **`version` của chi**. BE trả 200 và chi đã cập nhật. Gửi `enabled:false` để thu hồi. Bổ nhiệm hoặc kế nhiệm, đổi gốc hoặc lưu trữ/khôi phục chi đều tắt quyền. FE làm mới `version`, `leadershipVersion`, `headUserId` và `managementEnabled` sau các thao tác này. Mặc định quyền tắt cho cả chi cũ và chi mới.

FE có thể hiện nút sửa cho `headUserId` đang đăng nhập khi chi `ACTIVE` và `managementEnabled=true`. BE còn kiểm tra tài khoản và membership đang hoạt động, gốc chi hợp lệ và từng hồ sơ. Từ hồ sơ đích, BE lần ngược các quan hệ cha/mẹ–con `ACCEPTED` trong cùng cây đến gốc chi gần nhất trên từng đường. Hồ sơ phải thuộc đúng một chi và có đường nối mà thành viên được xem. Gốc chi con thuộc chi con. Phối ngẫu chỉ xuất hiện trên canvas không vì thế được tính vào chi. Nút đã lưu trữ có thể nối đến hậu duệ và chỉ được đọc.

| Thao tác | API | Payload và kết quả |
|---|---|---|
| Thêm người con vào chi | `POST B/members` | Ví dụ dưới đây. Trả 201 kèm hồ sơ mới. Tạo hồ sơ và các cạnh cha/mẹ cùng transaction, áp hạn mức người của dòng họ. |
| Sửa hồ sơ | `PATCH B/members/{memberId}` | Ví dụ `{"expectedVersion":2,"fullName":"Nguyễn Văn Minh"}`. Dùng version hồ sơ. Trả 200 kèm hồ sơ sau sửa. |
| Thêm quan hệ | `POST B/relationships` | Body như API quan hệ của cây (`fromMemberId`, `toMemberId`, `relationshipType`, `sourceNote` và dữ kiện theo loại). Trả 201 kèm quan hệ. BE kiểm tra cả `otherParentId` nếu có. |
| Sửa dữ kiện quan hệ | `PATCH B/relationships/{relationshipId}` | Ví dụ `{"expectedVersion":0,"sourceNote":"Đã đối chiếu sổ họ"}`. Dùng version quan hệ. Trả 200. Đổi đầu mút, loại hoặc trạng thái quan hệ cần chủ dòng họ xử lý. |

Ví dụ thêm con nuôi. Lấy `expectedTreeVersion` từ cây hiện tại, `member.familyTreeId` phải trùng cây trên URL.

```json
{
  "expectedTreeVersion": 12,
  "member": {"familyTreeId": 5, "fullName": "Nguyễn An"},
  "parentMemberId": 27,
  "parentageKind": "ADOPTIVE",
  "parentRole": "UNSPECIFIED",
  "sourceNote": "Gia đình xác nhận theo sổ họ"
}
```

Với `BIOLOGICAL`, gửi thêm `otherParentId` theo quy tắc cha mẹ ruột của cây. Cả hai cha mẹ phải thuộc phạm vi cho phép và có quan hệ phối ngẫu đã xác nhận. Nếu một người chỉ xuất hiện làm phối ngẫu ngoài phạm vi, chuyển yêu cầu cho chủ dòng họ. Sửa xong thì tải lại graph và bỏ cursor cũ. Khi gặp 409, đọc lại đúng loại version và cho người dùng đối chiếu trước khi gửi lại. Với 403, làm mới quyền, với 404, bỏ dữ liệu đã giữ trong cache.

### Tạo sự kiện và chọn người nhận

1. `POST E` với `{"branchId":7,"name":"Họp chi tháng 12","startTime":"2026-12-20T09:00:00"}` tạo bản nháp, trả 201. Giờ địa phương theo `Asia/Ho_Chi_Minh`. FE phải gửi `branchId` khi tạo từ màn hình chi. Bỏ trường này là yêu cầu tạo sự kiện toàn dòng họ, cần quyền tương ứng. `branchId` được cố định sau khi tạo.
2. `GET E?branchId=7&page=0&size=20` để lấy danh sách có phân trang. `GET E/{eventId}` lấy chi tiết và `version`. Trưởng chi được cấp quyền xem bản nháp của chi mình. Người thuộc chi xem sự kiện đã công bố hoặc đã hủy. Chủ dòng họ và `CLAN_MANAGER` giữ quyền sự kiện cấp dòng họ. Sự kiện riêng của chi không dùng làm sự kiện công khai trên website.
3. `PATCH E/{eventId}` để sửa, `POST E/{eventId}/publish` để công bố, `POST E/{eventId}/cancel` để hủy sự kiện đã công bố. Cả ba thao tác dùng `expectedVersion` của sự kiện. Có thể gửi `relatedMemberId` thuộc chi hoặc `responsibleUserId` hợp lệ khi tạo/sửa. Công bố và gửi thông báo là hai thao tác riêng.
4. Để gửi thông báo trong ứng dụng, gọi `POST E/{eventId}/announcements` sau khi công bố. Ví dụ `{"expectedEventVersion":1,"idempotencyKey":"notice-7-20261220"}`. HTTP 200 trả `notificationRuleId`, `eventId`, `eventVersion`, `idempotencyKey`, `queuedAt`. FE hiển thị **đã xếp hàng**. Khi thử lại vì mất mạng, dùng nguyên key và phiên bản. Cùng key với phiên bản khác trả 409. Key dài 8–100 ký tự chữ, số, `_` hoặc `-`.
5. Để đặt nhắc trước giờ, gọi `POST E/{eventId}/notification-rules` với `{"name":"Nhắc họp chi","channel":"IN_APP","triggerBeforeMinutes":60,"enabled":true,"expectedEventVersion":1}`. `GET` cùng đường dẫn để xem quy tắc, `PUT .../notification-rules/{ruleId}` để sửa với thêm `expectedVersion` của quy tắc.

Khi gửi ngay, BE chốt danh sách người nhận trong transaction xếp hàng. Người mới gia nhập sau đó không nhận lại thông báo cũ. Tài khoản và membership phải `ACTIVE`, có liên kết `CONFIRMED` đến hồ sơ còn hiệu lực thuộc đúng một chi, và bật nhận thông báo cho loại sự kiện. Chủ họ, trưởng chi và người tổ chức cũng cần thỏa các điều kiện này để nhận. FE không gửi danh sách tài khoản. Worker kiểm tra lại quyền và tùy chọn lúc phát, bỏ thông báo đang chờ nếu sự kiện đã đổi phiên bản hoặc bị hủy. Thông báo gửi ngay được xử lý trong cửa sổ 24 giờ với `app.event-reminders.enabled=true`. Hộp thư dùng `GET /api/v1/notifications?page=0&size=20`, đánh dấu đã đọc bằng `POST /api/v1/notifications/{notificationId}/read` (204).

Migration cho tính năng này là **V48** cho canonical/committee/local-donation, **V44** cho fresh-upgrades và **V45** cho local-donation-fresh-upgrades.


## 12. Album theo chi (11/12/2026)

Album là phân loại trong cùng dòng họ, không mở thêm quyền media của trưởng chi.
Xem [hợp đồng album theo chi và quyền đọc tư liệu](media-branch-fe-api.md): `branchId` khi tạo,
`PUT /clans/{clanId}/media-albums/{albumId}/branch` để gán/gỡ,
`GET /clans/{clanId}/media-albums?branchId=...` hoặc `unassigned=true` để lọc.
Chi lưu trữ giữ album; album cũ chưa phân chi. Tư liệu vẫn chịu quyền hồ sơ liên quan.
