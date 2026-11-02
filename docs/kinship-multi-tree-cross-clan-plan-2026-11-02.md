# Kế hoạch tra cứu quan hệ nhiều cây và liên kết giữa các clan

Ngày: 02/11/2026. Trạng thái: **đã bắt đầu triển khai phần nền; tính năng nhiều cây/liên clan chưa hoàn tất**.

Người dùng đã chọn nối cây bằng quan hệ cha/mẹ–con hoặc vợ–chồng. Người dùng đã yêu cầu triển khai code sau khi lập kế hoạch. Tài liệu này không phải xác nhận tính năng đã hoàn tất hoặc cho phép áp migration vào DB đang dùng.

## 1. Mục tiêu và phạm vi

- Tra cứu hai người trong bất kỳ cây nào thuộc clan đang xem.
- Ghi nhận quan hệ giữa hai hồ sơ ở hai cây của cùng clan.
- Sau đó hỗ trợ hai clan xác nhận quan hệ giữa hồ sơ của họ và chia sẻ phần dữ liệu được lựa chọn để tra cứu.
- Tái sử dụng thuật toán huyết thống, hôn nhân, proof và danh xưng hiện có; giữ việc tra cứu một cây.
- Mỗi người vẫn ở cây hiện tại. Không sao chép hồ sơ, tự ghép người trùng tên, ghép theo tài khoản đăng nhập hoặc nhập toàn bộ cây của clan khác.
- Bản đầu hỗ trợ liên kết xuyên cây `PARENT_CHILD` và `SPOUSE`. Cha/mẹ ruột, nuôi và pháp lý vẫn được phân biệt; hôn nhân có thời điểm và trạng thái như mô hình hiện tại.
- Xác nhận hai hồ sơ ở hai clan là cùng một người, gộp clan, chuyển quyền sở hữu cây và tìm kiếm công khai toàn hệ thống nằm ngoài bản đầu.

Ví dụ nghiệm thu: A → B trong cây 1, C → D trong cây 2; ghi nhận B là cha của C. Tra cứu A–D phải trả đúng quan hệ cụ–chắt và chứng minh bằng ba cạnh cha–con. Nếu B–C là vợ/chồng thì không được biến cạnh đó thành huyết thống.

## 2. Hiện trạng đã đối chiếu trong source

| Thành phần | Hiện tại | Việc cần thay đổi |
|---|---|---|
| `KinshipController` / `KinshipServiceImpl` | Nhận `treeId`, lấy snapshot một cây | Thêm truy vấn cấp clan và phạm vi liên kết được chia sẻ |
| `FamilyGraphServiceImpl` | Lọc thành viên, quan hệ và thứ bậc theo một cây | Xây snapshot rộng hơn sau kiểm tra quyền, giữ giới hạn nguồn |
| `FamilyRelationshipServiceImpl` | Tìm cả hai đầu trong cùng cây | Thêm luồng ghi liên kết xuyên cây; tái dùng validation thuần |
| `FamilyRelationshipInvariantServiceImpl` | Kiểm cha/mẹ, trùng, cycle và ngày sinh trong cây | Kiểm toàn phạm vi quan hệ có thể nối với nhau, kể cả đường ghi cũ |
| DB | `fk_relationship_from_tree`, `fk_relationship_to_tree` buộc cùng cây; unique cha/mẹ có `family_tree_id` | Migration có ràng buộc thay thế; không chỉ bỏ FK hoặc bỏ điều kiện trong service |
| `FamilyTreeAuthorization` | Owner ghi; owner hoặc thành viên ACTIVE đọc theo visibility | Giữ quyền nội bộ; thêm quyền hạn chế cho dữ liệu chia sẻ liên clan |
| FE `ApiRelationshipPage` | `useTreeFacts(tree.id)`, chọn người từ graph của cây đó | Tìm thành viên phân trang cấp clan; gắn tên cây/clan vào lựa chọn và kết quả |

Migrations hiện có: legacy đến V14, fresh-upgrades đến V11. Chọn số migration tiếp theo khi bắt đầu triển khai sau khi kiểm tra HEAD, không sửa V1 hoặc migration đã áp dụng.

**Baseline cần xử lý trước:** các thay đổi danh xưng v3/v4/v5 đang nằm trong working tree. Lượt H2 clean install xanh gần nhất là 2363 test cho v4 ngày 01/11; không áp số này cho source v5 hiện tại. Lượt focused v5 gần nhất chạy 436 case, 0 failure và 1 error ở fixture `fathersBrotherWithoutDatesShowsAlternativesUntilSeniorityIsKnown` do lưu lại `FamilyMember` với version cũ. Chưa có clean install xanh cho v5. Không xóa assertion để làm xanh test.

## 3. Thiết kế dữ liệu đề xuất

### 3.1. Một nguồn quan hệ

Ưu tiên mở rộng `family_relationships`, giữ một nguồn cạnh quan hệ cho thuật toán và kiểm tra invariant. Không tạo hai bảng quan hệ cùng mô tả một liên kết.

- Phân biệt phạm vi `TREE`, `CLAN`, `CROSS_CLAN`, do server tính từ hai hồ sơ.
- Giữ `family_tree_id` làm cây gốc quản lý bản ghi; với cạnh mới, xác định ổn định từ đầu FROM sau chuẩn hóa. Không dùng trường này làm bằng chứng đủ về quyền với cạnh liên clan.
- Cạnh `TREE` giữ hợp đồng cũ. Cạnh `CLAN` yêu cầu hai cây khác nhau nhưng cùng clan. Cạnh `CROSS_CLAN` yêu cầu hai clan khác nhau và phiên bản xác nhận hợp lệ của cả hai bên trước khi có hiệu lực.
- Migration phải thay FK/check/index một cách đồng bộ, bảo vệ liên hệ member–tree–clan tại DB. Khóa chống trùng cha/mẹ ruột không còn được chia theo cây của người cha/mẹ.
- Các endpoint ghi cũ phải từ chối sửa cạnh ngoài phạm vi TREE; không để cập nhật qua đường cũ vượt qua xác nhận liên clan.
- Rà các nơi đang đọc `familyTree`, canonical key, proposal, merge, audit và delete trước khi thay đổi ý nghĩa phạm vi.

DDL cuối cùng phải được kiểm chứng trên PostgreSQL với cả hai migration lineage ở chặng 1. Nếu không giữ được hợp đồng cũ bằng mô hình này, sửa thiết kế trong tài liệu trước khi triển khai tiếp.

### 3.2. Xác nhận quan hệ và quyền chia sẻ là hai việc riêng

Thêm bản ghi thỏa thuận liên clan và quyền chia sẻ, liên kết với cạnh quan hệ; không nhân đôi dữ liệu hồ sơ:

- Thỏa thuận lưu hai clan, endpoint, loại quan hệ, vai cha/mẹ hoặc thông tin hôn nhân, nguồn ghi nhận, revision, người xác nhận và thời điểm.
- Quyền chia sẻ lưu clan cấp, clan nhận, tập hồ sơ/cạnh được chia sẻ, projection được xem, trạng thái và revision.
- Mặc định chỉ đề xuất chia sẻ hai endpoint tối thiểu. Muốn tra cứu sâu vào bên nội/ngoại của clan kia thì phải chọn và xác nhận thêm hồ sơ/cạnh liên quan.
- Scope được duyệt là tập ID cụ thể. Hồ sơ hoặc cạnh mới tạo về sau không tự được chia sẻ.
- Không lưu bản sao tên/ngày sinh/tiểu sử thành một graph thứ hai; projection đọc theo quyền và dữ liệu hiện tại.

## 4. Luồng sử dụng và vòng đời

### Trong cùng clan

1. Người có quyền ghi chọn hồ sơ đầu tiên, tìm hồ sơ còn lại theo tên và cây.
2. Chọn cha, mẹ, con hoặc vợ/chồng; nhập nguồn và thông tin cần thiết.
3. Server chuẩn hóa chiều quan hệ, kiểm toàn phạm vi dưới lock và lưu cùng audit.
4. Liên kết đã chấp nhận xuất hiện trong tra cứu toàn clan và trong danh sách liên kết ngoài cây của hai hồ sơ.

### Giữa hai clan

1. Chủ clan A khởi tạo đề nghị từ hồ sơ mình quản lý đến clan B đã biết qua mã mời/liên hệ. Không mở danh sách người của clan B để A tự duyệt tìm.
2. Chủ clan B chọn hoặc xác nhận hồ sơ thuộc B và phần dữ liệu B đồng ý chia sẻ.
3. Hai bên cùng xác nhận đúng một revision của endpoint, quan hệ và phạm vi chia sẻ. Nếu B thay đổi đề xuất ban đầu, A phải xác nhận lại bản cuối.
4. Server kiểm quyền hiện tại, revision, invariant và ghi kích hoạt nguyên tử. Lặp lại cùng thao tác không tạo cạnh/thỏa thuận trùng.
5. Sau đó người được cấp quyền mới chọn được các hồ sơ liên kết trong tra cứu.

Trạng thái đề nghị: `PENDING` → `ACCEPTED` hoặc `REJECTED` / `CANCELLED`. Thay đổi endpoint, loại quan hệ, vai cha/mẹ hoặc mở rộng dữ liệu chia sẻ tạo revision mới; không tự kế thừa xác nhận cũ.

Thu hẹp/thu hồi quyền chia sẻ có hiệu lực cho các lần đọc tiếp theo mà không cần bên kia đồng ý. Thu hồi quyền xem không xóa dữ kiện và lịch sử quan hệ. Phản đối tính đúng của quan hệ là thao tác riêng chuyển quan hệ sang trạng thái tranh chấp; không tiếp tục dùng nó như một quan hệ đã chấp nhận. Khôi phục/chấp nhận lại phải chạy kiểm tra đầy đủ.

Nếu hai clan cùng chủ sở hữu, vẫn cần hai xác nhận theo từng vai clan với cùng payload; không tự bỏ quy trình và không giả vờ có hai người độc lập xác nhận.

## 5. Quyền truy cập và quy tắc tra cứu

- Quyền ghi theo owner đang lưu trong DB; không suy quyền từ tên role FE.
- Trong clan: giữ điều kiện ACTIVE, visibility, archived và các quy tắc đang có.
- Với bên nhận: chỉ owner hoặc thành viên ACTIVE của clan được cấp quyền mới được đọc projection chia sẻ. Hồ sơ RESTRICTED, archived hoặc merged không được đưa vào projection chia sẻ của bản đầu.
- Projection tối thiểu gồm định danh hồ sơ, tên hiển thị, giới tính nếu có, nguồn cây/clan và các cạnh đã cấp quyền. Tiểu sử, liên hệ, tài khoản, media và nguồn tài liệu riêng không tự đi kèm.
- Grant từ A sang B không cho phép B chia sẻ tiếp dữ liệu A sang C. Grant không có tính bắc cầu.
- Bản đầu cho phép một lượt tra cứu trên clan đang xem và một clan đối tác được chọn; đường đi vẫn có thể qua nhiều cây và nhiều liên kết đã được hai bên xác nhận. Không tự mở sang clan thứ ba.
- Người không có quyền ở cả hai clan vẫn có thể tra cứu phần dữ liệu mà clan bên kia cấp riêng cho clan của họ. Không bắt họ gia nhập toàn bộ clan kia.
- Kiểm quyền trước khi tìm đường. Không dùng hồ sơ bị ẩn làm cầu nối rồi chỉ che tên ở đầu ra. Mọi `pathNodes`, cạnh, tổ tiên chung, mô tả và danh sách kết quả phải nằm trong projection được phép xem.
- Giữ thông báo chưa xác định trung tính; không tiết lộ có bao nhiêu người/đường bị ẩn.
- Tách kiểm tra toàn vẹn dữ liệu nội bộ khỏi graph được phép xem: dữ kiện ẩn vẫn có thể gây xung đột khi ghi, nhưng lỗi trả cho người dùng không được lộ hồ sơ/nguồn của bên khác.
- Mỗi lượt dùng một policy/vocabulary/juniorAddress đã chọn; mặc định từ cây đang xem. Đảo hai người giữ nguyên lựa chọn. Không trộn bộ từ của từng cây/clan trong một đường dẫn.
- Đời thứ vẫn có ý nghĩa trong từng cây. Quan hệ tổ tiên/hậu duệ và vai vế được tính theo cạnh đã chứng minh, không lấy chênh lệch số đời của hai cây.
- Hồ sơ trùng chưa được xác nhận vẫn là hai đỉnh riêng; không nối ngầm theo tên, năm sinh hoặc tài khoản.

## 6. Transaction, invariant và vòng đời hồ sơ

Khóa riêng từng cây hoặc chỉ hai clan đầu/cuối không đủ để ngăn cycle đi qua nhiều cây/clan khi các request chạy đồng thời.

Đề xuất đơn giản cho bản đầu: một khóa điều phối ghi topology gia phả trong DB, hoạt động trên nhiều instance; sau đó mới khóa clan/tree/member/relationship theo thứ tự cố định. Không dùng khóa trong RAM. Rà thứ tự hiện có với entitlement, proposal, lifecycle và xóa dữ liệu để tránh đảo thứ tự lock.

- Mọi thao tác có thể thay đổi cấu trúc hoặc tính hợp lệ đều tham gia cùng cơ chế: ghi/sửa/duyệt quan hệ cũ và mới, xác nhận liên clan, sibling order, gộp, khôi phục và sửa ngày sinh có liên quan.
- Dưới lock, lấy dữ liệu hiện tại của thành phần quan hệ bị ảnh hưởng và kiểm tự liên kết, chu trình, trùng, cha/mẹ ruột, ngày sinh và trạng thái endpoint.
- Kiểm toàn vẹn không bị giới hạn bởi quyền xem của người thao tác. Nếu chạm giới hạn tính toán thì từ chối ghi với lỗi có thể xử lý; không duyệt một phần rồi coi là hợp lệ.
- Giữ version check trên từng bản ghi và revision xác nhận. Không dùng graphVersion của một cây để đại diện cho nhiều cây/clan.
- Archive/đổi visibility/thu hồi grant loại dữ liệu khỏi các lần tra cứu tiếp theo. Khôi phục phải kiểm lại xung đột.
- Bản đầu chặn merge/xóa cứng/chuyển endpoint đang có liên kết liên clan còn hiệu lực; hướng dẫn xử lý thỏa thuận trước. Không âm thầm đổi người mà bên kia đã xác nhận.
- Merge trong cùng clan phải chiếu và kiểm cả cạnh ngoài cây, không chỉ danh sách quan hệ trong cây gốc.
- Không thêm cache graph phía backend trong bản đầu. Chỉ tối ưu cơ chế khóa sau khi có phép đo và bộ kiểm thử race.

## 7. API và tổ chức code dự kiến

Các route dưới đây là hợp đồng dự kiến, chưa tồn tại. Chốt payload/DTO ở chặng đầu rồi cập nhật OpenAPI và docs FE cùng source.

| Nhóm | Route/hành vi dự kiến |
|---|---|
| Chọn người trong clan | `GET /api/v1/clans/{clanId}/family-members` với tìm kiếm, lọc cây, phân trang |
| Quan hệ nhiều cây cùng clan | `POST/GET/PATCH /api/v1/clans/{clanId}/relationships` theo id/version và quyền ghi hiện có |
| Tra cứu | `GET /api/v1/clans/{clanId}/kinship` với FROM/TO, BLOOD/FAMILY, asOf, giới hạn; tùy chọn `linkedClanId` phải có quyền |
| Đề nghị liên clan | Tạo/list/detail và các action xác nhận, từ chối, hủy dưới `/clans/{clanId}/genealogy-link-requests` |
| Chia sẻ liên clan | Xem/thu hẹp/thu hồi grant; mở rộng bằng revision cần chủ dữ liệu xác nhận |
| Chọn người được chia sẻ | Tìm kiếm phân trang các hồ sơ đã được chia sẻ với clan hiện tại, không phải tìm kiếm mọi clan |

Kết quả cấp clan có DTO riêng: clan/phạm vi truy vấn, FROM/TO, lựa chọn xưng hô, status, relations, path nodes/cạnh có nguồn cây/clan và mô tả phiên bản snapshot. Dùng lại các phần cấu trúc Relation/Path khi phù hợp; không đổi `treeId` thành `clanId` trong DTO cũ.

Phản hồi phải cho biết đã chạm giới hạn nguồn/độ sâu/số đường; dùng tổng giới hạn cho toàn truy vấn, không nhân giới hạn theo số cây. Có timeout và truy vấn phân trang có thứ tự ổn định. Không tải mọi cây vào trình duyệt để tính quan hệ.

Các endpoint một cây giữ tương thích và tiếp tục chỉ tra trong cây. Đường đọc/sửa cũ không được trở thành đường vượt ACL cho quan hệ mới.

Code tiếp tục ở `module/familytree`, theo `controller → dto → service/impl → repository/entity`, dùng `validator` cho input và `support/kinship` cho calculator. Kiểm cần lock/transaction ở service. Tái sử dụng phần resolver hiện có; không tạo engine danh xưng thứ hai.

## 8. Giao diện dự kiến

- Trang Tìm kiếm quan hệ có phạm vi mặc định “Toàn bộ cây trong clan”, bộ lọc cây, và lựa chọn clan liên kết đã được cấp quyền khi tính năng giai đoạn 2 sẵn sàng.
- MemberPicker tìm qua API phân trang, tên người kèm tên cây/clan; xử lý người trùng tên và danh sách chưa tải hết.
- Form liên kết cùng clan cho phép tìm người ở cây khác. Liên kết khác clan dùng luồng đề nghị/xác nhận riêng, không gửi thẳng bằng form cũ.
- Trang quản lý liên kết có đề nghị đến/đi, bản xem trước dữ liệu chia sẻ, trạng thái và lịch sử quyết định.
- Đường quan hệ hiển thị nhãn cây/clan ở mỗi hồ sơ và chỗ chuyển cây. “Gọi là” lấy từ server.
- “Xem cây” và “Xem hồ sơ” mở đúng scope. Hồ sơ bên ngoài chỉ được chia sẻ một phần mở màn chi tiết liên kết tối thiểu, không điều hướng tới API hồ sơ đầy đủ không có quyền.
- Đổi clan hoặc tài khoản hủy request cũ, xóa kết quả không cùng scope; query key có user/clan/clan đối tác/bộ lọc và lựa chọn xưng hô.
- Dữ liệu liên clan refetch khi tra cứu/focus; không lưu lâu vào localStorage. Thu hồi được server kiểm ở mỗi request; không hứa xóa được thông tin người dùng đã xem/xuất trước đó.
- Xuất sơ đồ chỉ chứa projection được phép xem, kèm tên cây/clan và chú thích huyết thống/hôn nhân/nuôi. Kiểm quyền lại trước export.
- Giữ bố cục Stitch và các trạng thái loading, trống, lỗi, thiếu quyền, phiên bản cũ và chạm giới hạn.

## 9. Các chặng triển khai và điều kiện hoàn tất

| Chặng | Công việc | Điều kiện để chuyển chặng |
|---|---|---|
| 0 — Baseline và hợp đồng | Hoàn tất xác minh bản sửa xưng hô đang dở; inventory mọi đường ghi; chốt DTO, phạm vi, vòng đời xác nhận/grant và lock order | Focused và clean install xanh; ghi số test thật; hợp đồng và DDL dự kiến nhất quán |
| 1 — Dữ liệu và liên kết cùng clan | Migration tương thích, mở rộng cạnh quan hệ, write API, invariant/lock chung; cập nhật proposal, lifecycle, sibling order và lỗi | Tạo/sửa cạnh hai cây thành công; khác clan bị từ chối ở route này; native DB/race chứng minh không có cycle hoặc hai cha/mẹ ruột cùng vai |
| 2 — Tra cứu và FE cùng clan | Snapshot cấp clan, API search/kinship, MemberPicker và đường dẫn nhiều cây | Luồng thực tế qua ít nhất ba cây; đúng hai chiều và 4–5 thế hệ; quyền và giới hạn đúng; API một cây không hồi quy |
| 3 — Thỏa thuận và chia sẻ liên clan | Migration bổ sung, revision hai bên, grant, action idempotent, thu hồi/tranh chấp/audit | Không thể tự duyệt thay clan kia; payload thay đổi làm xác nhận cũ mất hiệu lực; không thể sửa qua route cũ |
| 4 — Tra cứu và FE liên clan | Projection được chia sẻ, linked search, quy trình đề nghị/xác nhận, scope kết quả và export | Người thuộc một clan tra được phần bên kia đã chia sẻ; không thấy phần còn lại hoặc dữ liệu được chia sẻ gián tiếp qua clan thứ ba |
| 5 — Nghiệm thu và rollout | Hồi quy toàn hệ thống, PostgreSQL, race, giới hạn nguồn, browser desktop, tài liệu và rehearsal migration | Có bằng chứng riêng cho H2/PG/UI; rollout có inventory DB, backup/restore đã kiểm và phương án tắt feature |

Sau mỗi phần code: chạy `mvn clean install` và báo số test trước khi chuyển phần tiếp theo theo AGENTS.md. Các kiểm thử PostgreSQL/native chạy riêng, không gọi kết quả H2 là bằng chứng DB thật. FE kiểm typecheck, lint, unit, build và browser cho luồng vừa thay đổi.

Giai đoạn cùng clan có thể nghiệm thu độc lập trước khi bật liên clan. Chỉ đưa lựa chọn liên clan lên UI khi backend tương ứng đã sẵn sàng; không có fallback sang mock.

## 10. Ma trận kiểm thử bắt buộc

| Nhóm | Ca cần chứng minh |
|---|---|
| Quan hệ đúng | Trực hệ, họ hàng nhánh bên, cùng đời, lệch đời, 4–5 thế hệ, đảo hai người; hai/ba cây; huyết thống so với hôn nhân; nuôi/pháp lý/lịch sử |
| Dữ kiện thiếu | Thiếu thứ bậc, giới tính, ngày sinh, nguồn; proof truncated; cây chưa nối; người trùng tên không tự ghép |
| Invariant | Cycle hai và ba cây/clan; hai cha/mẹ ruột cùng vai; duplicate; hồ sơ archive/merged; dates; merge/restore và duyệt proposal tạo xung đột |
| Đồng thời | Hai request riêng lẻ hợp lệ nhưng cùng tạo cycle/parent conflict; duyệt với thay revision; duyệt với thu hồi/quyền owner thay đổi; retry không tạo trùng |
| Quyền đọc | Outsider, thành viên không ACTIVE, endpoint ẩn, trung gian ẩn, grant không có/thu hồi/thu hẹp, RESTRICTED, direct URL, export và path không lộ dữ liệu ngoài grant |
| Hai bên xác nhận | Chỉ A xác nhận; chỉ B xác nhận; cả hai cùng revision; sửa endpoint/loại/phạm vi sau xác nhận; cùng một người sở hữu hai clan |
| Không bắc cầu quyền | A chia sẻ với B và B chia sẻ với C không làm C thấy A; chọn linkedClanId thứ ba không vượt scope |
| Migration | Dữ liệu cũ không mất/đổi nghĩa; legacy/fresh tương đương; FK/check/unique đúng; dữ liệu không hợp lệ làm migration dừng; không sửa checksum migration cũ |
| UI | Chọn người ở cây khác, phân biệt trùng tên, tìm người ngoài trang đầu, đổi clan/tài khoản khi request đang chạy, đúng cây khi mở hồ sơ, thông báo thiếu quyền/chưa nối |
| Tài nguyên | Giới hạn tổng node/edge/order/path và depth trên nhiều cây; SQL/N+1, thời gian chờ lock và timeout; không trả kết luận đầy đủ khi bị cắt |

## 11. Rollout và bàn giao

- Thử migration trên DB tạm và bản sao đã khử dữ liệu nhạy cảm; kiểm rehearsal backup/restore trước DB đang dùng.
- Bật lần lượt cùng clan rồi liên clan. Feature gate tắt phải chặn cả route đọc/ghi mới, không chỉ ẩn nút FE.
- Tắt feature không xóa cạnh hoặc thỏa thuận. Không rollback bằng cách xóa migration đã apply; dùng kế hoạch tương thích/forward fix hoặc restore đã kiểm.
- Không hạ binary về bản chưa hiểu cạnh xuyên cây sau khi đã có dữ liệu mới; khả năng rollback phải được rehearsal trước khi bật ghi.
- Cập nhật docs frontend/OpenAPI, `memory.md` sau các thay đổi code đã verify và `AI_HANDOFF.md` sau triển khai FE; ghi rõ test đã chạy và giới hạn còn lại.
- Giữ các thay đổi ngoài phạm vi đang có trong hai repo. Không commit/push/deploy hoặc sửa dữ liệu gia phả hiện có trong lượt lập kế hoạch này.

**Tiến độ thực tế 02/11:** đã sửa fixture version của bản xưng hô v5; H2 clean install 2369/2369 PASS. Thêm `FamilyGraphService.clanSnapshot` dùng chung bộ lọc SQL/quyền/giới hạn nguồn với snapshot một cây; 7 ca JPA mới (mock authorization) và bộ kinship, focused 443/443 PASS. Chưa có HTTP cấp clan, migration, ghi cạnh xuyên cây, FE hoặc thỏa thuận liên clan. `treeId/version` của snapshot nội bộ này vẫn là cây chọn quy tắc xưng hô, không được dùng làm version toàn clan. Xem memory.md cho kết quả full build cuối. Các chặng 1–5 chưa hoàn tất.
