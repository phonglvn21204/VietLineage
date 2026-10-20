# CAPSTONE PROJECT REPORT

## Report 3 – Software Requirement Specification

**VIETLINEAGE**

**BE 1 – CORE GENEALOGY**

Người phụ trách: **Lê Quang Hùng**

Phạm vi: Family Tree · Member · Relationship · Kinship Resolver · Change Request · Life Events · Audit History

Phiên bản tài liệu: 1.0

Hà Nội, tháng 10 năm 2026

<!-- pagebreak -->
# I. Record of Changes

| Ngày | Loại | Người phụ trách | Nội dung |
|---|---|---|---|
| 17/10/2026 | A | Lê Quang Hùng | Đặc tả phạm vi BE 1: yêu cầu nghiệp vụ gia phả, actor, use case, ERD, API, validation và tiêu chí kiểm thử. |

A: Added; M: Modified; D: Deleted. Ngày trên là ngày lập phiên bản đặc tả, không phải ngày hoàn thành toàn bộ chức năng.

**Mục đích tài liệu.** Xác định yêu cầu cho phần Core Genealogy của VietLineage, làm cơ sở thống nhất với frontend, thiết kế backend và nghiệm thu. Tài liệu đặc tả hành vi cần có; bảng trạng thái triển khai ở mục 5.7 phân biệt chức năng hiện có và phần cần bổ sung.

**Trách nhiệm BE 1.** Lê Quang Hùng phụ trách mô hình dữ liệu gia phả, API nghiệp vụ, kiểm tra quan hệ và chu trình, tính quan hệ và danh xưng, luồng duyệt thay đổi, sự kiện cuộc đời và lịch sử thao tác; xây dựng unit test, integration test và tài liệu API tương ứng.

**Phụ thuộc nhóm.** Module tài khoản cung cấp JWT và danh tính người dùng; module họ tộc cung cấp chủ sở hữu cùng trạng thái thành viên; frontend trình bày cây, biểu mẫu và kết quả; hạ tầng lưu trữ cung cấp nơi lưu tài liệu nguồn. Các nhóm thống nhất hợp đồng dữ liệu và lỗi trước tích hợp.

<!-- toc -->

<!-- pagebreak -->
# II. Software Requirement Specification

## 1. Product Overview

### 1.1 Bối cảnh và mục tiêu

VietLineage là nền tảng lưu trữ và tra cứu gia phả Việt Nam. Core Genealogy quản lý người trong gia phả, các quan hệ giữa họ và những nguồn thông tin liên quan. Một hồ sơ gia phả có thể đại diện cho người đã mất, người chưa có tài khoản hoặc người chưa biết đầy đủ tên và ngày sinh.

Hệ thống giúp gia đình cập nhật dữ liệu có kiểm soát, tra cứu quan hệ giữa hai người, nhận danh xưng phù hợp với cấu hình gia đình và theo dõi ai đã thay đổi dữ liệu. Cấu trúc phả hệ được mô hình hóa bằng đồ thị có hướng; cây hiển thị trên giao diện có thể chứa nhiều tuyến tổ tiên và nhiều giai đoạn hôn nhân.

Mục tiêu của BE 1 là bảo toàn dữ liệu, ngăn quan hệ không hợp lệ, kiểm soát quyền truy cập và giải thích được kết quả suy luận. Kết quả kinship không phải chứng nhận quan hệ pháp lý hoặc kết luận về điều kiện kết hôn.

### 1.2 Phạm vi và ranh giới

| Module | Kết quả nghiệp vụ |
|---|---|
| Family Tree | Tạo, xem, sửa thông tin, cấu hình quyền xem và xóa cây khi đủ điều kiện. |
| Member | Quản lý hồ sơ, tên khác, thông tin cá nhân, ngày sinh/mất, trạng thái sống và lưu trữ hồ sơ. |
| Relationship | Quản lý cha–con, hôn phối, nhiều giai đoạn hôn nhân và trạng thái dữ kiện. |
| Kinship Resolver | Tìm quan hệ theo dữ liệu được phép xem, giải thích tuyến và trả danh xưng hai chiều. |
| Change Request | Gửi đề xuất, xem, duyệt, từ chối, yêu cầu sửa và áp dụng thay đổi nguyên tử. |
| Life Events | Quản lý mốc sự kiện gắn với một người; hiển thị dòng thời gian theo độ chính xác của ngày. |
| Audit History | Ghi nhận người thao tác, hành động, đối tượng, thời điểm và phiên bản thay đổi. |

Đăng ký/đăng nhập, quản trị thành viên họ tộc, thanh toán, bài viết, phục chế ảnh và gửi thông báo là phạm vi tích hợp. Quản lý chi/nhánh và chức danh trưởng chi không thuộc BE 1. Chuyển lịch âm và tự động nhắc giỗ chưa thuộc phạm vi nghiệm thu hiện tại.

### 1.3 Context Diagram

![Sơ đồ ngữ cảnh](assets/context.png)

Chủ sở hữu và thành viên sử dụng frontend để gửi yêu cầu. BE 1 nhận danh tính từ cơ chế xác thực, kiểm tra quyền dựa trên dữ liệu họ tộc, đọc/ghi PostgreSQL và trả DTO đã lọc. Dữ liệu nguồn riêng tư chỉ được truy cập qua module lưu trữ sau kiểm tra quyền.

<!-- pagebreak -->
## 2. User Requirements

### 2.1 Actors

| ID | Actor | Mô tả và phạm vi quyền |
|---|---|---|
| ACT-01 | Chủ sở hữu họ tộc | Người dùng khớp clan.owner_id đã lưu. Quản lý các cây thuộc họ tộc; sửa trực tiếp, duyệt đề xuất và xem audit. |
| ACT-02 | Thành viên họ tộc đang hoạt động | Người dùng có membership ACTIVE. Xem dữ liệu được phép, tìm quan hệ và gửi đề xuất chỉnh sửa. |
| ACT-03 | Người gửi đề xuất | Vai trò theo từng đề xuất của ACT-01 hoặc ACT-02; theo dõi đề xuất của mình khi còn đáp ứng quyền xem đối tượng. |
| ACT-04 | Người không có quyền trong họ tộc | Người dùng ngoài họ tộc, membership không ACTIVE hoặc chưa đăng nhập. Không đọc dữ liệu gia phả được bảo vệ. |

Chủ sở hữu là vai trò nghiệp vụ dựa trên owner_id, không suy từ tên role do client gửi. Nhãn LEADER/CO_LEADER hoặc tài khoản gắn với hồ sơ không tự cấp quyền sửa. User là tài khoản; FamilyMember là người trong gia phả. Hai khái niệm không đồng nhất.

### 2.2 Use Cases

#### 2.2.1 Use Case Diagram

![Sơ đồ use case](assets/usecases.png)

Actor Chủ sở hữu sử dụng các chức năng đọc tương ứng và các chức năng quản trị. Mọi use case bảo vệ đều yêu cầu xác thực và kiểm tra quyền. Tính kinship sử dụng dữ liệu đồ thị đã lọc; duyệt đề xuất bao gồm kiểm tra lại và áp dụng thay đổi trong cùng transaction.

#### 2.2.2 Use Case Descriptions

| ID | Use case | Actor | Kết quả đạt được |
|---|---|---|---|
| UC-01 | Tạo cây gia phả | Chủ sở hữu | Cây mới thuộc đúng họ tộc. |
| UC-02 | Xem và cấu hình cây | Chủ sở hữu, thành viên đọc | Xem cây; chủ sở hữu sửa thông tin, phạm vi xem và chính sách xưng hô. |
| UC-03 | Xóa cây gia phả | Chủ sở hữu | Xóa cây không còn tham chiếu; từ chối nếu còn dữ liệu. |
| UC-04 | Quản lý hồ sơ thành viên | Chủ sở hữu | Tạo, cập nhật, lưu trữ/khôi phục hoặc xóa hồ sơ đủ điều kiện. |
| UC-05 | Tìm và xem thành viên | Chủ sở hữu, thành viên | Tìm người theo tên/bộ lọc và xem thông tin được phép. |
| UC-06 | Quản lý quan hệ | Chủ sở hữu | Ghi nhận hoặc hiệu chỉnh quan hệ hợp lệ cùng nguồn thông tin. |
| UC-07 | Xem đồ thị gia phả | Chủ sở hữu, thành viên | Xem các nút/cạnh thuộc phạm vi được cấp quyền. |
| UC-08 | Tra cứu quan hệ và danh xưng | Chủ sở hữu, thành viên | Nhận quan hệ hai chiều, tuyến giải thích và trạng thái kết quả. |
| UC-09 | Gửi đề xuất chỉnh sửa | Chủ sở hữu, thành viên | Tạo đề xuất PENDING chưa làm thay đổi gia phả. |
| UC-10 | Theo dõi đề xuất | Chủ sở hữu, người gửi | Xem nội dung, trạng thái và nhận xét được phép. |
| UC-11 | Xét duyệt đề xuất | Chủ sở hữu | Duyệt và áp dụng; từ chối; hoặc yêu cầu sửa. |
| UC-12 | Quản lý sự kiện cuộc đời | Chủ sở hữu | Tạo, sửa, gỡ sự kiện gắn với hồ sơ. |
| UC-13 | Xem dòng thời gian | Chủ sở hữu, thành viên | Xem các mốc sự kiện phù hợp quyền truy cập. |
| UC-14 | Xem lịch sử thay đổi | Chủ sở hữu | Tra cứu actor, hành động, đối tượng và phiên bản. |

<!-- pagebreak -->
## 3. Functional Requirements

### 3.1 System Functional Overview

#### 3.1.1 Screens Flow

![Luồng màn hình dự kiến](assets/screens.png)

Các màn hình là yêu cầu phối hợp frontend. Backend cung cấp API, trạng thái và lỗi; quyền của API phải được kiểm tra độc lập với việc ẩn/hiện nút trên giao diện.

#### 3.1.2 Screen Descriptions

| ID | Màn hình | Thông tin và thao tác chính |
|---|---|---|
| SCR-01 | Danh sách cây | Lọc theo họ tộc, phân trang, mở cây, tạo cây. |
| SCR-02 | Chi tiết cây và đồ thị | Tên cây, tìm hồ sơ, chọn nút gốc, độ sâu; cảnh báo dữ liệu bị giới hạn. |
| SCR-03 | Cấu hình cây | Thông tin cây, quyền xem, policy/bộ từ xưng hô; nút lưu có kiểm phiên bản. |
| SCR-04 | Chi tiết/biểu mẫu hồ sơ | Hồ sơ, tên khác, ngày có độ chính xác, trạng thái sống, quan hệ và sự kiện. |
| SCR-05 | Biểu mẫu quan hệ | Hai người, loại/vai trò quan hệ, trạng thái, episode, ngày hiệu lực, nguồn. |
| SCR-06 | Tra cứu kinship | Chọn A/B, BLOOD/FAMILY, thời điểm, bộ từ; kết quả A gọi B/B gọi A và đường giải thích. |
| SCR-07 | Danh sách/chi tiết đề xuất | Tóm tắt, nội dung thay đổi, phiên bản gốc; nút duyệt/từ chối/yêu cầu sửa cho chủ sở hữu. |
| SCR-08 | Dòng thời gian/biểu mẫu sự kiện | Các mốc đời người, độ chính xác ngày, nội dung và quyền xem. |
| SCR-09 | Lịch sử thay đổi | Thời điểm, actor, loại thao tác, loại/ID đối tượng, phiên bản cũ/mới. |

**Bố cục chức năng.** Chi tiết hồ sơ có phần thông tin chính và các tab Quan hệ, Sự kiện; owner có thêm thao tác sửa/lưu trữ. Màn hình kinship dành khu vực riêng cho trạng thái bất định và đường chứng minh. Màn hình duyệt hiển thị đề xuất cùng dữ liệu hiện tại trước khi xác nhận, không tự ghi đè khi có xung đột phiên bản.

#### 3.1.3 Screen Authorization

| Chức năng | Chủ sở hữu | Thành viên ACTIVE | Ngoài phạm vi |
|---|---|---|---|
| Xem cây, tìm kiếm, xem graph/kinship | Có | Theo quyền cây và dữ liệu | Không |
| Tạo/sửa/xóa cây | Có | Không | Không |
| Ghi trực tiếp hồ sơ, quan hệ, sự kiện | Có | Không | Không |
| Xem dữ liệu RESTRICTED | Có | Không | Không |
| Gửi đề xuất | Có | Có, với đối tượng được xem | Không |
| Xem chi tiết đề xuất | Toàn bộ trong cây | Chỉ đề xuất mình gửi và còn quyền đối tượng | Không |
| Duyệt/từ chối/yêu cầu sửa | Có | Không | Không |
| Xem audit | Có | Không | Không |

Tất cả quyền trên gắn với đúng họ tộc/cây trong request. Quyền xem cây không tự mở dữ liệu RESTRICTED. Phạm vi riêng ở cấp cây và Life Events là yêu cầu bổ sung theo mục 5.7.

#### 3.1.4 Non-Screen Functions

| ID | Chức năng backend | Trách nhiệm |
|---|---|---|
| NSF-01 | Authorization | Kiểm JWT, persisted owner, membership và quyền đến từng đối tượng. |
| NSF-02 | Input validation | Kiểm payload, trường cho phép, enum, ngày, URL và giới hạn truy vấn. |
| NSF-03 | Invariant validation | Khóa cây; kiểm version, cùng cây, số cha/mẹ theo vai, trùng và chu trình trước ghi. |
| NSF-04 | Graph snapshot | Đọc snapshot nhất quán, lọc quyền trước duyệt và ghi nhận mức hoàn chỉnh. |
| NSF-05 | Kinship calculation | Tìm proof, phân loại quan hệ, xét thời gian và ánh xạ danh xưng. |
| NSF-06 | Proposal application | Dùng lại luồng cập nhật nghiệp vụ; commit hoặc rollback cả duyệt và thay đổi. |
| NSF-07 | Audit recording | Ghi metadata thao tác trong transaction của thay đổi. |

<!-- pagebreak -->
#### 3.1.5 Entity Relationship Diagram

**ERD A – Cây, hồ sơ và quan hệ.** Sơ đồ thể hiện các thực thể lõi và khóa liên kết. Hai cạnh from/to trỏ tới cùng bảng FamilyMember nhưng mang vai trò khác nhau. GenealogyDate là nhóm giá trị nhúng, không phải một bảng độc lập.

![ERD lõi gia phả](assets/erd_core.png)

| Thực thể | Khóa và thuộc tính chính | Ý nghĩa |
|---|---|---|
| Clan | id; owner_id → User | Họ tộc sở hữu các cây; owner là nguồn quyền quản trị. |
| FamilyTree | id; clan_id; name; description; version; kinship settings | Một cây thuộc một họ tộc; một họ tộc có thể có nhiều cây. |
| FamilyMember | id; family_tree_id; fullName; lifeStatus; birthDate/deathDate; visibility; version | Người trong cây; không bắt buộc có tài khoản. |
| FamilyRelationship | id; family_tree_id; from_member_id; to_member_id; type; status; episode; version | Dữ kiện quan hệ giữa hai người trong cùng cây. |
| MemberName | id; member_id; tên; loại tên; visibility | Tên khác của một người, phục vụ tìm kiếm theo quyền. |
| SourceEvidence | id; family_member_id; title; sourceType; visibility | Nguồn cho hồ sơ, có thể được gắn với quan hệ qua RelationshipEvidence. |
| SiblingOrderAssertion | id; parent_id; older_member_id; younger_member_id | Thứ tự anh/chị/em có nguồn trong nhóm cùng cha/mẹ; cây xác định qua hồ sơ. |

**Ràng buộc cardinality.** FamilyTree 1–N FamilyMember; FamilyTree 1–N FamilyRelationship đối với dữ liệu hợp lệ mới. Cột cây của quan hệ còn cho phép null cho dữ liệu legacy; accepted bắt buộc có cây. Mỗi cạnh có đúng một đầu from và một đầu to, mỗi hồ sơ có thể tham gia nhiều cạnh. Mỗi SourceEvidence thuộc một hồ sơ; quan hệ và nguồn liên kết nhiều–nhiều qua RelationshipEvidence, duy nhất theo cặp relationship_id/evidence_id. SiblingOrderAssertion tham chiếu một cha/mẹ và hai người con có quan hệ accepted với người đó, không có tree_id riêng.

<!-- pagebreak -->
**ERD B – Đề xuất, lịch sử và sự kiện.** User là phụ thuộc tài khoản. Event là thực thể hiện có trong module/event; chức năng Life Events sử dụng liên kết related_member_id và cần bổ sung hợp đồng nghiệp vụ ở mục 3.7.

![ERD luồng thay đổi và sự kiện](assets/erd_workflow.png)

| Thực thể | Liên kết và dữ liệu chính | Ràng buộc |
|---|---|---|
| ChangeProposal | family_tree_id; proposer_id; action; targetId; payload; status; version | Mỗi đề xuất thuộc một cây, do một user gửi. Payload không thực thi trực tiếp. |
| ChangeReview | proposal_id; reviewer_id; decision; comment | Mỗi review thuộc một đề xuất; một quyết định kết thúc hợp lệ cho một đề xuất. |
| ModificationHistory | family_tree_id; actor_id; actionType; entityType; entityId; oldValue/newValue | Lưu metadata phiên bản, không sao chép toàn bộ PII; entityId là tham chiếu theo loại đối tượng. |
| Event | clan_id; related_member_id; organizer_id; location_id; name; description; startTime/endTime | Event hiện cho phép relatedMember null; sự kiện cuộc đời trong phạm vi BE 1 phải gắn một hồ sơ. |
| User | id và định danh tài khoản | Tham chiếu người gửi, người duyệt, người thao tác; không lưu mật khẩu/token trong audit. |

Một cây có nhiều đề xuất và lịch sử. Một user có thể gửi nhiều đề xuất, thực hiện nhiều review và thao tác. Một hồ sơ có nhiều Event; mỗi Event hiện có tối đa một relatedMember. Trong dữ liệu hiện tại, Event liên kết trực tiếp với Clan; cây được xác định qua FamilyMember, không có FK event.tree_id.

**Phần dữ liệu cần bổ sung.** FamilyTree cần trường visibility để đáp ứng giới hạn xem ở cấp cây. Life Events cần loại sự kiện, ngày có độ chính xác, visibility và version; startTime/endTime hiện có vẫn phục vụ sự kiện có giờ chính xác. Thiết kế vật lý chi tiết được chốt khi triển khai, không coi các trường bổ sung đã tồn tại trong migration.

**Toàn vẹn dữ liệu.** FK và constraint đảm bảo tham chiếu cơ bản; service kiểm tra cùng cây, quyền, trạng thái và chu trình trong transaction. Không xóa dây chuyền cây/hồ sơ để vượt qua tham chiếu lịch sử. Các trường ngày không được tự điền ngày 01/01 cho thông tin chỉ biết năm.

<!-- pagebreak -->
### 3.2 Family Tree

#### 3.2.1 Tạo và xem cây (UC-01, UC-02)

**Trigger và actor.** Chủ sở hữu chọn Tạo cây từ danh sách họ tộc. Chủ sở hữu hoặc thành viên có quyền chọn một cây để xem. Tiền điều kiện là JWT hợp lệ và họ tộc đã có chủ sở hữu tin cậy.

**FR-FT-01 – Tạo cây.** Nhận clanId, name dài 2–255 ký tự, description tối đa 2.000 ký tự và avatarUrl tối đa 512 ký tự. Hệ thống kiểm tra quyền trên clanId, lưu cây thuộc đúng họ tộc và trả ID cùng dữ liệu cây. Client không chỉ định owner hoặc cấp quyền qua payload.

**FR-FT-02 – Đọc cây.** Trả danh sách theo clanId với page bắt đầu từ 0, size từ 1 đến 100; chi tiết cây chỉ trả sau kiểm tra quyền. Họ tộc không có owner hoặc người ngoài phạm vi không được đọc. Kết quả danh sách và tổng số phải dùng cùng điều kiện quyền.

**Luồng chính.** (1) Người dùng nhập thông tin; (2) API kiểm xác thực và quyền; (3) validator kiểm payload; (4) service lưu trong transaction; (5) trả HTTP 201 cho tạo hoặc 200 cho đọc. Sai đầu vào trả 400; thao tác trái quyền bị từ chối; không tạo bản ghi một phần.

#### 3.2.2 Sửa thông tin và phạm vi xem (UC-02)

**FR-FT-03 – Thông tin cây.** Chủ sở hữu được sửa name, description và avatarUrl bằng PATCH có expectedVersion. Không cho đổi clanId hoặc owner qua API này. Trường bỏ qua giữ giá trị cũ; null chỉ được xóa trường tùy chọn. Toàn bộ payload được kiểm trước ghi; phiên bản cũ trả 409.

**FR-FT-04 – Phạm vi cấp cây.** Hai lựa chọn yêu cầu là MEMBERS_ONLY và RESTRICTED. MEMBERS_ONLY cho chủ sở hữu và thành viên ACTIVE đọc; RESTRICTED chỉ chủ sở hữu đọc. Phạm vi hiệu lực là giao của quyền cây với quyền hồ sơ/cạnh/nguồn/sự kiện. Chuyển phạm vi phải áp dụng cho detail, list, search, count, graph, kinship và proposal, không chỉ giao diện cây.

**FR-FT-05 – Cấu hình xưng hô.** Chủ sở hữu sửa kinshipPolicy, kinshipVocabulary, kinshipJuniorAddress và bảng từ tùy chỉnh bằng settings có expectedVersion. Policy mặc định DESCRIPTIVE; vocabulary là NORTHERN/CENTRAL/SOUTHERN; junior address là CHAU/CON. Cấu hình do gia đình lựa chọn, không suy tự động từ quê quán.

FR-FT-03 và FR-FT-04 là phần mở rộng cần triển khai. API settings đã có không đồng nghĩa đã hỗ trợ sửa thông tin hoặc phạm vi cấp cây.

#### 3.2.3 Xóa cây (UC-03)

**FR-FT-06 – Xóa có điều kiện.** Chỉ chủ sở hữu được xóa cây trống, không còn hồ sơ hoặc các tham chiếu nghiệp vụ như đề xuất và audit. Thành công trả 204. Nếu cây còn được tham chiếu, trả 409 và giữ dữ liệu. Giao diện xác nhận thao tác nhưng backend vẫn phải kiểm điều kiện tại thời điểm ghi.

**Nghiệm thu.** Tạo cây đúng họ tộc; outsider không đọc được; thành viên không sửa; cập nhật stale không ghi đè; cây có audit không bị xóa. Bổ sung test cho quyền cấp cây trước nghiệm thu FR-FT-04.

<!-- pagebreak -->
### 3.3 Member

#### 3.3.1 Tạo và cập nhật hồ sơ (UC-04)

**Trigger và actor.** Chủ sở hữu chọn Thêm thành viên hoặc Sửa hồ sơ trong một cây. Hệ thống lấy cây từ ID, kiểm quyền và khóa cây trước thay đổi ảnh hưởng gia phả.

**FR-MB-01 – Hồ sơ cơ bản.** Lưu tên 1–255 ký tự, giới tính, quê quán, tiểu sử, ảnh, trạng thái sống, ngày sinh, ngày mất, ngày giỗ và tên khác. Hỗ trợ tên một ký tự và tiếng Việt Unicode. Trạng thái sống gồm ALIVE, DECEASED, UNKNOWN, MISSING; thiếu ngày mất không được tự hiểu là còn sống. Tên trùng không đủ căn cứ từ chối hoặc tự gộp hai người.

**FR-MB-02 – Ngày không đầy đủ.** GenealogyDate lưu lịch, độ chính xác, các thành phần biết được, qualifier/khoảng và văn bản nguồn. Chỉ đồng bộ dateOfBirth/dateOfDeath cũ khi có ngày dương lịch chính xác. Giữ ngày âm như nguồn gốc; không tự chuyển lịch hoặc suy năm mất từ ngày giỗ chỉ có ngày/tháng.

**FR-MB-03 – Cập nhật nguyên tử.** PATCH phải có expectedVersion và chỉ nhận trường được cho phép. Kiểm dữ liệu cuối sau khi gộp với hồ sơ hiện tại, phân biệt bỏ trường với null; một trường sai làm cả cập nhật thất bại. Ngày mất không được chắc chắn trước ngày sinh. Sửa ngày phải kiểm lại các quan hệ accepted liên quan dưới khóa cây.

**FR-MB-04 – Quyền riêng tư và tài khoản.** MEMBERS_ONLY cho thành viên hợp lệ; RESTRICTED chỉ chủ sở hữu. Tên khác có visibility riêng. Không gán userId qua CRUD chung và không dùng userId legacy để chứng minh quyền tự sửa. Quy trình liên kết tài khoản có xác nhận là phụ thuộc riêng.

**Luồng chính.** Nhập hồ sơ → kiểm quyền → kiểm shape và ngày → khóa/đọc dữ liệu mới nhất → kiểm version và invariant quan hệ → lưu hồ sơ/tên khác → ghi audit → trả hồ sơ. Thất bại ở bất kỳ bước kiểm tra nào không để lại cập nhật hoặc audit thành công một phần.

#### 3.3.2 Tìm kiếm và xem hồ sơ (UC-05)

**FR-MB-05 – Tìm kiếm.** Tìm theo tên và tên khác trong cây, hỗ trợ có dấu/không dấu, gồm đ/Đ. Xếp hạng kết quả trước phân trang; toàn bộ token phải khớp một tên hoặc một alias thích hợp. Không nhân bản kết quả khi một người có nhiều tên khác. Kết quả, suggestions và count cùng tuân theo quyền.

**FR-MB-06 – Lọc theo gia phả.** Cho phép lọc tổ tiên/hậu duệ, loại quan hệ và khoảng thế hệ từ nút tham chiếu. Khoảng cách thế hệ được tính từ cạnh, không lấy generationLevel nhập tay làm bằng chứng. Khi traversal bị giới hạn, phải báo kết quả chưa đầy đủ và không trình bày tổng như một số đếm toàn cây.

#### 3.3.3 Lưu trữ, khôi phục và xóa (UC-04)

**FR-MB-07 – Vòng đời hồ sơ.** Archive giữ dữ liệu và tham chiếu nhưng loại khỏi kết quả mặc định. Chủ sở hữu có thể chọn xem archived. Restore có expectedVersion, kiểm lại ngày và không khôi phục hồ sơ đã gộp hoặc đã xử lý xóa định danh không thể phục hồi. Hard-delete chỉ cho hồ sơ không còn tham chiếu; có quan hệ/sự kiện/nguồn hoặc phụ thuộc nghiệp vụ thì trả 409.

**Nghiệm thu.** Lưu được người chưa rõ ngày sinh và người đã mất không rõ ngày mất; chặn mâu thuẫn ngày chắc chắn; không lộ alias kín; stale PATCH không mất dữ liệu; archive không làm mất lịch sử. Hợp nhất hồ sơ là chức năng mở rộng hiện có, không bắt buộc trong CRUD cơ bản của báo cáo này.

<!-- pagebreak -->
### 3.4 Relationship

#### 3.4.1 Tạo và sửa quan hệ (UC-06)

**Trigger và actor.** Chủ sở hữu chọn hai hồ sơ trong cùng cây, khai báo loại quan hệ, nguồn và dữ liệu hiệu lực. Tiền điều kiện: cả hai hồ sơ tồn tại, thuộc đúng cây và đủ điều kiện thao tác.

**FR-RL-01 – Cha–con.** Quan hệ chuẩn PARENT_CHILD luôn theo hướng cha/mẹ → con; phân loại BIOLOGICAL, ADOPTIVE, LEGAL và vai trò cha/mẹ theo dữ kiện. Không tạo cạnh sibling/grandparent suy diễn để thay cho cấu trúc cha–con đã biết. Nếu chỉ có tài liệu xác nhận anh chị em hoặc tổ tiên mà thiếu tuyến, lưu assertion riêng có nguồn; không tự tạo người hoặc cha/mẹ giả.

**FR-RL-02 – Phối ngẫu và nhiều cuộc hôn nhân.** SPOUSE/PARTNER lưu cặp canonical và episode để phân biệt từng giai đoạn. A–B và B–A không được tạo thành hai bản ghi accepted cho cùng episode. Cho phép tái hôn, nhiều phối ngẫu hoặc nhiều episode có nguồn; con riêng chỉ nối tới cha/mẹ được xác nhận, không tự nối tới người phối ngẫu mới.

**FR-RL-03 – Trạng thái dữ kiện.** PROPOSED, ACCEPTED, DISPUTED, REJECTED thể hiện mức chấp nhận. Chỉ dùng dữ kiện đủ điều kiện accepted để suy luận. Chủ sở hữu tạo trực tiếp bằng relationship API mặc định ACCEPTED nếu không truyền status; gắn evidence hoặc gửi đề xuất không tự chấp nhận cạnh. Khi bác bỏ dữ kiện, cập nhật trạng thái và giữ lịch sử; contract hiện tại không cung cấp DELETE relationship.

**FR-RL-04 – Thời gian.** Lưu ngày bắt đầu/kết thúc có độ chính xác phù hợp. Cảnh báo chủ sở hữu khi các khoảng phối ngẫu có thể chồng lấn; không coi cảnh báo là kết luận pháp lý. createdAt không thay ngày kết hôn/nhận nuôi. Quan hệ huyết thống không mất vì một người qua đời hoặc cha mẹ ly hôn.

#### 3.4.2 Validation và xử lý cycle

**FR-RL-05 – Bất biến cấu trúc.** Từ chối self-edge, đầu mút khác cây, duplicate accepted và chu trình ancestry accepted. Cha/mẹ sinh học không được sinh cùng ngày hoặc sau con khi dữ liệu đủ chắc chắn. Không áp dụng điều kiện tuổi sinh học cho cha mẹ nuôi; không bác bỏ máy móc trường hợp cha mất trước khi con ra đời. Mỗi người con có tối đa một accepted BIOLOGICAL FATHER và một accepted BIOLOGICAL MOTHER; không áp giới hạn tổng hai cha mẹ cho ADOPTIVE/LEGAL/UNSPECIFIED.

**FR-RL-06 – Phát hiện chu trình.** Dựng tập cạnh ancestry accepted, gồm PARENT_CHILD và ANCESTOR_ASSERTION; khi cập nhật, thay cạnh cũ bằng cạnh dự kiến rồi kiểm đồ thị cuối. Dùng sắp xếp topo Kahn: tính indegree, lần lượt loại nút indegree 0; nếu số nút xử lý nhỏ hơn tổng số nút thì có chu trình. Độ phức tạp một lượt kiểm trên tập nút/cạnh đã nạp là O(V + E). SPOUSE/PARTNER không tham gia kiểm chu trình ancestry.

**FR-RL-07 – An toàn đồng thời.** Transaction khóa bản ghi cây bằng khóa ghi DB trước đọc/kiểm và giữ đến khi commit. Với A→B và B→A đồng thời, tối đa một trong hai cạnh cha–con đối nghịch được commit ở trạng thái ACCEPTED; đồ thị cuối không có chu trình. expectedVersion bảo vệ thao tác trên màn hình cũ; khóa ở JVM không thay được khóa DB.

**FR-RL-08 – Hai lớp validation.** Kiểm hình dạng payload, enum, trường cho phép và định dạng ngày ở validator. Kiểm chu trình, cardinality, xung đột phiên bản và invariant toàn cây trong service dưới cùng transaction/khóa cây. Proposal approval phải gọi lại cùng luật, không bỏ qua kiểm tra vì đề xuất đã được gửi trước đó.

**Ngoại lệ và nghiệm thu.** Không tìm thấy/không được xem đầu mút trả 404; payload sai trả 400; duplicate/version conflict trả 409 theo hợp đồng lỗi. Kiểm A→B→C rồi C→A, tự nối A→A, cạnh khác cây, hướng phối ngẫu đảo và nhiều episode hợp lệ. DISPUTED có thể lưu dữ kiện mâu thuẫn để đối chiếu nhưng không làm thay đổi suy luận accepted.

<!-- pagebreak -->
### 3.5 Kinship Resolver

#### 3.5.1 Tìm quan hệ giữa hai người (UC-07, UC-08)

**Trigger và actor.** Người có quyền chọn người A và B, chế độ BLOOD hoặc FAMILY, thời điểm asOf nếu cần, rồi chọn Tra cứu. Cả hai phải được phép xem trong cùng cây.

**FR-KS-01 – Snapshot theo quyền.** Lấy snapshot nhất quán của các node, edge và nguồn thứ bậc được phép xem; lọc quyền trước traversal. Không suy quan hệ qua người/cạnh bị ẩn rồi chỉ che tên trong kết quả. Response phải thể hiện graphVersion, giới hạn và mức hoàn chỉnh.

**FR-KS-02 – Phân loại quan hệ.** BLOOD xét quan hệ sinh học và nguồn xác nhận phù hợp. FAMILY bổ sung nuôi/pháp lý, phối ngẫu, giám hộ/chăm sóc và thông gia theo tuyến được hỗ trợ. Kết quả có thể là cùng một người, trực hệ, cùng cha/mẹ, anh chị em, cô/chú/cậu/dì/bác, anh chị em họ hoặc thông gia; nhiều cơ sở độc lập được giữ lại.

**FR-KS-03 – Thuật toán proof.** Duyệt các tuyến tổ tiên trong DAG trong ngân sách, ghép các tuyến có tổ tiên chung, phân loại cấu trúc và gộp proof tương đương. Không chỉ chọn đường ngắn nhất rồi coi đó là toàn bộ quan hệ. Khi chung cả ông và bà tạo cùng một quan hệ, gộp phần giải thích tương đương; khi có nhiều tuyến độc lập, trả nhiều phần tử trong relations[] cùng proof tương ứng. Assertion không được biến thành cha/mẹ hoặc LCA giả.

**FR-KS-04 – Bất định và giới hạn.** Trả RESOLVED, AMBIGUOUS, UNDETERMINED hoặc SEARCH_LIMIT_REACHED. Không thấy tuyến trong dữ liệu được phép xem phải thể hiện chưa xác định, không kết luận chắc chắn không họ hàng. Nếu chạm budget, công khai kết quả bị giới hạn. Ngày/nguồn/thứ bậc mâu thuẫn phải giữ bất định thay vì chọn ngẫu nhiên một kết luận.

#### 3.5.2 Xác định danh xưng

**FR-KS-05 – Hai chiều.** fromCallsTo là A gọi B, toCallsFrom là B gọi A; trả mô tả cấu trúc riêng trong fromToDescription/toFromDescription. Lời gọi “con” từ cô/chú không làm đổi loại quan hệ thành cha–con. Đường giải thích chỉ chứa ID và dữ liệu tối thiểu được phép xem.

**FR-KS-06 – Thứ bậc có nguồn.** Với cô/chú/cậu/dì/bác, xét người đó với cha/mẹ trong tuyến, không so tuổi trực tiếp với cháu. Với anh/em họ, policy PARENT_ORDER dùng thứ tự nhánh cha mẹ; AGE_ORDER dùng khoảng ngày sinh đủ chắc chắn. DESCRIPTIVE trả mô tả trung tính. Sinh đôi, ngày thiếu hoặc khoảng chồng lấn không đủ để tự đoán thứ bậc.

**FR-KS-07 – Bộ từ.** Áp dụng preset và từ tùy chỉnh của gia đình. Query vocabulary/junior address chỉ ảnh hưởng request; trường không truyền lấy mặc định cây; không ghi lại settings hoặc tăng graphVersion. Preset không được trình bày như cách gọi duy nhất cho mọi gia đình trong vùng. Thiếu chứng cứ, giới tính chưa rõ hoặc proof bị cắt phải ưu tiên mô tả trung tính.

**FR-KS-08 – asOf và ngân sách.** Xét ngày hiệu lực theo các khoảng chắc chắn/có thể. Phân biệt DEFINITELY_ACTIVE, POSSIBLY_ACTIVE, INACTIVE, HISTORICAL, NOT_APPLICABLE. maxDepth mặc định 20, từ 1 đến 40; maxPaths mặc định 5, từ 1 đến 20; includeArchived mặc định false, chủ sở hữu mới được chọn dữ liệu lưu trữ. Snapshot có ngân sách nguồn 10.000 node/40.000 edge/10.000 order; hết ngân sách không được báo đầy đủ.

**Ví dụ nghiệm thu.** A và B chung cha nhưng mẹ một người chưa biết: trả quan hệ chung cha, không tự khẳng định cùng cha khác mẹ. Cậu trẻ hơn cháu vẫn ở vai trên. Cha mẹ ly hôn không làm mất huyết thống. Con nuôi đồng thời là cháu huyết thống phải giữ được hai cơ sở. Đảo A/B phải đảo đúng lời gọi và tuyến giải thích.

<!-- pagebreak -->
### 3.6 Change Request

#### 3.6.1 Gửi và theo dõi đề xuất (UC-09, UC-10)

**Trigger và actor.** Thành viên ACTIVE hoặc chủ sở hữu chọn Đề xuất chỉnh sửa tại hồ sơ/quan hệ có quyền xem. ACT-03 theo dõi đề xuất của mình; chủ sở hữu xem danh sách đề xuất trong cây.

**FR-CR-01 – Tạo đề xuất.** Nhận title bắt buộc tối đa 255 ký tự, description tối đa 4.000, action và payload dạng object tối đa 32.768 ký tự. Action chỉ gồm PATCH_MEMBER, CREATE_RELATIONSHIP, PATCH_RELATIONSHIP. PATCH phải có targetId và expectedVersion của đối tượng trong payload; CREATE_RELATIONSHIP không nhận targetId. Kiểm allowlist như API chỉnh trực tiếp; người gửi không đặt status của quan hệ để tự chấp nhận dữ kiện.

**FR-CR-02 – Không áp dụng khi gửi.** Đề xuất được lưu PENDING, không thay đổi hồ sơ/cạnh/graph dùng cho suy luận. Actor lấy từ JWT, không lấy proposerId tùy ý từ client. Legacy JSON thiếu action hợp lệ không được thực thi như lệnh.

**FR-CR-03 – Theo dõi theo quyền.** Danh sách phân trang chỉ trả tóm tắt, không toàn bộ payload. Chi tiết chỉ cho owner hoặc proposer, đồng thời kiểm quyền hiện tại của đối tượng. Count và list phải cùng scope. Không dùng ID đề xuất để đọc payload của cây khác. Yêu cầu bổ sung: chi tiết trả nhận xét/quyết định review để người gửi biết nội dung cần sửa; response hiện tại chưa có phần này.

#### 3.6.2 Duyệt, từ chối và áp dụng (UC-11)

**FR-CR-04 – Quyết định.** Chỉ chủ sở hữu được gửi review với expectedVersion của proposal ≥0, decision và comment bắt buộc tối đa 2.000 ký tự. APPROVED áp dụng thay đổi; REJECTED giữ gia phả; REQUEST_CHANGES chuyển proposal về DRAFT để người gửi tạo đề xuất sửa mới. Không có API sửa/resubmit draft trong contract hiện tại.

**FR-CR-05 – Transaction duyệt.** (1) Kiểm quyền; (2) khóa cây và đọc proposal hiện tại; (3) kiểm PENDING và version; (4) kiểm lại đối tượng, payload, version đích và invariant; (5) áp dụng qua service nghiệp vụ chung; (6) lưu review/trạng thái cùng audit; (7) commit. Stale target, cycle hoặc validation thất bại làm rollback cả áp dụng, review và trạng thái.

**FR-CR-06 – Chống duyệt hai lần.** Hai request duyệt cùng một proposal không được apply hai lần. Kết hợp khóa cây, trạng thái/version và constraint review để chỉ một quyết định hợp lệ được chốt. Gửi lại request sau thành công phải trả xung đột phù hợp, không ghi bản cập nhật thứ hai.

![Trạng thái đề xuất](assets/proposal.png)

**Ngoại lệ.** Proposal không tồn tại/ngoài scope: 404. Người không có quyền review: 403. Proposal đã được xử lý hoặc version cũ: 409. Payload không hợp lệ: 400. CANCELLED có thể được tạo bởi luồng hợp nhất hồ sơ; không suy ra có nút hủy/API cancel trong phạm vi hiện tại.

**Nghiệm thu.** Gửi đề xuất không làm đổi graph; reject không sửa đối tượng; approve sửa đúng một lần và có audit; approve stale/cycle không lưu review thành công; người gửi không đọc đề xuất của người khác. Quyền duyệt thuộc chủ sở hữu, không có quy tắc cấm owner duyệt đề xuất do chính mình gửi trong contract hiện tại.

<!-- pagebreak -->
### 3.7 Life Events

#### 3.7.1 Quản lý và xem sự kiện cuộc đời (UC-12, UC-13)

**Trigger và actor.** Chủ sở hữu mở tab Sự kiện của một hồ sơ để thêm, sửa hoặc gỡ một mốc; người có quyền xem mở dòng thời gian. Chức năng dưới đây là yêu cầu bổ sung trên nền Event hiện có, chưa phải API đã triển khai.

**FR-LE-01 – Mốc sự kiện.** Mỗi sự kiện cuộc đời gắn đúng một FamilyMember thuộc cây và clan của request. Gồm tên 1–255 ký tự, loại sự kiện, mô tả tối đa 5.000 ký tự, ngày có độ chính xác, địa điểm tùy chọn và visibility. Timeline hiển thị BIRTH, DEATH, MARRIAGE, DIVORCE, EDUCATION, CAREER, MIGRATION, OTHER. API sự kiện nhập tay chỉ chấp nhận EDUCATION/CAREER/MIGRATION/OTHER; các mốc còn lại đọc từ hồ sơ/quan hệ.

**FR-LE-02 – Tính nhất quán.** Mốc sinh/mất và hôn nhân trên timeline đọc từ hồ sơ/quan hệ làm nguồn chính. Không cho nhập bản sao có nội dung mâu thuẫn như một nguồn chính thứ hai. Yêu cầu thay đổi ngày sinh/mất hoặc hôn nhân phải dẫn tới API hồ sơ/quan hệ tương ứng. Các sự kiện EDUCATION/CAREER/MIGRATION/OTHER được CRUD độc lập; hệ thống phân biệt rõ mốc suy ra và sự kiện nhập tay.

**FR-LE-03 – Ngày và thứ tự.** Dùng GenealogyDate cho sự kiện chỉ biết năm/tháng/ngày hoặc ngày âm; dùng startTime/endTime cho lịch có giờ chính xác. Nếu đồng thời gửi hai biểu diễn, chúng phải nhất quán. Không bịa giờ 00:00 để thể hiện thời điểm chưa biết. Từ chối khi dữ liệu chứng minh chắc chắn ngày kết thúc trước ngày bắt đầu; ngày thiếu giữ tính bất định. Sự kiện chưa biết ngày hiển thị nhóm riêng; cùng khoảng thời gian sắp thứ tự ổn định theo ID, không ngụ ý biết thứ tự thực tế.

**FR-LE-04 – Quyền.** Chỉ chủ sở hữu ghi. Quyền đọc là giao của tree, member và event; sự kiện không làm lộ hồ sơ RESTRICTED. Location nếu được chọn phải cùng clan và được phép sử dụng. Thành viên đọc không được thao tác CRUD dù ẩn/hiện nút sai trên frontend.

**FR-LE-05 – Ghi và gỡ.** PATCH/DELETE có expectedVersion, kiểm quyền và khóa cây trước kiểm/ghi; ghi audit trong transaction. Nếu Event đang có notification rule, donation, media hoặc tham chiếu khác, không xóa dây chuyền: trả 409 để xử lý phụ thuộc theo module phụ trách. Xóa thành công trả 204; dữ liệu lịch sử vẫn giữ metadata thao tác.

**FR-LE-06 – Dòng thời gian.** GET có phân trang, chỉ trả sự kiện được phép và đánh dấu nguồn PROFILE, RELATIONSHIP hoặc EVENT. Không gửi thông báo, không tự chuyển lịch âm và không tự lên lịch giỗ. Đề xuất thay đổi sự kiện qua Change Request chưa nằm trong ba action hiện có.

**Nghiệm thu.** Tạo/sửa/xóa sự kiện nhập tay; chặn cross-tree/cross-clan; kiểm quyền RESTRICTED; chặn stale update; ngày chỉ biết năm vẫn giữ nguyên độ chính xác; mốc sinh trên timeline cập nhật theo hồ sơ; xóa Event có donation phải bị từ chối. Cần bổ sung DTO, service, controller, migration và test trước khi tuyên bố hoàn thành module.

<!-- pagebreak -->
### 3.8 Audit History

#### 3.8.1 Ghi và tra cứu lịch sử (UC-14)

**Trigger và actor.** Hệ thống tự ghi sau thao tác nghiệp vụ hợp lệ; chủ sở hữu mở Lịch sử của cây. Thành viên thường không được truy cập API history.

**FR-AH-01 – Dữ liệu lịch sử.** Mỗi bản ghi có cây, actor từ JWT, actionType, entityType, entityId, createdAt và metadata phiên bản trước/sau. Các thao tác hồ sơ, quan hệ và luồng duyệt phải truy vết được. API không cho client tự tạo, sửa hoặc xóa lịch sử.

**FR-AH-02 – Đồng nhất transaction.** Audit đi cùng commit nghiệp vụ. Validation thất bại hoặc transaction rollback không tạo một lịch sử thành công giả. Duyệt thành công ghi riêng audit cho proposal và audit mutation cho đối tượng. Hiện chưa có correlationId để tự động nối hai bản ghi thành một chuỗi thay đổi.

**FR-AH-03 – Giảm dữ liệu nhạy cảm.** oldValue/newValue dùng cho metadata phiên bản, không mặc định lưu bản sao tên, ngày sinh/mất, tiểu sử, tài liệu nguồn, URL ký hoặc token. Lịch sử hiện tại hỗ trợ truy vết thao tác; không phải chức năng xem toàn bộ diff nội dung hoặc khôi phục phiên bản tự động.

**FR-AH-04 – Tra cứu.** Trả danh sách phân trang trong cây theo thứ tự mới nhất, size tối đa 100. Kiểm owner trước truy vấn và count. Trả actorId/action/entity/version để giao diện trình bày; không mở hồ sơ tài khoản khác chỉ vì actorId xuất hiện trong lịch sử.

**FR-AH-05 – Phủ thao tác mở rộng.** Khi bổ sung sửa thông tin cây, quyền cây và Life Events, phải bổ sung audit tương ứng. Cây đã có audit là cây có tham chiếu; không được hard-delete để mất dấu lịch sử. Thời hạn lưu, sao lưu và quy trình xóa dữ liệu cần thống nhất trong vận hành.

**Nghiệm thu.** Một cập nhật thành công có actor và phiên bản đúng; request giả actor không đổi người ghi; request thất bại không để lại audit thành công; thành viên/outsider không đọc history; oldValue/newValue không chứa PII của hồ sơ. Không tuyên bố audit chống sửa bởi DBA hoặc có chữ ký chống can thiệp khi chưa có cơ chế riêng.

<!-- pagebreak -->
## 4. Non-Functional Requirements

### 4.1 External Interfaces

| Giao diện | Yêu cầu |
|---|---|
| Frontend ↔ BE 1 | REST JSON UTF-8 dưới /api/v1; JWT Bearer trên endpoint bảo vệ; giữ ApiResponse/PageResponse hiện có. |
| Tài khoản và họ tộc | Dùng principal đã xác thực, owner_id lưu trong DB và membership ACTIVE. Không nhận quyền từ payload. |
| Cơ sở dữ liệu | PostgreSQL cho môi trường kiểm thử tích hợp/triển khai; Flyway quản lý schema, Hibernate validate ở profile postgres. |
| Lưu trữ chứng cứ | Metadata và URL tải tuân ACL; không đưa URL riêng tư vào audit/log hoặc kết quả của người không có quyền. |
| Tài liệu API | Đồng bộ controller/DTO/OpenAPI; tham số, enum, mã lỗi và ví dụ phải khớp cùng phiên bản. |

Ngày chính xác truyền dạng YYYY-MM-DD; timestamp phải công bố múi giờ. Ngày gia phả không đầy đủ truyền cấu trúc có calendar/precision và thành phần biết được. asOf mặc định theo ngày Việt Nam của nghiệp vụ. HTTP 204 không có body; không suy body.status luôn trùng HTTP nếu chưa chuẩn hóa wrapper hiện tại.

### 4.2 Quality Attributes

Các ngưỡng hiệu năng và vận hành dưới đây là **mục tiêu nghiệm thu đề xuất**, cần đo trên môi trường được thống nhất; không phải kết quả benchmark mới.

| ID | Thuộc tính | Tiêu chí chấp nhận và phương pháp kiểm |
|---|---|---|
| NFR-01 | Bảo mật dữ liệu | Mọi read/count/path kiểm quyền; toàn bộ test cross-tree, hidden-node, forged role và no-JWT phải pass. HTTPS tại cổng triển khai; không log token/PII. |
| NFR-02 | Tính toàn vẹn | 0 chu trình accepted, 0 apply kép, 0 ghi đè stale trong các kịch bản đồng thời trên PostgreSQL; xác minh trạng thái DB sau test. |
| NFR-03 | Nhất quán đọc | Graph/kinship dùng snapshot nhất quán; không trộn node/cạnh từ các thời điểm cập nhật khác nhau; giới hạn có cờ báo rõ. |
| NFR-04 | Hiệu năng đọc | Mục tiêu p95 ≤500 ms cho đọc/search, ≤1.500 ms cho kinship trong cây 10.000 hồ sơ; đo 20 người dùng đồng thời trong 10 phút sau warm-up. |
| NFR-05 | Môi trường đo | Ghi CPU/RAM/JDK/DB, dataset, số cạnh và cấu hình pool; đề xuất baseline 4 vCPU/8 GB RAM. Báo riêng lỗi, throughput, p95 và tỷ lệ chạm budget. |
| NFR-06 | Khả năng phục hồi | Lỗi DB/validation không commit một phần; backup hằng ngày và diễn tập restore; mục tiêu RPO ≤24 giờ, RTO ≤4 giờ cho môi trường triển khai. |
| NFR-07 | Khả dụng | Mục tiêu 99,5% thời gian/tháng ngoài bảo trì đã thông báo; thu thập bằng health/monitoring, không coi test unit là bằng chứng SLA. |
| NFR-08 | Dễ sử dụng | Lỗi chỉ rõ trường/nhóm lỗi, không mất dữ liệu nhập; kết quả bất định không hiển thị như đã xác định; toàn bộ tiếng Việt hiển thị đúng Unicode. |
| NFR-09 | Khả năng bảo trì | Modular monolith theo domain; input validator tách invariant dưới lock; dùng service chung cho direct edit và approve; không nhân đôi luật nghiệp vụ. |
| NFR-10 | Kiểm thử và phát hành | Unit + HTTP integration + PostgreSQL concurrency/constraint pass; mỗi thay đổi nghiệp vụ có case hợp lệ, sai dữ liệu và trái quyền tương ứng. |

Mọi benchmark bị SEARCH_LIMIT_REACHED phải được báo cùng tỷ lệ giới hạn, không dùng để khẳng định thuật toán đã xử lý đầy đủ toàn cây. H2 hỗ trợ phản hồi nhanh nhưng không thay thế kiểm tra constraint và khóa đồng thời trên PostgreSQL.

<!-- pagebreak -->
## 5. Requirement Appendix

### 5.1 Business Rules

| ID | Quy tắc |
|---|---|
| BR-01 | Mỗi cây thuộc một Clan; quyền quản trị theo persisted clan.owner_id. |
| BR-02 | Tất cả read/write gia phả yêu cầu JWT; PUBLIC/guest access không nằm trong baseline. |
| BR-03 | User không đồng nhất FamilyMember; CRUD hồ sơ không tự liên kết tài khoản. |
| BR-04 | Hai đầu mút quan hệ phải thuộc cùng cây; không có self-edge. |
| BR-05 | Ancestry ACCEPTED không có chu trình; SPOUSE/PARTNER không là cạnh ancestry. |
| BR-06 | Cha mẹ sinh học kiểm cardinality theo vai trò; nuôi/pháp lý không bị gộp vào giới hạn hai cha mẹ. |
| BR-07 | Không kết luận cùng cha khác mẹ khi một bên chưa biết mẹ; không suy cha/mẹ từ hôn phối. |
| BR-08 | Phối ngẫu dùng cặp canonical và episode; tái hôn không xóa lịch sử hôn nhân trước. |
| BR-09 | PROPOSED/DISPUTED/REJECTED không tự trở thành bằng chứng accepted trong suy luận. |
| BR-10 | Ngày thiếu giữ độ chính xác; không tự điền ngày, chuyển lịch âm hoặc dùng createdAt làm ngày hiệu lực. |
| BR-11 | Từ chối chronology chắc chắn không hợp lệ; tuổi cha mẹ ngoài khoảng tham chiếu chỉ cảnh báo khi phù hợp, không thay luật pháp. |
| BR-12 | Scope phải áp dụng trước search/count/traversal; dữ kiện kín không được dùng làm cầu nối suy luận. |
| BR-13 | Mọi mutation cấu trúc giữ khóa cây qua check→write; expectedVersion chặn dữ liệu client cũ. |
| BR-14 | Đề xuất chỉ có tác dụng sau APPROVED; duyệt và apply là một transaction. |
| BR-15 | REQUEST_CHANGES tạo DRAFT; client gửi proposal mới sau chỉnh sửa theo contract hiện tại. |
| BR-16 | Danh xưng đi sau quan hệ/proof; thiếu thông tin dùng mô tả, không đoán thứ bậc từ tuổi cháu. |
| BR-17 | Không tìm thấy quan hệ không đồng nghĩa không họ hàng; hết budget phải công khai giới hạn. |
| BR-18 | Archive giữ tham chiếu; hard-delete hồ sơ bị chặn khi còn phụ thuộc nghiệp vụ. Cây có hồ sơ, đề xuất hoặc audit không được hard-delete. |
| BR-19 | Audit lấy actor server-side, lưu metadata cần thiết và không mặc định sao chép PII. |
| BR-20 | Life Event và phạm vi cây phải tuân quyền giao nhau; timeline không tự cập nhật cha mẹ/hôn nhân. |

### 5.2 Common Requirements

**CR-01.** ID từ path/query/body đều phải được kiểm scope, không chỉ kiểm tồn tại. Đối tượng không có hoặc không được phép xem sử dụng phản hồi không tiết lộ dữ liệu; quyền ghi sai trong scope đã biết trả 403 theo contract.

**CR-02.** PATCH có allowlist, quy tắc omission/null rõ ràng và expectedVersion khi contract yêu cầu. Không tự ép kiểu JSON sai thành giá trị hợp lệ. Thông báo lỗi không chứa raw SQL, stack trace hoặc thông tin riêng của đối tượng khác.

**CR-03.** Phân trang page ≥0, size 1–100 trừ endpoint có giới hạn riêng. Thứ tự ổn định để giảm nhảy kết quả. Danh sách trả rỗng là 200; không biến không có kết quả thành lỗi 404 của collection.

**CR-04.** Giữ mô hình module/familytree và module/event cho nghiệp vụ tương ứng; common chỉ chứa hạ tầng dùng chung. Không tạo các package controller/service/repository/entity toàn cục mới. Ghi transaction, constraint và mã lỗi thống nhất với API hiện có.

### 5.3 Application Messages List

MSG là mã tham chiếu thông điệp giao diện trong SRS, không khẳng định backend hiện đã trả các mã MSG này. Frontend ánh xạ HTTP/errorCode thực tế sang câu phù hợp; các thông điệp không tiết lộ dữ liệu ngoài quyền.

| Mã | Ngữ cảnh | Nội dung hiển thị đề xuất |
|---|---|---|
| MSG-01 | Tạo/cập nhật thành công | Đã lưu thông tin gia phả. |
| MSG-02 | Danh sách rỗng | Không có kết quả phù hợp trong phạm vi bạn được xem. |
| MSG-03 | Thiếu/sai dữ liệu | Vui lòng kiểm tra các trường được đánh dấu. |
| MSG-04 | Hết phiên/401 | Vui lòng đăng nhập để tiếp tục. |
| MSG-05 | Ghi trái quyền/403 | Bạn không có quyền thực hiện thao tác này. |
| MSG-06 | Không có/không được xem/404 | Không tìm thấy dữ liệu yêu cầu. |
| MSG-07 | Xung đột version/409 | Dữ liệu đã thay đổi. Hãy tải lại và kiểm tra trước khi lưu. |
| MSG-08 | Quan hệ tạo chu trình | Quan hệ này tạo vòng lặp tổ tiên–hậu duệ. Vui lòng kiểm tra lại. |
| MSG-09 | Còn tham chiếu/409 | Không thể xóa vì dữ liệu đang được sử dụng. |
| MSG-10 | Gửi đề xuất | Đã gửi đề xuất và đang chờ xét duyệt. |
| MSG-11 | Duyệt thành công | Đã duyệt và áp dụng thay đổi. |
| MSG-12 | UNDETERMINED | Chưa đủ dữ liệu được phép xem để xác định quan hệ. |
| MSG-13 | AMBIGUOUS | Có nhiều khả năng hoặc thông tin chưa thống nhất. |
| MSG-14 | SEARCH_LIMIT_REACHED | Đã chạm giới hạn tìm kiếm; kết quả có thể chưa đầy đủ. |
| MSG-15 | Dịch vụ chưa sẵn sàng/503 | Chức năng tạm thời chưa sẵn sàng. Vui lòng thử lại sau. |

<!-- pagebreak -->
### 5.4 API Catalogue

Tiền tố chung: /api/v1. Ký hiệu {treeId}, {id} là path parameter. Các bảng phân biệt route đã có và route đề xuất; phương thức/status được ghi ở mức HTTP. Với các GET bên dưới, phản hồi thành công là 200; collection dùng phân trang khi contract hỗ trợ.

#### 5.4.1 API hiện có

| Nhóm | Method và route | Chức năng |
|---|---|---|
| Family Tree | POST /family-trees | Tạo cây; 201. |
| Family Tree | GET /family-trees?clanId=…; GET /family-trees/{id} | Danh sách/chi tiết cây. |
| Family Tree | PATCH /family-trees/{id}/settings | Cập nhật cấu hình và version; 200. |
| Family Tree | DELETE /family-trees/{id} | Xóa cây đủ điều kiện; 204 hoặc 409. |
| Member | POST /family-members | Tạo hồ sơ trong familyTreeId; 201. |
| Member | GET /family-members?familyTreeId=…; GET /family-members/{id} | Danh sách/chi tiết hồ sơ. |
| Member | PATCH /family-members/{id} | Cập nhật hồ sơ có expectedVersion; 200. |
| Member | DELETE /family-members/{id} | Xóa hồ sơ đủ điều kiện; 204 hoặc 409. |
| Member | GET /family-trees/{treeId}/members/search; GET …/members/suggestions | Tìm kiếm/gợi ý trong cây. |
| Lifecycle | POST /family-trees/{treeId}/members/{id}/archive; POST …/{id}/restore | Lưu trữ/khôi phục có version; 200. |
| Relationship | POST /family-trees/{treeId}/relationships | Tạo quan hệ; 201. |
| Relationship | GET /family-trees/{treeId}/relationships; GET …/relationships/{id} | Danh sách/chi tiết quan hệ. |
| Relationship | PATCH /family-trees/{treeId}/relationships/{id} | Sửa dữ kiện/trạng thái; 200. |
| Graph | GET /family-trees/{treeId}/graph | Snapshot đồ thị được phép xem. |
| Kinship | GET /family-trees/{treeId}/kinship | Quan hệ, danh xưng, proof và completeness. |
| Change Request | POST /family-trees/{treeId}/proposals | Gửi đề xuất; 201. |
| Change Request | GET /family-trees/{treeId}/proposals; GET …/proposals/{id} | Danh sách/chi tiết có scope. |
| Change Request | POST /family-trees/{treeId}/proposals/{id}/review | Duyệt/từ chối/yêu cầu sửa; 200. |
| Audit History | GET /family-trees/{treeId}/history | Lịch sử metadata; owner-only. |

Các route “…/” kế thừa nguyên prefix cây ngay trước nó. POST/GET/DELETE sibling-orders là API hỗ trợ thứ bậc đã có; account-links/evidence/privacy/merge là chức năng liên quan nhưng không mở rộng phạm vi bảy nhóm chính trong tài liệu này.

#### 5.4.2 API cần bổ sung

| Yêu cầu | Hợp đồng route đề xuất | Dữ liệu/chính sách |
|---|---|---|
| FR-FT-03, 04 | PATCH /family-trees/{id} | expectedVersion và name/description/avatarUrl/visibility; owner-only; 200. |
| FR-CR-03 | Mở rộng GET /family-trees/{treeId}/proposals/{id} | Thêm reviews[] gồm reviewerId, decision, comment, createdAt; giữ ACL chi tiết đề xuất. |
| FR-LE-01, 04, 05 | POST /family-trees/{treeId}/members/{memberId}/life-events | Sự kiện nhập tay, kiểm same-clan/member; 201. |
| FR-LE-06 | GET /family-trees/{treeId}/members/{memberId}/timeline | Hợp nhất mốc PROFILE/RELATIONSHIP/EVENT theo quyền; 200. |
| FR-LE-01, 04 | GET /family-trees/{treeId}/members/{memberId}/life-events/{eventId} | Chi tiết sự kiện nhập tay; 200. |
| FR-LE-03, 05 | PATCH /family-trees/{treeId}/members/{memberId}/life-events/{eventId} | expectedVersion; kiểm ngày, scope và phụ thuộc; 200. |
| FR-LE-05 | DELETE /family-trees/{treeId}/members/{memberId}/life-events/{eventId}?expectedVersion=… | Xóa đủ điều kiện; 204; có tham chiếu/version cũ: 409. |

Route là hợp đồng đề xuất để nhóm thống nhất; không gọi như API đã tồn tại. Việc đặt controller cho Life Events phải giữ business service trong module/event, kiểm quyền cây qua ranh giới service rõ ràng.

#### 5.4.3 Ví dụ request

**Tra cứu hai chiều.** GET /api/v1/family-trees/10/kinship?fromMemberId=101&toMemberId=102&mode=FAMILY&asOf=2026-10-17&maxDepth=20&maxPaths=5. Các ID chỉ minh họa; caller phải có quyền đối với cây và cả hai hồ sơ.

**PATCH hồ sơ.** Body: {"expectedVersion":3,"fullName":"Nguyễn Văn An"}. Nếu version hiện tại khác 3, trả xung đột; không tự retry ghi đè.

**Review đề xuất.** Body: {"expectedVersion":1,"decision":"APPROVED","comment":"Đã đối chiếu tài liệu gia đình."}. expectedVersion này thuộc proposal; payload PATCH bên trong proposal vẫn phải kiểm version của đối tượng đích.

<!-- pagebreak -->
### 5.5 Unit Test và Integration Test

Unit test kiểm thuật toán/ngày/thứ bậc độc lập hạ tầng. Integration test gọi HTTP qua JWT/filter thật, service và DB; chỉ mock dịch vụ bên ngoài khi cần. Test race/constraint phải chạy lại trên PostgreSQL với database test riêng, không dùng dữ liệu thật của gia đình.

Các TC dưới đây là kế hoạch nghiệm thu cần đáp ứng. Nhãn Unit/Integration chỉ cấp kiểm thử, không khẳng định đã có đủ test hoặc đã thực chạy; các chức năng mới phải bổ sung test mới. Đặc biệt cần bổ sung kiểm nhận xét review và các quyết định REQUEST_CHANGES trước nghiệm thu toàn luồng.

| ID | Yêu cầu / UC | Cấp kiểm thử | Kịch bản và kết quả mong đợi |
|---|---|---|---|
| TC-01 | FR-FT-01 / UC-01 | Integration | Owner tạo cây đúng clan: 201; non-owner không tạo được. |
| TC-02 | FR-FT-02 / UC-02 | Integration | No-JWT bị từ chối; outsider không đọc/count dữ liệu cây khác. |
| TC-03 | FR-FT-03 / UC-02 | Integration mới | PATCH tên với version cũ: 409, tên/version không bị ghi đè. |
| TC-04 | FR-FT-04 / UC-02 | Integration mới | Cây RESTRICTED: member không xem qua detail/search/graph/kinship/proposal. |
| TC-05 | FR-FT-06 / UC-03 | Integration | Cây mới trống xóa 204; cây có audit trả 409. |
| TC-06 | FR-MB-01, 02 / UC-04 | Unit + Integration | Tên một ký tự, Unicode, ngày chỉ biết năm và UNKNOWN lưu đúng. |
| TC-07 | FR-MB-02, 03 / UC-04 | Unit + Integration | Mất chắc chắn trước sinh: từ chối; ngày âm/không đủ không bị bịa ngày dương. |
| TC-08 | FR-MB-03 / UC-04 | Integration | Payload nhiều trường có một lỗi: không đổi trường nào, không có audit thành công. |
| TC-09 | FR-MB-04, 05 / UC-05 | Integration | Alias/hồ sơ RESTRICTED không xuất hiện trong search, suggestion hoặc count của member. |
| TC-10 | FR-MB-05 / UC-05 | Unit + Integration | Tìm có/không dấu, đ/Đ; nhiều alias không nhân kết quả; rank trước paging. |
| TC-11 | FR-MB-07 / UC-04 | Integration | Archive ẩn mặc định, restore có version; xóa có phụ thuộc trả 409. |
| TC-12 | FR-RL-01, 05 / UC-06 | Unit + Integration | Self-edge/cross-tree bị chặn; parent canonical đúng chiều. |
| TC-13 | FR-RL-05, 06 / UC-06 | Unit + Integration | A→B→C rồi C→A bị chặn; phối ngẫu không bị coi là cycle ancestry. |
| TC-14 | FR-RL-07 / UC-06 | PostgreSQL race | A→B và B→A đồng thời: tối đa một accepted, DB cuối không cycle. |
| TC-15 | FR-RL-02 / UC-06 | Integration + SQL | A–B và B–A cùng episode không duplicate; episode khác hợp lệ được giữ. |
| TC-16 | FR-RL-05 / UC-06 | Unit + Integration | Chặn BIO parent chắc chắn không lớn hơn con; không áp luật này cho adoptive. |
| TC-17 | FR-KS-01 / UC-07, 08 | Integration | Đường duy nhất đi qua node/cạnh kín không được dùng cho kết quả caller. |
| TC-18 | FR-KS-02, 03 / UC-08 | Unit | Chung cha/mẹ thiếu dữ kiện, nhiều tổ tiên chung, nhiều tuyến độc lập cho kết quả đúng. |
| TC-19 | FR-KS-04, 08 / UC-08 | Unit + Integration | Không tuyến → UNDETERMINED; budget hết → SEARCH_LIMIT_REACHED, không báo đầy đủ. |
| TC-20 | FR-KS-05, 06 / UC-08 | Unit | Cậu ít tuổi hơn cháu vẫn đúng vai; đảo A/B đảo đúng lời gọi. |
| TC-21 | FR-KS-06, 07 / UC-08 | Unit + Integration | Thứ bậc thiếu/mâu thuẫn giữ mô tả; query preset không đổi settings/version. |
| TC-22 | FR-KS-02, 08 / UC-08 | Unit + Integration | Con nuôi/cháu huyết thống giữ nhiều cơ sở; asOf xét từng episode. |
| TC-23 | FR-CR-01, 02 / UC-09 | Integration | Gửi PENDING không đổi member/relationship; payload lạ/status tự cấp bị chặn. |
| TC-24 | FR-CR-03 / UC-10 | Integration | Proposer không đọc payload người khác; owner xem đúng cây. |
| TC-25 | FR-CR-04, 05 / UC-11 | Integration | Approve áp dụng; reject không áp dụng; request-changes thành DRAFT. |
| TC-26 | FR-CR-05, 06 / UC-11 | Integration + race | Stale/cycle rollback review; double approve chỉ apply một lần. |
| TC-27 | FR-LE-01, 03 / UC-12 | Unit + Integration mới | CRUD sự kiện năm-only/ngày chính xác đúng dữ liệu; ngày sai bị chặn. |
| TC-28 | FR-LE-04, 05 / UC-12 | Integration mới | Cross-tree, private và stale bị chặn; Event có donation không bị xóa cascade. |
| TC-29 | FR-LE-02, 06 / UC-13 | Integration mới | Timeline lấy sinh/mất từ profile; không có nguồn chính mâu thuẫn; ẩn mốc riêng tư. |
| TC-30 | FR-AH-01, 02 / UC-14 | Integration | Actor/version đúng; transaction lỗi không để audit thành công. |
| TC-31 | FR-AH-03, 04 / UC-14 | Integration | History owner-only; không có tên/ngày/URL ký/token trong payload lịch sử. |
| TC-32 | NFR-04, 05 | Performance mới | Đo p95/throughput/error/budget theo dataset và môi trường công bố. |

**Điều kiện hoàn tất kỹ thuật.** Chạy mvn clean install trên từng phần thay đổi; ghi số test thực chạy, fail/error/skip và môi trường. Tiếp đó kiểm PostgreSQL với Flyway + Hibernate validate, ràng buộc SQL và các race trọng yếu. Test mới cho phần chưa triển khai chỉ được đánh dấu pass sau khi code và execution report tồn tại.

**Bằng chứng lịch sử.** memory.md ghi ngày 14/10/2026 full suite H2 và PostgreSQL 17.10 đều 770/770 pass, 74 suite, không fail/error/skip. Đây là tổng toàn backend tại lần chạy được ghi, không phải 770 test riêng BE 1, không phải số test vừa chạy cho tài liệu và không bao phủ API Life Events chưa triển khai.

<!-- pagebreak -->
### 5.6 Truy vết và tiêu chí bàn giao

| Nhóm yêu cầu | Use case | Rule chính | Test |
|---|---|---|---|
| FR-FT-01…06 | UC-01…03 | BR-01, 02, 13, 18 | TC-01…05 |
| FR-MB-01…07 | UC-04, 05 | BR-03, 10, 12, 13, 18 | TC-06…11 |
| FR-RL-01…08 | UC-06 | BR-04…11, 13 | TC-12…16 |
| FR-KS-01…08 | UC-07, 08 | BR-07, 10, 12, 16, 17 | TC-17…22 |
| FR-CR-01…06 | UC-09…11 | BR-09, 13…15 | TC-23…26 |
| FR-LE-01…06 | UC-12, 13 | BR-10, 12, 13, 18, 20 | TC-27…29 |
| FR-AH-01…05 | UC-14 | BR-13, 14, 18, 19 | TC-30, 31 |
| NFR-01…10 | Xuyên suốt | Quyền, nhất quán, vận hành | Security/DB regression và TC-32 |

Bàn giao BE 1 gồm: đặc tả và ERD; API/DTO/error contract; code đúng ranh giới module; validation/cycle và khóa đồng thời; unit/integration test; kết quả build có ngày/môi trường; danh sách giới hạn còn lại. ERD trong báo cáo là sơ đồ phục vụ đặc tả; file ERD tổng thể của dự án được quản lý riêng.

### 5.7 Trạng thái triển khai và phần cần hoàn thiện

| Nhóm | Hiện trạng đối chiếu 17/10/2026 | Phần còn lại trong SRS |
|---|---|---|
| Family Tree | Có tạo/xem/xóa có điều kiện và PATCH settings. | API sửa name/description/avatar; trường và enforcement visibility cấp cây. |
| Member | Có CRUD, ngày mở rộng, alias, search, archive/restore và kiểm quyền. | Tích hợp màn hình, nghiệm thu dữ liệu thực tế theo policy gia đình. |
| Relationship | Có POST/GET/PATCH, status/episode, validation và kiểm cycle dưới lock. | Nghiệm thu bộ tình huống gia đình; không có DELETE quan hệ trong baseline. |
| Kinship Resolver | Có BLOOD/FAMILY, proof, thời gian, danh xưng hai chiều, preset/override. | Nghiệm thu văn hóa xưng hô; không cam kết bao phủ mọi vùng/tập quán. |
| Change Request | Có ba action, submit/list/detail/review, apply nguyên tử và chống duyệt kép. | Bổ sung nhận xét review trong response chi tiết; UI duyệt; draft sửa bằng proposal mới; chưa có event-action/cancel endpoint. |
| Life Events | Có Event entity và repository; birth/death/deathAnniversary nằm trong hồ sơ. | CRUD/timeline API, DTO/service, dữ liệu mở rộng, quyền/version/audit và test. |
| Audit History | Có metadata audit và GET history owner-only. | Phủ thêm tree-edit/visibility/Life Events khi các chức năng được triển khai. |
| Non-functional | Có regression và benchmark lịch sử trong repository. | Đo lại theo cấu hình nghiệm thu; xác nhận backup/restore và SLA triển khai. |

Thứ tự hoàn thiện đề nghị: chốt quyền cấp cây và hợp đồng Life Events; triển khai từng slice kèm migration thích hợp; bổ sung kiểm thử/audit; tích hợp frontend; nghiệm thu hiệu năng và dữ liệu gia đình. Không sửa/xóa migration đã apply để hoàn thiện phần thiếu.

### 5.8 Tài liệu và nguồn đối chiếu

| Mã | Nguồn trong dự án | Nội dung sử dụng |
|---|---|---|
| REF-01 | Mẫu Report 3 – Software Requirement Specification do nhóm cung cấp | Bố cục báo cáo, actor/use case, functional/NFR và phụ lục. |
| REF-02 | memory.md; AGENTS.md | Kiến trúc, quyết định, giới hạn và kết quả test lịch sử. |
| REF-03 | docs/genealogy-search-api-contract.md | Quyền, API, graph, kinship, proposal và audit. |
| REF-04 | docs/genealogy-search-test-report.md; docs/genealogy-search-benchmark-2026-10-04.md | Phương pháp/kết quả kiểm thử và giới hạn benchmark lịch sử. |
| REF-05 | src/main/java/com/company/project/module/familytree/ | Controller, DTO, entity, service, invariant và resolver thực tế. |
| REF-06 | src/main/java/com/company/project/module/event/ | Event entity/repository và phạm vi Life Events hiện có. |
| REF-07 | src/main/resources/db/migration/V1__baseline.sql | Khóa, bảng và constraint phục vụ ERD/thiết kế dữ liệu. |
| REF-08 | src/test/java/com/company/project/module/familytree/ | Unit/integration test nghiệp vụ và các kịch bản hồi quy. |

