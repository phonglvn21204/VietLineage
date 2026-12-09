# Tích hợp FE — Chi trên cây gia phả

Đối chiếu controller, DTO, validator, service và projector hiện tại ngày **09/12/2026**. Các ví dụ dùng ID giả. Phạm vi tài liệu: quản lý chi và hiển thị thu gọn/mở rộng trong ứng dụng đã đăng nhập.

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
| Trưởng chi tự sửa cây/quản lý chi | Chức danh không tự cấp các quyền này |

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

Không có DELETE chi hoặc endpoint ghi trạng thái mở/đóng canvas. Lưu trữ/khôi phục dùng PATCH; mở/đóng là trạng thái xem của FE.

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
| `BranchGraphResponse.graph.version` | So sánh độ nhất quán trước khi ghép các slice canvas của cùng cây |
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

Query khác allowlist bị từ chối 400, gồm `includeArchived`, `direction`, `page`, `size` trên endpoint graph. Graph không dùng phân trang hay cursor.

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
  ]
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

Edge dùng DTO hiện có: `id`, `version`, `fromMemberId`, `toMemberId`, `type`, `kind`, `role`, `partnershipState`, `episode`, `assertedGenerations`, `validFrom`, `validUntil`. `kind`, `role` và thông tin phối ngẫu có thể null tùy loại cạnh; giữ renderer quan hệ hiện có, không coi mọi edge là cha/mẹ–con. `validFrom`/`validUntil` là object nullable gồm `calendar`, `precision`, `qualifier`, `earliest`, `latest`; không phải một chuỗi ngày đơn.

Hành vi BE:

- Tổng quan giữ người gốc của chi ACTIVE rồi dừng duyệt hậu duệ tại đó.
- Mở chi duyệt hậu duệ từ gốc chi và dừng khi gặp gốc chi ACTIVE khác, kể cả chi không được gán `parentBranchId` dưới chi đang mở.
- Phối ngẫu trực tiếp được thêm làm ngữ cảnh; BE không đi tiếp lên cha mẹ hay sang gia đình khác qua phối ngẫu đó.
- Chỉ dùng hồ sơ/quan hệ được phép đọc và quan hệ ACCEPTED trong cùng cây. Hồ sơ không còn khả dụng không làm cầu nối.
- `collapsed` nói về trạng thái của marker trong **response đó**. `expandable` cho biết còn con trực tiếp chưa nằm trong tập node đã chọn; không phải số hậu duệ hoặc quyền sửa chi.
- `SCOPE_COMPLETE` vẫn có thể đi cùng `hasMore=true`: slice đủ trong phạm vi hiện tại nhưng còn chi thu gọn hoặc giới hạn độ sâu. Không coi đây là toàn bộ cây.
- Khi `limitReached=true`, hiển thị trạng thái tải giới hạn; không suy ra người/cạnh vắng mặt đã bị xóa. Có thể tăng giới hạn trong mức cho phép hoặc lấy tổng quan tại một focus cụ thể.

## 6. Luồng FE đề xuất

### Mở màn hình và mở/thu gọn chi

1. Lấy cây đang xem để biết `treeId`/`clanId`, tải tổng quan `/branch-graph`; sidebar tải `/branches?status=ACTIVE` theo trang riêng.
2. Vẽ `graph.nodes` và `graph.edges`. Gắn badge chi vào node có `id === marker.rootMemberId`, dùng `marker.name` làm nhãn.
3. Khi bấm mở marker có `expandable=true`, tải `/branches/{branchId}/graph`. Giữ tổng quan hiện tại để còn thấy tổ tiên và các chi khác.
4. Chỉ ghép khi `treeId` và `graph.version` của response mới khớp tổng quan đang hiển thị. Lệch version: bỏ các slice cũ, tải lại tổng quan và chỉ mở lại chi nếu còn hợp lệ. Không trộn node/cạnh từ hai phiên bản cây.
5. Lưu từng slice theo `branchId`; dựng canvas bằng hợp nhất node theo `node.id`, edge theo `edge.id`. Không nối trùng người bằng tên và không tự thêm edge từ phân cấp chi.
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
| 409 `VERSION_CONFLICT` | GET chi tiết mới; đối chiếu trước khi gửi lại bản nháp |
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
- Bổ nhiệm dùng `User.id` và `leadershipVersion`, xử lý body rỗng 204, không bật quyền sửa cây cho trưởng chi.
- `hasMore`, `limitReached` và `completeness` hiển thị đúng phạm vi, không báo “đã tải toàn bộ cây” chỉ vì `SCOPE_COMPLETE`.

## 10. Trạng thái triển khai và nguồn đối chiếu

Tài liệu này mô tả code BE hiện có, không thêm endpoint hoặc triển khai UI. Migration nhánh branch là legacy V44 / fresh V40 / local-fresh V41; các field chức danh được thêm ở kế nhiệm legacy V45 / fresh V41 / local-fresh V42. Trước khi FE dùng đủ DTO mới, BE và schema phải đồng bộ đúng lịch sử. Phiên triển khai BE trước chưa áp migration lên DB đang dùng; lượt cập nhật tài liệu này không kiểm tra lại DB đang chạy.

Đã đối chiếu với:

- [FamilyBranchController](../src/main/java/com/company/project/module/familytree/controller/FamilyBranchController.java)
- [BranchInput](../src/main/java/com/company/project/module/familytree/validator/BranchInput.java)
- [FamilyBranchServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyBranchServiceImpl.java)
- [BranchGraphProjector](../src/main/java/com/company/project/module/familytree/support/BranchGraphProjector.java)
- [FamilyGraphResponse](../src/main/java/com/company/project/module/familytree/dto/response/FamilyGraphResponse.java)
- [FamilyBranchIntegrationTest](../src/test/java/com/company/project/module/familytree/controller/FamilyBranchIntegrationTest.java)
- [SuccessionController](../src/main/java/com/company/project/module/clan/controller/SuccessionController.java)

Tham khảo thêm [hợp đồng hồ sơ dòng họ và chi](clan-heritage-and-tree-branches-api.md), [chuyển giao quyền dự phòng](clan-succession-api.md). Kết quả build/runtime gần nhất ghi ở `memory.md`; lượt cập nhật tài liệu này chỉ đối chiếu source và kiểm tra ví dụ, không chạy lại Maven hoặc smoke UI.
