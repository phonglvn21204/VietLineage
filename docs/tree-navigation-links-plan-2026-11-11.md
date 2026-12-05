# Kế hoạch liên kết để mở gia phả bên clan khác

> Cập nhật 2026-12-05: đã gỡ API yêu cầu liên kết trực tiếp `genealogy-link-requests`, quyền `ClanSharingGrant` và tham số `linkedClanId` của tra cứu liên clan. Dữ liệu/bảng lịch sử và migration đã áp dụng được giữ nguyên; luồng `TREE_NAVIGATION_LINK` vẫn hoạt động. Các đoạn mô tả cơ chế cũ phía dưới là lịch sử.

> Cập nhật 2026-11-14: đã xóa mã Java của luồng mời GLK (`genealogy-link-invitations`), gồm controller/service/repository/entity/DTO/enum. Phần mô tả GLK trong hiện trạng bên dưới là lịch sử trước thay đổi. Giữ migration V17 và dữ liệu cũ; TNL cùng mã mời tham gia clan vẫn được giữ.

Ngày: 11/11/2026. Trạng thái: API backend và giao diện frontend trong checkout kế bên đã triển khai; xem tiến độ và giới hạn ở cuối tài liệu.

## 1. Hành vi sản phẩm cần đạt

Ví dụ: hồ sơ người con gái ở cây của nhà mình có nhãn **“Xem gia phả nhà chồng”**. Người dùng bấm nhãn để mở một màn hình đọc cây được nhà chồng chia sẻ, tập trung vào hồ sơ do chủ clan đích chọn. Màn hình có tên clan/cây đích và nút quay lại. Người xem không cần nhập hai member để tìm quan hệ và không thấy một đồ thị ghép hai clan.

Liên kết này là **đường điều hướng có quyền xem**, không khẳng định hai hồ sơ là cùng một người, cũng không tự tạo quan hệ vợ chồng/cha con trong dữ liệu gia phả. Nếu cần ghi quan hệ thực, chủ các cây quản lý quan hệ đó trong cây tương ứng. Một hồ sơ nguồn có thể có nhiều liên kết được hai bên duyệt; mỗi liên kết trỏ đến đúng một cây đích. Mặc định một chiều; chiều quay ngược cần một liên kết được duyệt riêng.

## 2. Hiện trạng cần thay

- `GenealogyLinkInvitationServiceImpl` hiện tạo mã từ một member và bắt buộc `relationshipType` là `SPOUSE` hoặc `PARENT_CHILD`; khi chấp nhận, hệ thống tạo `GenealogyLinkRequest` và hai `ClanSharingGrant` cấp clan. Đây là hợp đồng cho tính quan hệ, không phải hợp đồng xem một cây cụ thể.
- `ClanKinshipController` nhận `linkedClanId`; `FamilyGraphServiceImpl.crossClanSnapshot` nạp cả hai clan và các cạnh liên kết để tìm đường giữa hai member.
- `FamilyGraphController` gọi `FamilyTreeAuthorization.readTree`, vốn chỉ cho owner hoặc thành viên ACTIVE của clan đích. Do đó chỉ chuyển URL sang `/family-trees/{targetTreeId}/graph` sẽ không mở được cho người xem từ clan nguồn.
- `FamilyGraphResponse` trả node/edge trong một cây; có thể tái sử dụng thành phần hiển thị sau khi bổ sung đường đọc theo link và phép lọc riêng tư đúng scope.

## 3. Hợp đồng mới đề xuất

### Tạo và duyệt liên kết

1. Chủ clan nguồn chọn một hồ sơ trong một cây của mình, nhập nhãn hiển thị và tạo **mã mời điều hướng** có hạn dùng. Mã không chứa ID nội bộ của clan/cây đích. Có thể đưa mã cho chủ clan đích qua kênh hiện có.
2. Chủ clan đích xem trước nguồn ở mức tối thiểu, chọn **cây đích** và **hồ sơ để tập trung khi mở cây** rồi xem trước phạm vi node/cạnh sẽ chia sẻ. Chỉ sau xác nhận chia sẻ cây đó, backend kiểm tra chủ clan đích, cây/hồ sơ cùng clan, hồ sơ hiện hành và quyền riêng tư; lưu chấp thuận trong cùng transaction.
3. Link trở thành `ACTIVE`. Người xem là owner hoặc thành viên ACTIVE của clan nguồn mới thấy nút ở hồ sơ nguồn. Chủ một trong hai clan có thể thu hồi; lần đọc bắt đầu sau khi thu hồi phải bị chặn.
4. Owner của clan đích quyết định phạm vi dữ liệu được chia sẻ: phiên bản đầu là **một cây cụ thể**, chỉ gồm hồ sơ/cạnh được phép chia sẻ, không cấp quyền đọc toàn clan, danh sách cây khác, file/evidence hay quyền ghi. Khi chấp nhận, owner xác nhận rõ các hồ sơ `MEMBERS_ONLY` của cây đích sẽ được hiển thị cho thành viên ACTIVE của clan nguồn qua link này; `RESTRICTED`, archived/merged, hold/erased và các hồ sơ không được phép chia sẻ đều không xuất hiện. Nếu hồ sơ focus bị ẩn, link tạm không mở được cho đến khi chủ đích chọn focus hợp lệ hoặc thu hồi.

### API tối thiểu

| API dự kiến | Mục đích |
|---|---|
| `POST /api/v1/clans/{clanId}/tree-navigation-links/invitations` | Chủ nguồn tạo mã từ `sourceMemberId`, `label`, `expiresInDays`. |
| `GET /api/v1/tree-navigation-links/invitations/code/{code}` | Người đã đăng nhập xem trước thông tin nguồn tối thiểu. |
| `POST /api/v1/clans/{clanId}/tree-navigation-links/invitations/accept` | Chủ đích gửi `code`, `targetTreeId`, `targetFocusMemberId`; tạo link `ACTIVE`. |
| `GET /api/v1/family-trees/{treeId}/navigation-links?memberIds=...` | Lấy nhãn/link cho các node đang hiển thị trong một lần gọi, tránh N+1 request. |
| `GET /api/v1/tree-navigation-links/{linkId}/graph` | Đọc graph của đúng cây đích đã duyệt; response chứa `targetTreeId`, `focusMemberId`, tên cây/clan và node/edge đã lọc. |
| `POST /api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke` | Owner của một trong hai clan thu hồi link, ghi audit. |

FE mở `/linked-trees/{linkId}` và dùng cùng component hiển thị graph ở chế độ chỉ đọc. FE chỉ điều hướng bằng `linkId` từ API; backend tự xác định cây đích và kiểm tra lại quyền cho mỗi lần đọc. Không lấy `targetTreeId` từ client làm bằng chứng quyền.

### Dữ liệu và quyền

Dùng một bảng mới `tree_navigation_links` cho PENDING/ACTIVE/REVOKED/EXPIRED với source clan/tree/member, target clan/tree/focus member (nullable trước accept), mã mời được hash, nhãn, hạn mời, actor/timestamps, revision. Ràng buộc FK và same-clan của mỗi cặp tree/member, không cho hai đầu cùng clan trong MVP, unique link đang ACTIVE cùng source member/target tree. Cấp quyền đọc qua chính link `ACTIVE` và scope cây đích; không dùng `ClanSharingGrant` cấp toàn clan cho API mới.

Mọi read phải kiểm tra lại: caller ACTIVE và còn quyền đọc clan nguồn, source member còn hiện/không hold, link ACTIVE, owner clan đích còn hợp lệ, target tree/focus còn hợp lệ, quy tắc visibility/hold ở thời điểm đọc. Trả 404 khi không có quyền để tránh lộ cây tồn tại. Bounded `depth`, `maxNodes`, `maxEdges`; response `Cache-Control: no-store`. Link thu hồi không thể xóa bản sao đã tải trước đó.

## 4. Chuyển khỏi tìm quan hệ xuyên cây

- FE bỏ thao tác chọn `fromMemberId` và `toMemberId` thuộc hai clan, ô nhập `linkedClanId`, và màn hình kết quả kinship xuyên clan. Thay bằng nhãn link ngay trên node nguồn và màn hình cây đích.
- Backend ngừng dùng `crossClanSnapshot` cho sản phẩm mới. Sau khi FE chuyển xong, ngừng nhận `linkedClanId` trên `/clans/{clanId}/kinship`; giữ truy vấn kinship trong **một cây** qua API tree hiện có. Rà `kinshipInClan` nếu hiện vẫn gom nhiều cây cùng clan và giới hạn lại theo cây đúng với yêu cầu “không search nhiều cây”.
- Các link cũ `GenealogyLinkRequest`/`ClanSharingGrant` và lời mời cũ giữ nguyên dữ liệu để đối soát. Không tự chuyển thành link điều hướng: sự đồng ý cũ là để tra quan hệ, không xác định cây đích/phạm vi xem. Cho hai owner duyệt lại trước khi có nút mở cây. Sau giai đoạn chuyển tiếp mới bỏ API tạo link quan hệ cũ; không sửa/xóa migration đã apply.
- Các tìm kiếm thành viên **trong một cây** vẫn phục vụ chọn hồ sơ và tra cứu nội bộ. Không mở tìm kiếm toàn clan đích bằng link điều hướng.

## 5. Thứ tự triển khai và tiêu chí hoàn tất

1. Chốt contract: nhãn link, một chiều, phạm vi node/cạnh được xem, preview của mã mời, cách ứng xử khi member/owner bị chuyển, merge, archive hoặc privacy hold.
2. Migration mới cho legacy/fresh lineage, entity/repository/validator/DTO; bảo toàn V16/V17 đã apply. Kiểm ràng buộc scope và không tự nâng quyền từ link cũ.
3. Service mời/chấp nhận/thu hồi dưới khóa clan theo thứ tự cố định; audit và idempotency. Service đọc link, graph projection đúng cây với ACL và privacy tại thời điểm đọc.
4. FE gắn nhãn trên node, trang cây đích chỉ đọc, nút quay lại và trạng thái link bị thu hồi; bỏ UI tìm quan hệ xuyên clan.
5. Test owner/member/outsider, hai cây khác nhau, code hết hạn/dùng lại, revoke, chuyển chủ clan, merge/archive/hold/erasure, ẩn node/cạnh, giới hạn graph, race accept/revoke/read và upgrade dữ liệu cũ. Chạy focused tests và `mvn clean install` sau từng phần code; PostgreSQL 16 cả hai lineage là gate cho migration và race.

## 6. Quyết định thiết kế cần giữ khi code

Đầu nguồn là **một hồ sơ**, đầu đích là **một cây và hồ sơ focus**. Với ví dụ con gái lấy chồng, nhà mình tạo lời mời từ hồ sơ cô ấy; nhà chồng chọn cây bên họ và người sẽ là điểm mở (cô ấy nếu đã có hồ sơ ở đó, hoặc người chồng nếu chưa). Liên kết không tự kết luận hai hồ sơ là cùng người hay tự sinh quan hệ phả hệ.

## 7. Tiến độ triển khai 11/11

- Backend có lời mời mã `TNL-`, chấp nhận vào đúng cây/hồ sơ đích, danh sách link trên node, danh sách link mà clan đích đã duyệt, graph đọc giới hạn ở một cây, thu hồi hai phía và audit. Mã chỉ trả về khi tạo; DB chỉ giữ SHA-256. Đọc graph kiểm quyền clan nguồn, trạng thái link, focus và visibility hiện tại; không dùng `ClanSharingGrant`.
- Migration mới là legacy `V18__tree_navigation_links.sql` và fresh-upgrade `V14__tree_navigation_links.sql`, byte-identical; target fresh-upgrade nâng lên 14. Chưa áp trên PostgreSQL 16 thật hoặc DB đang vận hành.
- FE kế bên có nhãn ở hồ sơ nguồn, tạo/xem/duyệt mã, thu hồi và màn cây đích chỉ đọc `/linked-trees/{linkId}` có nút quay lại. Màn tìm quan hệ hiện tại chỉ gọi API trong một cây. Các thay đổi FE đang có sẵn từ người khác trong `MemberPicker.tsx` và `backend-workspace/{model,repository}.ts` được giữ nguyên.
- Trạng thái `EXPIRED` trong kế hoạch chưa có cột enum riêng: lời mời PENDING hết hạn bị từ chối khi preview/accept. Same-clan của mỗi tree/member được kiểm trong service, chưa có composite FK ở DB. API cũ `linkedClanId` và dữ liệu `GenealogyLinkRequest`/`ClanSharingGrant` còn giữ để tương thích; không dùng trong màn mới. Cần quyết định thời điểm ngừng API cũ sau khi client đã chuyển hết.
- Kiểm thử tập trung: `mvn -Dtest=TreeNavigationLinkIntegrationTest,FreshPostgresUpgradeStrategyTest clean install` đạt 47/47; ca tích hợp cũng kiểm chuyển chủ clan nguồn không mất quyền mở link. Lượt full `mvn clean install` với cờ chuẩn chạy 2.453 test, 14 test cũ thất bại chủ yếu do fixture con ruột thiếu cha/mẹ thứ hai theo luật hiện hành và 1 lỗi test mới do entity detached; lỗi test mới đã sửa, chạy lại 47/47. FE unit 1.137/1.137, API browser replay 10/10, H2 live riêng 1/1 cho create→accept→open→revoke. Native PostgreSQL 16 và race/upgrade trên DB thật chưa nghiệm thu.
