# BE — Nhập cây/chi giữa hai dòng họ

Base: `/api/v1/genealogy-imports`. Các endpoint yêu cầu Bearer token, trả `ApiResponse<T>`; dữ liệu nằm trong `data`. Không thay đổi FE trong đợt này.

## Chính sách đã triển khai

- B gửi gia phả sang A; A tiếp tục quản trị phần gia phả sau nhập. Chỉ chủ hiện tại của hai dòng họ tham gia; Manager, membership hoặc `TREE_NAVIGATION_LINK` không cấp quyền nhập.
- Phạm vi là toàn bộ một cây hoặc một chi, các chi con, hậu duệ qua quan hệ `ACCEPTED PARENT_CHILD` và phối ngẫu trực tiếp làm ngữ cảnh. Không đi tiếp sang gia đình của phối ngẫu. Đọc toàn bộ dữ liệu trong DB, không dùng slice đang hiển thị trên UI.
- B chốt danh sách ID người, quan hệ nội bộ và chi ở thời điểm cấp chia sẻ. Thay đổi danh sách này yêu cầu B chia sẻ lại. Các dữ kiện trong những trường đã cấp được đọc lại khi đối chiếu; thay đổi dữ liệu làm xác nhận cũ mất hiệu lực.
- A chọn cây nhận, gốc chi hiển thị và điểm nối nguồn gốc. Hai điểm này độc lập. Thiếu các đời trung gian dùng `UNRESOLVED`, không tạo người/quan hệ giả.
- Cặp trùng được quyết định thủ công. Hồ sơ dùng lại giữ ID ở A; hồ sơ mới nhận ID mới. Mỗi nguồn chỉ ánh xạ tới một hồ sơ, mỗi hồ sơ đích chỉ được dùng một lần trong một kế hoạch.
- Phần nguồn đã nhập được lưu trữ, có `importedToTreeId`, giữ lịch sử và không được khôi phục/sửa gia phả thông thường. Quy trình xóa định danh hiện có vẫn được áp dụng. Phần B còn lại tiếp tục hoạt động.
- Tài khoản đăng nhập, membership, liên kết tài khoản, chức danh và quyền không được tự sao chép. Chủ B không được tự cấp admin ở A; chủ A giữ nguyên.
- Media/file riêng, sự kiện, website, thu chi, chứng từ, hoàn tiền và gói dịch vụ giữ nguyên ở nguồn. Không đổi hàng loạt `clanId`. Tư liệu được chọn chỉ sao chép metadata đã chia sẻ, không sao chép file, khóa kho riêng, người kiểm chứng hoặc trạng thái đã xác minh.
- Tên gọi khác chỉ được sao chép nếu trường `names` được chia sẻ/chọn giữ. Không lấy ảnh đại diện của B sang A. Mức đời khai báo từ B không được chép sang; quan hệ đã xác nhận là cơ sở suy quan hệ/đời. Thiếu nguồn gốc vẫn giữ chưa xác định.

## Trạng thái và quyền

`INVITED → REVIEW → COMPLETED`, hoặc `INVITED/REVIEW → CANCELLED`.

| Endpoint | Người gọi | Nội dung |
| --- | --- | --- |
| `POST /` | Chủ B | Tạo đề nghị và phạm vi chia sẻ nguồn; HTTP 201 |
| `GET /?clanId=&page=0&size=20` | Chủ clan được hỏi | Hộp đề nghị gửi/nhận, trang tóm tắt |
| `GET /{id}` | Chủ A/B | Đọc đề nghị và dữ liệu đã cho phép đối chiếu |
| `POST /{id}/accept` | Chủ A | Tiếp nhận lời mời, chưa nhập dữ liệu |
| `PUT /{id}/disclosure` | Chủ phía `side` | Thay toàn bộ phạm vi/trường/tư liệu được chia sẻ |
| `GET /{id}/candidates` | Chủ A | Các cặp trùng tên để A chọn thêm hồ sơ cho phép đối chiếu |
| `PUT /{id}/plan` | Chủ A | Thay toàn bộ kế hoạch, B xem và xác nhận hoặc hủy |
| `POST /{id}/preview` | Chủ A/B | Kiểm tra và phát hành hash bản xem trước |
| `POST /{id}/confirm` | Chủ phía `side` | Xác nhận đúng hash |
| `POST /{id}/execute` | Chủ A | Thực hiện sau hai xác nhận |
| `GET /{id}/result` | Chủ A/B | Đọc cùng wrapper đề nghị; kết quả ở `data.result` |
| `POST /{id}/cancel` | Chủ A/B hiện tại | Hủy đề nghị chưa hoàn tất |

`page` từ 0; `size` 1–100. Trang trả `content, pageNumber, pageSize, totalElements, totalPages, last`, sắp xếp ID giảm dần. Đây là hộp đề nghị của tính năng; không dùng hộp thông báo sự kiện và không gửi email. Trang chỉ trả tóm tắt, không trả manifest/plan/result; cần mở chi tiết để kiểm lại xác nhận và quyền hiện hành.

Mọi lệnh ghi trừ tạo mới phải có `expectedVersion` số nguyên không âm. Dùng `version` vừa trả về cho lệnh kế tiếp, kể cả sau preview/xác nhận. ID phải là số nguyên dương, không gửi chuỗi số. Payload/query ngoài allowlist bị từ chối. Không gọi execute chỉ dựa vào bản preview đã lưu ở FE.

## 1. B gửi đề nghị

```http
POST /api/v1/genealogy-imports
```

```json
{
  "sourceTreeId": 20,
  "sourceBranchId": 200,
  "targetClanId": 1,
  "fields": ["fullName", "birthDate", "lifeStatus"],
  "evidenceIds": [9001],
  "excludedMemberIds": []
}
```

Bỏ `sourceBranchId` hoặc gửi null để chọn toàn cây. Các phần tử `excludedMemberIds` phải thuộc phạm vi tính từ cây/chi, dùng để loại hồ sơ không được phép chia sẻ hoặc phần đã nhập trước đó; không tự loại mâu thuẫn. Gốc của chi cần nhập phải còn trong phạm vi; chi nguồn không có gốc không thể dùng làm điểm chọn chi. Các chi con chưa biết gốc vẫn được thống kê.

Trường được phép: `fullName, gender, birthDate, deathDate, deathAnniversary, lifeStatus, unknownName, biography, hometown, names`. Luôn có `fullName`. Trường ngày dùng cùng kiểu `GenealogyDate` của API hồ sơ; preview trả đúng dữ liệu đã chuẩn hóa. Không có quyền đọc toàn cây B hoặc quyền thành viên A/B phát sinh từ lời mời.

Tư liệu phải thuộc người được chia sẻ. Cấp `evidenceIds` đồng nghĩa cho phép đối chiếu title/description/sourceType/sourceUrl của những tư liệu đó; không mở file riêng. Chuẩn bị tư liệu bằng API SourceEvidence hiện có.

## 2. A tiếp nhận và cấp phạm vi đích

```http
POST /api/v1/genealogy-imports/123/accept
```

```json
{"expectedVersion": 0}
```

```http
PUT /api/v1/genealogy-imports/123/disclosure
```

```json
{
  "expectedVersion": 1,
  "side": "TARGET",
  "targetTreeId": 10,
  "fields": ["fullName", "birthDate", "lifeStatus"],
  "memberIds": [1001],
  "evidenceIds": []
}
```

`memberIds` là danh sách cụ thể ở cây đích mà A cho B đối chiếu, không phải toàn bộ cây A. Nếu dùng lại hồ sơ thì A phải cấp ít nhất những trường đang được chia sẻ từ B. A có thể dùng `/candidates` để tìm cặp tên trùng chưa chia sẻ; B chỉ nhận blocker tổng quát cho các cặp ngoài phạm vi, không nhận ID/tên riêng của A.

B đổi chia sẻ bằng cùng endpoint với `side: SOURCE`, `fields`, `evidenceIds`, `excludedMemberIds`; không gửi `targetTreeId/memberIds`. B đổi phạm vi sẽ xóa cấp chia sẻ đích và kế hoạch cũ, A phải chọn lại. Bất kỳ thay đổi disclosure nào cũng xóa kế hoạch và hai xác nhận.

Nếu danh sách nguồn thay đổi sau khi gửi đề nghị, chi tiết/preview trả 409 `IMPORT_SOURCE_SCOPE_CHANGED`. B lấy version từ trang tóm tắt và PUT lại disclosure nguồn; không tự mở quyền xem người/quan hệ/chi mới.

## 3. A lập kế hoạch

```http
PUT /api/v1/genealogy-imports/123/plan
```

```json
{
  "expectedVersion": 2,
  "members": [
    {
      "sourceId": 2001,
      "targetId": 1001,
      "fields": {
        "fullName": {"take": "TARGET"},
        "birthDate": {"take": "TARGET"},
        "lifeStatus": {"take": "TARGET"}
      }
    },
    {"sourceId": 2002}
  ],
  "distinctPairs": [],
  "connection": {
    "type": "SAME_PERSON",
    "sourceId": 2001,
    "targetId": 1001,
    "evidenceIds": [9001]
  },
  "branch": {
    "rootSourceMemberId": 2001,
    "existingBranchId": 100
  },
  "visibility": "MEMBERS_ONLY",
  "dependencies": {
    "memberships": "KEEP_SOURCE",
    "accountLinks": "KEEP_SOURCE",
    "media": "KEEP_SOURCE",
    "events": "KEEP_SOURCE",
    "website": "KEEP_SOURCE",
    "finance": "KEEP_SOURCE",
    "subscriptions": "KEEP_SOURCE",
    "boundaryRelationships": "KEEP_SOURCE"
  }
}
```

Ví dụ yêu cầu cây B có đúng hai người trong phạm vi, người 2001 trùng 1001 và người 1001 đã neo chi 100 ở A. `members` phải quyết định cho mọi hồ sơ nguồn. Hồ sơ mới không có `targetId`, chỉ lấy trường B cho chia sẻ; không tạo ra người ngoài danh sách. Thiếu dữ kiện bắt buộc hoặc dữ kiện không hợp lệ sẽ chặn preview.

Với mỗi hồ sơ dùng lại:

- Mỗi trường được chia sẻ có quyết định `take: SOURCE/TARGET`. Không gửi trường chưa cấp.
- Nếu `SOURCE` thay đổi dữ kiện đích, phải có `evidenceIds` đã cấp cho đối chiếu; có thể ghi `reason`. Không hỗ trợ ghi đè bằng giá trị tùy ý.
- Cần `identityEvidenceIds` và `identityReason` xác nhận cùng người. Riêng cặp neo `SAME_PERSON` có bằng chứng tại `connection` đáp ứng yêu cầu này.
- Cặp tên trùng nhưng là hai người khác nhau: thêm `distinctPairs: [{"sourceId": 2002, "targetId": 1002, "reason": "..."}]`. Không tự gộp theo tên. Gợi ý hiện dùng tên chuẩn hóa trùng chính xác; hai chủ vẫn cần đối chiếu thực tế.

Ba kiểu `connection`:

| type | Ý nghĩa và trường cần có |
| --- | --- |
| `SAME_PERSON` | `sourceId` phải được dùng lại đúng `targetId`; cần `evidenceIds` |
| `PARENT_CHILD` | `targetId` là cha/mẹ, `sourceId` là con; cần `kind: BIOLOGICAL/ADOPTIVE/LEGAL`, `role: FATHER/MOTHER/UNSPECIFIED` và `evidenceIds`; quan hệ phi sinh học nhận episode ổn định theo đề nghị |
| `UNRESOLVED` | `sourceId/targetId` nằm trong phạm vi, `note` nêu phần chưa rõ; không tạo quan hệ nối |

`branch.rootSourceMemberId` độc lập với `connection.sourceId`. Tạo chi mới: gửi `name` và tùy chọn `parentBranchId`. Nếu gốc đã neo chi A, phải chọn đúng `existingBranchId`; không tạo chi trùng gốc. Chi đã tồn tại giữ nguyên vị trí, tên và quyền; không dùng import để chuyển chi đó sang cha khác. Chi con có gốc trùng được dùng lại; chi khác được tạo và giữ cấu trúc cha/con trong phạm vi, trạng thái lưu trữ được giữ. Không sao chép người giữ chức trưởng chi.

`visibility` chỉ nhận `RESTRICTED` hoặc `MEMBERS_ONLY`, áp dụng cho hồ sơ mới/quan hệ mới. Hồ sơ dùng lại giữ mức riêng tư ở A. Chi hiển thị dùng API [branch hiện có](family-branches-fe-api.md).

Tám quyết định dependency trong ví dụ là bắt buộc; đợt này chỉ hỗ trợ `KEEP_SOURCE`. Quan hệ vượt phạm vi được thống kê, giữ ở B, không tự tạo đầu mút bị thiếu ở A.

## 4. Preview và hai xác nhận

```http
POST /api/v1/genealogy-imports/123/preview
```

```json
{"expectedVersion": 3}
```

`data` trả:

- `importId, version, hash, executable, blockers`.
- `sourcePeople, newPeople, reusedPeople, relationships, branches, evidence` và `targetPeople/memberLimit`. `evidence` tính tư liệu được cấp đối chiếu ở cả hai bên; chỉ tư liệu nguồn được sao chép metadata.
- `comparison.source/target`: dữ kiện đã cấp; `evidence`: metadata đã cấp; `duplicatePairs`: các cặp nghi trùng trong phạm vi.
- `projection.members`: sourceId, targetId dự kiến, visibility và profile đã chọn; `relationships` có hai đầu mút, type, parentageKind/parentRole, episode, ngày và visibility; `branches` và `generationPolicy`. ID âm chỉ là ID tạm của hồ sơ mới trong preview, không dùng để gọi API hồ sơ.
- `dependencies`: số bản ghi phụ thuộc theo loại và số quan hệ vượt phạm vi. Nội dung riêng của đề xuất, sự kiện, tài khoản hoặc thu chi không được chia sẻ theo đó.

Preview kiểm cả cấu trúc đích sau nhập: vòng tổ tiên, cha/mẹ ruột xung đột, quan hệ trùng khác dữ kiện, ngày tháng, thứ tự anh em (kể cả dữ liệu A sẵn có), gốc chi/chi cha, hồ sơ không khả dụng và hạn mức người của A. Cặp trùng, quyết định trường hay bằng chứng còn thiếu đều chặn execute.

Mốc kết thúc sự kiện và ngày kết thúc chức vụ hội đồng được đối chiếu bằng giờ/ngày nghiệp vụ Việt Nam (`BusinessTime.nowVietnam`), kể cả khi JVM chạy UTC.

Các tham chiếu cần giải quyết trước gồm đề xuất sửa DRAFT/PENDING, yêu cầu riêng tư chưa hoàn tất, thủy tổ đang tham chiếu ở hồ sơ dòng họ B, chức vụ hội đồng còn hiệu lực, sự kiện nguồn chưa kết thúc/chưa hủy và link điều hướng còn hiệu lực. Đề xuất/riêng tư ở hồ sơ đích được đối chiếu cũng được kiểm. Dữ liệu lịch sử được giữ tại nguồn. Nếu website A đang xuất bản cây nhận và việc nhập có thể mở dữ kiện, preview chặn; A phải bỏ cây khỏi lựa chọn xuất bản hoặc xử lý chia sẻ trước.

Hai chủ lần lượt gửi, luôn lấy version mới nhất:

```http
POST /api/v1/genealogy-imports/123/confirm
```

```json
{"expectedVersion": 4, "side": "SOURCE", "previewHash": "<hash từ preview>"}
```

A gửi tương tự với `side: TARGET` và version vừa cập nhật. Preview không bị chặn là điều kiện xác nhận; hai bên phải xác nhận đúng cùng một hash. Mỗi lần đổi plan/disclosure hoặc dữ liệu liên quan thay đổi thì cần preview và xác nhận lại. Đổi chủ, kể cả đổi đi rồi đổi lại, làm đề nghị cũ không còn thẩm quyền; hủy và tạo đề nghị mới.

## 5. Execute và kết quả

```http
POST /api/v1/genealogy-imports/123/execute
```

```json
{"expectedVersion": 6, "previewHash": "<cùng hash hai bên đã xác nhận>"}
```

Trong một transaction, BE khóa hai clan theo thứ tự cố định, đọc lại chủ/epoch/phiên bản, kiểm lại dữ liệu/quota/cấu trúc, ghi người–quan hệ–chi–tư liệu được chọn, lưu ánh xạ và lưu trữ nguồn. Mọi lỗi làm rollback. Hai yêu cầu execute đồng thời hoặc gửi lại sau thành công trả cùng kết quả, không tạo thêm người/chi/tư liệu. Replay `COMPLETED` không bắt buộc version/hash cũ còn khớp, nhưng vẫn kiểm quyền chủ hiện tại.

`data.result`:

```json
{
  "targetTreeId": 10,
  "branchId": 100,
  "newPeople": 1,
  "reusedPeople": 1,
  "mappings": [
    {"kind": "MEMBER", "sourceId": 2001, "targetId": 1001, "sourceVersion": 0},
    {"kind": "MEMBER", "sourceId": 2002, "targetId": 3010, "sourceVersion": 0}
  ]
}
```

Kind có thể là `MEMBER, RELATIONSHIP, BRANCH, EVIDENCE, ORDER, NAME`; chỉ xuất hiện khi có đối tượng tương ứng. DB lưu provenance cho từng ánh xạ, gồm lựa chọn trường/minh chứng và ID/phiên bản nguồn; receipt trả các ID và phiên bản, không lưu/hiện snapshot tên, ngày sinh hoặc file riêng. Sau hoàn tất/hủy/đổi chủ, API không mở tiếp manifest/plan riêng đã chia sẻ. Kết quả hoàn tất vẫn có thể được chủ hiện tại đọc lại.

FE dùng `targetTreeId/branchId` để tải lại tree/branch graph; bỏ slice và version cây cũ. Dùng ánh xạ `MEMBER` để chuyển focus. B đọc `importedToTreeId` trên hồ sơ nguồn để dẫn tới nơi quản lý tiếp, trong phạm vi quyền xem A của người dùng; marker không tự cấp quyền xem A.

Hủy: `POST /{id}/cancel` với `{"expectedVersion": 7, "reason": "..."}`. Không có API hoàn tác import đã hoàn tất hoặc xóa lịch sử.

## Lỗi, giới hạn và migration

Các mã 409 cần FE xử lý: `VERSION_CONFLICT`, `IMPORT_PREVIEW_STALE`, `IMPORT_PREVIEW_BLOCKED`, `BOTH_OWNERS_MUST_CONFIRM`, `IMPORT_SOURCE_SCOPE_CHANGED`, `IMPORT_OWNERSHIP_CHANGED`, `IMPORT_TERMINAL`, `IMPORTED_HISTORY_READ_ONLY`. `errorCode` nằm ở wrapper lỗi, không nằm trong `data`. Sai quyền phía thực hiện trả 403; người không phải chủ A/B đọc đề nghị trả 404. Conflict ràng buộc DB trả 409 tổng quát, không đưa SQL hoặc giá trị riêng vào response/log handler.

Không cache dữ liệu đối chiếu: API gửi `Cache-Control: no-store`, no-referrer và noindex. FE không nhúng dữ liệu này vào website công khai hoặc storage lâu dài.

Giới hạn an toàn hiện tại: cây nguồn tối đa 10.000 người, mỗi tập truy vấn inventory/dependency tối đa 40.000 bản ghi, tối đa 10.000 cặp gợi ý trùng và 1.000 chi ở cây đích sau nhập. Không âm thầm cắt dữ liệu để import. Chưa có job nền/chia lô; quá giới hạn trả conflict và cần thu hẹp phạm vi/thiết kế đợt sau.

Migration tiến cùng payload ở năm lineage: canonical/committee/local-donation **V46**, fresh **V42**, local-donation-fresh **V43**. Không sửa SQL đã tracked, không repair Flyway hoặc tự chạy trên DB vận hành. Khi rollout cần chọn đúng profile/lịch sử và kiểm target đang ghim. Các nguồn lịch sử ở B cũng vẫn chiếm hạn mức người của B theo chính sách count hiện có; hạn mức A kiểm số mới, không tính hồ sơ dùng lại thêm lần nữa.
