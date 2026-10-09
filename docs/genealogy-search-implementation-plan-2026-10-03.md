# Kế hoạch cây gia phả và tìm kiếm quan hệ Việt Nam

Ngày lập: 03/10/2026. Cập nhật 04/10/2026: backend/API đã triển khai trên main modular 65f8d77; frontend hoãn theo yêu cầu. Full sau review: H2/PG16.15 609/609 PASS; PG17.10 trước review 607/607 PASS. Chi tiết nghiệm thu và phần cần xác nhận thực tế tại [báo cáo kiểm thử](genealogy-search-test-report.md).

Backlog triển khai code theo task, file, API, phụ thuộc và test: [genealogy-search-code-plan-2026-10-03.md](genealogy-search-code-plan-2026-10-03.md).

Phạm vi đã được người dùng xác nhận: (1) tìm hồ sơ thành viên; (2) tra quan hệ và vai vế giữa hai người. Kế hoạch bao gồm nền dữ liệu, API, hiển thị cây, quyền truy cập và tiêu chí nghiệm thu. Các lựa chọn ghi “đề xuất” chưa phải quyết định đã chốt của dự án.

Phạm vi đã loại bỏ theo xác nhận của người dùng: quản lý nhánh/chi và chức danh trưởng chi/trưởng họ. Không bổ sung entity, trường hồ sơ, bộ lọc hoặc quyền hệ thống cho các tính năng này. Các tuyến cha/mẹ và tổ tiên vẫn là dữ liệu để tính quan hệ giữa hai người.

Mục tiêu “đầy đủ trường hợp” được cụ thể hóa bằng danh mục quy tắc, tình huống kiểm thử và cơ chế trả kết quả chưa xác định. Không có một bộ xưng hô duy nhất đúng cho mọi gia đình, vùng miền và cộng đồng Việt Nam; trường hợp ngoài bộ từ vựng vẫn phải trả đường quan hệ có giải thích, không đoán tên gọi.

## 1. Hiện trạng tại thời điểm lập kế hoạch

Bảng và đường dẫn khảo sát bên dưới là snapshot trước khi lấy main modular và triển khai; không phải trạng thái code hiện tại. Code mới nằm trong `module/familytree`, hạ tầng dùng `common/*`. Trạng thái cuối được ghi ở checklist G00–G17 và báo cáo kiểm thử.

| Thành phần | Hiện trạng | Việc cần làm |
|---|---|---|
| FamilyTree / FamilyMember | Có create, detail, list, delete; chưa có update, search, graph, kinship | Mở rộng slice hiện hữu |
| FamilyRelationship | Chỉ entity với fromMember, toMember, relationshipType, description | Xây repository, service, validation, controller, DTO, mapper |
| Phân quyền | JWT yêu cầu đăng nhập; service tree/member chưa gọi ClanAuthorization | Kiểm tra quyền theo clan/tree ở mọi đường đọc và ghi, gồm API cũ |
| Hồ sơ | fullName, gender, LocalDate sinh/mất, biography, hometown, avatarUrl, generationLevel, user | Bổ sung tên khác, độ chính xác ngày, trạng thái sống, nguồn và quyền riêng tư |
| userId | Request tạo member có thể liên kết bất kỳ User tồn tại | Tách luồng nhận/liên kết hồ sơ có xác nhận |
| Quan hệ | Enum có cả chiều nuôi, anh chị em và ông bà–cháu; chưa có ràng buộc đồ thị | Chuẩn hóa cạnh gốc, loại bỏ mâu thuẫn do lưu cạnh suy diễn |
| Xóa | Hard delete, chưa xử lý đầy đủ tham chiếu | Archive thông thường; quy trình xóa dữ liệu và merge riêng |
| Kiểm thử | Tree/member có happy path Mockito; chưa thấy bộ test search/quan hệ/phân quyền cây | Xây bộ fixture và integration test theo ma trận bên dưới |
| Frontend | Chưa thấy dự án frontend trong repository được khảo sát | Chốt API trước; phần UI là đầu việc riêng |

Các vị trí kiểm chứng trong repository:

- src/main/java/com/company/project/service/impl/FamilyMemberServiceImpl.java:39 — kiểm tra ngày; :45 — liên kết user; :71 — xóa.
- src/main/java/com/company/project/dto/request/CreateFamilyMemberRequest.java:33 — generationLevel; :34 — userId.
- src/main/java/com/company/project/service/impl/FamilyTreeServiceImpl.java:58 — xóa cây.
- src/main/java/com/company/project/entity/FamilyMember.java:48 — các tham chiếu evidence/relationship/event/media.
- src/main/java/com/company/project/entity/FamilyRelationship.java — mô hình cạnh hiện tại.
- memory.md — quyết định bỏ cache, giữ slice chuẩn, baseline một lần trong giai đoạn base.

Đây là kết quả đọc source, không phải kết quả tái hiện lỗ hổng hay chạy test. Con số 366/366 trong memory.md là lịch sử phiên trước; phiên lập kế hoạch này không chạy Maven. Báo cáo ngày 16/09 và một số đoạn tổng quan memory.md đã cũ (ví dụ JWT/cache); ưu tiên code hiện tại và quyết định mới hơn.

## 2. Nền tảng nghiệp vụ

1. Dữ liệu gia phả là đồ thị quan hệ; “cây” là cách trình bày. Một người có thể có nhiều nhánh tổ tiên, nhiều giai đoạn hôn phối, cha mẹ sinh học và cha mẹ nuôi. Không ép mỗi người vào đúng một cặp cha mẹ duy nhất cho mọi loại quan hệ.
2. Tách ba lớp: sự kiện/quan hệ được ghi nhận; quan hệ suy ra từ dữ liệu; cách xưng hô theo quy ước gia đình. “Được gia đình duyệt” không có nghĩa là đã được cơ quan nhà nước hoặc xét nghiệm xác nhận.
3. User là tài khoản đăng nhập; FamilyMember là hồ sơ người trong gia phả. Trẻ em, tổ tiên và người không dùng ứng dụng vẫn có hồ sơ. Người nhập hồ sơ không tự trở thành người đó.
4. Không suy họ hàng từ họ tên, giới tính, địa chỉ, cùng họ tộc hay cùng generationLevel. Không suy cha/mẹ từ người đang kết hôn với cha/mẹ.
5. Giữ cả bên cha và bên mẹ; con gái, con nuôi, con ngoài hôn nhân, dâu/rể đều có cách biểu diễn phù hợp. Chế độ xem dòng nội là bộ lọc, không xóa quan hệ còn lại.
6. “Nội/ngoại”, “đời”, “anh/em”, “vai trên/vai dưới” phải có người hoặc gốc tham chiếu. Không gắn nhãn nội/ngoại toàn cục lên một người.
7. Dữ liệu chưa biết, có tranh chấp và bị ẩn là ba trạng thái khác nhau trong xử lý nội bộ. Phản hồi cho người xem không được tiết lộ rằng có một hồ sơ bí mật chỉ để giải thích thiếu dữ liệu.
8. Quy tắc bất biến được chặn; thông tin lịch sử bất thường được cảnh báo và yêu cầu nguồn. Không dùng luật đăng ký kết hôn hiện tại để xóa hoặc cấm ghi nhận lịch sử gia đình.

## 3. Danh mục business rule

### 3.1. Danh tính, tên và phạm vi cây

| ID | Quy tắc | Xử lý đề xuất |
|---|---|---|
| ID01 | Trùng họ tên, ngày sinh hoặc quê quán | Cho phép; dùng memberId làm định danh, chỉ gợi ý hồ sơ có thể trùng |
| ID02 | Tên khai sinh, tên thường gọi, tên húy/tự/hiệu, pháp danh, tên sau đổi họ | Lưu nhiều tên có loại và nguồn; giữ nguyên cách viết gốc |
| ID03 | Họ kép, tên một từ, tên dân tộc, tên có dấu nối, tên nước ngoài | Không ép họ–đệm–tên ba phần, không chỉ nhận ASCII |
| ID04 | Không rõ tên tổ tiên | Cho phép hồ sơ “Chưa rõ tên” có ID riêng và cờ unknown; không dùng chung một người giả cho tất cả cha/mẹ chưa biết |
| ID05 | Không rõ giới tính hoặc không muốn khai báo | Không đoán từ tên; dùng mô tả quan hệ trung tính khi cần |
| ID06 | Một người có mặt ở nhiều cây | Giai đoạn đầu hồ sơ theo từng cây; đánh dấu liên kết đã xác nhận khi có quyền cả hai bên, không tự gộp toàn hệ thống |
| ID07 | Liên kết tài khoản với hồ sơ | Yêu cầu xác nhận phù hợp; mỗi user tối đa một hồ sơ đại diện bản thân còn hiệu lực trong cùng cây; quyền biên tập không đồng nghĩa liên kết bản thân |
| ID08 | Nhận chăm sóc/đại diện hồ sơ trẻ em hoặc người thân | Quan hệ đại diện riêng; không gắn userId như thể trẻ là tài khoản người lớn |
| ID09 | Thứ tự anh chị em được gia đình ghi nhận | Có nguồn và phạm vi nhóm cha/mẹ cụ thể; không suy từ quyền LEADER và không tự cấp quyền hệ thống |
| ID10 | Quê quán cũ, đơn vị hành chính đổi tên, người ở nước ngoài | Giữ địa danh lịch sử dạng văn bản; mã địa giới hiện tại là thông tin bổ sung, không ghi đè |

### 3.2. Cha mẹ, con, nuôi dưỡng và hôn phối

| ID | Quy tắc | Xử lý đề xuất |
|---|---|---|
| RE01 | Cạnh cha/mẹ → con | Chỉ lưu một chiều chuẩn; tính chiều con → cha/mẹ khi đọc |
| RE02 | Tự làm cha/mẹ, tự kết đôi | Chặn; mọi thao tác tạo, sửa, merge đều phải kiểm tra |
| RE03 | Chu trình tổ tiên A → B → C → A | Chặn trong đồ thị phả hệ được chấp nhận; cạnh hôn phối không tham gia kiểm tra DAG |
| RE04 | Cạnh cha mẹ cùng vai trò sinh học mâu thuẫn | Không tự thay cạnh cũ; giữ các giả thuyết ở trạng thái tranh chấp, không chấp nhận đồng thời hai kết luận loại trừ nhau |
| RE05 | Chưa rõ cha hoặc mẹ; cha mẹ chưa kết hôn | Cho phép một hoặc không có cha mẹ; không bắt phải có cặp hôn phối trước khi tạo con |
| RE06 | Cha mẹ nuôi, cha mẹ sinh học | Lưu loại khác nhau; chọn chế độ huyết thống hoặc gia đình khi tra quan hệ |
| RE07 | Cha dượng, mẹ kế, người giám hộ, người nuôi dưỡng | Không biến thành huyết thống hay nuôi con hợp pháp; quan hệ kế suy từ hôn phối có thời điểm hoặc ghi nhận có nguồn |
| RE08 | Cho tinh trùng/noãn/phôi, mang thai hộ | Không đồng nhất nguồn gene, người mang thai và cha mẹ pháp lý; dữ liệu nhạy cảm chỉ ghi riêng khi có căn cứ và quyền, không tự suy từ giới tính |
| RE09 | Anh chị em | Suy từ cha/mẹ chung có loại; không tạo cạnh đối ứng trùng |
| RE10 | Cùng cha, thiếu thông tin mẹ | Chỉ kết luận “có cùng cha được ghi nhận”; chưa kết luận ruột hoặc cùng cha khác mẹ |
| RE11 | Có nguồn chỉ ghi anh em, chưa biết cha mẹ | Giữ assertion có nguồn; không tạo cha mẹ giả, không dùng assertion để khẳng định tổ tiên chưa biết |
| RE12 | Nhiều lần kết hôn, tái hôn với cùng người | Mỗi giai đoạn hôn phối là một bản ghi có ID riêng, ngày bắt đầu/kết thúc có thể thiếu |
| RE13 | Ly hôn, ly thân, góa, hủy kết hôn | Ghi sự kiện và thời gian; ly thân không tự thành ly hôn; mất người phối ngẫu không xóa hôn phối lịch sử |
| RE14 | Con riêng, con chung | Liên kết từng người con với từng cha/mẹ; không gán tất cả con vào mọi phối ngẫu |
| RE15 | Quan hệ thực tế, cưới theo tập quán, hôn nhân lịch sử, quan hệ đồng giới | Lưu bản chất quan hệ và căn cứ riêng; không tự gắn nhãn “hôn nhân hợp pháp tại Việt Nam” |
| RE16 | Hai giai đoạn hôn phối trùng thời gian | Cảnh báo dữ liệu/lịch sử; kiểm tra nguồn trước khi xác nhận. Không dùng ràng buộc “mỗi người đúng một SPOUSE” cho mọi thời đại |
| RE17 | Hôn phối giữa người có tổ tiên chung | Cho phép ghi lịch sử có nguồn; xuất cảnh báo riêng nếu bật hỗ trợ rà soát. Không coi đây là chu trình tổ tiên |
| RE18 | Cha mất trước khi con sinh | Không chặn chỉ vì so sánh hai ngày; cần xét sinh sau khi cha mất, dữ liệu gần đúng và hoàn cảnh được ghi nhận |
| RE19 | Nhận nuôi lúc trưởng thành hoặc chấm dứt nhận nuôi | Giữ khoảng thời gian và loại ghi nhận; không dùng một ngưỡng tuổi làm luật chung cho mọi hồ sơ lịch sử |
| RE20 | Cạnh khác cây hoặc khác clan | Mặc định chặn trong API quan hệ của một cây; liên kết liên cây là luồng riêng, không tự hợp nhất dữ liệu/quyền |

Quy tắc cardinality phải gắn với vai trò cụ thể: ví dụ một kết luận cha sinh học và một kết luận mẹ sinh học đang được chấp nhận cho một người. Không giới hạn tổng số cạnh cha/mẹ của mọi loại bằng hai. Mô hình cần phân biệt sinh học, nuôi, pháp lý, giám hộ; thông tin di truyền/người mang thai chỉ mở khi nghiệp vụ thực sự thu thập, không thêm form bắt buộc cho mọi người.

### 3.3. Thời gian, ngày âm và độ tin cậy

| ID | Quy tắc | Xử lý đề xuất |
|---|---|---|
| DT01 | Chỉ biết năm hoặc tháng/năm | Lưu độ chính xác YEAR/MONTH; không biến thành 01/01 hoặc ngày 01 |
| DT02 | Khoảng năm, “khoảng năm”, “trước/sau năm” | Lưu khoảng/qualifier và văn bản gốc; khoảng hỗ trợ biên mở |
| DT03 | Ngày âm, tháng nhuận | Lưu calendar, day/month/year tùy mức biết, isLeapMonth có cả trạng thái chưa biết; không chỉ lưu chuỗi ngày dương quy đổi |
| DT04 | Ngày giỗ chỉ có ngày/tháng âm | Biểu diễn ngày kỷ niệm lặp, không bịa năm mất; tháng nhuận và ngày 30 thiếu năm kế tiếp dùng chính sách gia đình được chọn rõ |
| DT05 | Can Chi không rõ chu kỳ | Giữ dữ liệu nguồn, yêu cầu bổ sung bối cảnh; không tự chọn một năm dương |
| DT06 | Chuyển âm–dương | Kiểm chứng theo lịch Việt Nam và mốc UTC+7, lưu phiên bản phương pháp/quy tắc; ngoài miền đã kiểm chứng chỉ giữ nguồn |
| DT07 | Ngày mất trước ngày sinh | Chặn khi dữ liệu chính xác chứng minh mâu thuẫn; khoảng ước lượng giao nhau thì chưa đủ kết luận |
| DT08 | Không có ngày mất | lifeStatus = UNKNOWN nếu chưa có xác nhận; không tự coi ALIVE |
| DT09 | Biết đã mất nhưng không rõ ngày | lifeStatus = DECEASED, ngày mất để trống vẫn hợp lệ |
| DT10 | Tuổi mụ/tuổi ghi trên bia | Lưu lời ghi nguyên văn và cách tính nếu biết; không tự suy chính xác năm sinh |
| DT11 | Tuổi cha/mẹ bất thường, ngày sinh tương lai | Chặn ngày sinh chính xác trong tương lai khi khẳng định đã sinh; tuổi làm cha/mẹ bất thường là cảnh báo có nguồn, không một ngưỡng cứng cho mọi lịch sử |
| DT12 | Hai nguồn bất đồng | Giữ nguồn và lịch sử quyết định; dữ liệu chưa duyệt không âm thầm thay dữ liệu đang dùng để suy quan hệ |
| DT13 | Cha/mẹ sinh học sinh sau hoặc cùng ngày sinh với con, cả hai ngày đều chính xác | Chặn xác nhận cạnh sinh học vì mâu thuẫn thời gian; yêu cầu sửa dữ kiện hoặc giữ assertion tranh chấp, không áp quy tắc này cho mọi loại nuôi/giám hộ |
| DT14 | Người mất tích | Ghi tình trạng mất tích riêng; không coi đó là xác nhận đã chết và không tự kết thúc hôn phối |

Nguồn có thể là lời kể, bản gia phả, ảnh bia, giấy tờ hoặc tài liệu khác. “Có tài liệu” không tự làm dữ liệu đúng; ghi người cung cấp, người duyệt và căn cứ. Quyền xem nguồn có thể hẹp hơn quyền xem kết luận quan hệ.

### 3.4. Vai vế và cách gọi

| ID | Quy tắc | Kết quả bắt buộc |
|---|---|---|
| KI01 | Truy vấn có hướng | “B là ai của A” và “A là ai của B” là hai câu trả lời riêng |
| KI02 | Vai vế không bằng tuổi | Hàng bác/chú/cô/cậu/dì dựa vào cấu trúc cha mẹ; người ít tuổi hơn vẫn có thể vai trên |
| KI03 | Nội/ngoại theo người hỏi | Nhận diện qua tuyến cha/mẹ từ A; một người có thể nằm ở cả hai tuyến |
| KI04 | Bác/chú/cô/cậu/dì | Dựa vào quan hệ với cha/mẹ, giới tính được biết, thứ tự anh chị em và bộ xưng hô được chọn |
| KI05 | Thiếu tuổi hoặc thứ tự của cha mẹ | Trả “anh/chị/em của cha” hoặc mô tả tương ứng, không đoán bác/chú |
| KI06 | Anh chị em họ, con bác–con chú | Quan hệ họ xác định theo tổ tiên; xưng anh/em theo thứ bậc nhánh hoặc quy ước gia đình, không luôn so ngày sinh hai người |
| KI07 | Sinh đôi, cùng ngày sinh, thứ tự không rõ | Dùng thứ tự có nguồn theo nhóm cha/mẹ hoặc nhóm anh chị em đã xác nhận; nếu không biết thì trả chưa rõ thứ bậc |
| KI08 | Cùng ông bà nhưng khác loại cha mẹ | Không gộp quan hệ huyết thống và nuôi; hiển thị tuyến cụ thể |
| KI09 | Nhiều tổ tiên chung/nhiều tuyến | Trả quan hệ chính cùng các quan hệ khác có căn cứ; không nhân đôi cùng quan hệ chỉ vì chung cả ông lẫn bà |
| KI10 | Vừa là họ hàng vừa thông gia | Giữ cả hai lớp; đường qua hôn phối ngắn hơn không xóa quan hệ huyết thống |
| KI11 | Dâu/rể, bố mẹ vợ/chồng, anh chị em vợ/chồng, thông gia | Dùng cạnh hôn phối và cha mẹ đúng loại; nhiều bước phức tạp dùng mô tả đường đi |
| KI12 | Ly hôn hoặc quan hệ đã kết thúc | Mặc định trình bày trạng thái hiện tại và chú thích lịch sử; truy vấn theo thời điểm phải xét thời gian |
| KI13 | Cùng họ nhưng không có tuyến liên hệ | “Chưa xác định được quan hệ từ dữ liệu được phép xem”; không nói chắc chắn không có họ hàng |
| KI14 | Khác gốc hoặc nhiều gốc | Không trừ generationLevel để suy vai; nêu gốc/tuyến đang dùng |
| KI15 | Không có nhãn địa phương phù hợp | Trả cấu trúc + mô tả như “con của chị/em gái của mẹ”, vẫn hoàn thành truy vấn |
| KI16 | “Đời” trong cây và “phạm vi ba đời” | Là hai khái niệm khác nhau; tuyệt đối không dùng số cạnh ngắn nhất hoặc đời nhập tay thay cho tiêu chí pháp lý |

Đề xuất mặc định: bộ tên quan hệ mô tả rõ nghĩa; cho mỗi clan chọn cách gọi quen dùng, có phiên bản. Các từ như bố/ba/cha, mẹ/má, bác/bá, o/cô, dượng/thím/mợ là tùy chọn ngôn ngữ; không làm đổi dữ liệu huyết thống. Chỉ triển khai bộ từ đã được đại diện gia đình rà soát bằng ví dụ cụ thể.

### 3.5. Quyền xem, sửa và dữ liệu riêng tư

| Chủ thể | Đọc/tra cứu | Ghi dữ liệu |
|---|---|---|
| Chưa đăng nhập / người ngoài / bị khóa membership | Đề xuất chưa mở tra cứu cây trong bản đầu | Không |
| ACTIVE member của clan có owner đáng tin cậy | Chỉ hồ sơ, cạnh, trường được phép | Đề xuất thay đổi, không tự xác nhận |
| Clan owner | Quản lý dữ liệu gia phả theo phạm vi được cấp; tài liệu nhạy cảm có kiểm soát riêng | Duyệt/ghi và có audit |
| Editor được ủy quyền | Chỉ bổ sung khi có cơ chế cấp, thu hồi và kiểm tra quyền đáng tin cậy | Không suy quyền từ nhãn vai vế hoặc role cũ |
| Chủ thể hồ sơ / đại diện hợp lệ | Cơ chế xem, sửa, yêu cầu xử lý dữ liệu theo phạm vi đã xác nhận | Không tự ý sửa quan hệ của người khác hoặc biến đề xuất thành sự thật |

- Đề xuất mức hồ sơ: MEMBERS_ONLY hoặc RESTRICTED; không tự public người còn sống, trẻ em, hoặc bản ghi cũ thiếu nhãn. Phạm vi thực tế là giao của quyền cây, hồ sơ, cạnh và trường dữ liệu.
- Bản đầu RESTRICTED chỉ cho clan owner đọc trong phạm vi quản lý đã được phép; không suy quyền từ role LEADER hoặc userId gắn hồ sơ. Quyền tự phục vụ của chủ thể/đại diện cần luồng xác minh riêng. Nếu cho phép chia sẻ hạn chế với người cụ thể, phải bổ sung danh sách cấp quyền do server quản lý và test thu hồi trước khi mở; enum RESTRICTED một mình không biểu diễn được nhóm người đó. Tài liệu chưa có căn cứ cho owner tiếp cận không được đưa vào kho tài liệu chung này.
- ACL phải chạy trước lọc, xếp hạng, đếm, gợi ý và phân trang. Không tải tất cả ra frontend rồi ẩn; không dùng tên/alias bí mật để làm khớp kết quả công khai.
- Đường quan hệ chỉ sử dụng các cạnh/nút mà người gọi được phép khai thác. Không đi xuyên người bị ẩn rồi trả số bước, tổ tiên chung hoặc nhãn quan hệ làm lộ họ. Nếu sau này muốn hiển thị nút ẩn danh phải thiết kế quyền cho việc suy luận đó riêng.
- Tên tìm kiếm, tiểu sử, hồ sơ con nuôi và giấy tờ không được ghi vào log truy vấn mặc định. Rà soát log tên hiện có khi tạo member.
- Ảnh/tài liệu riêng tư phải qua cơ chế tải được cấp quyền hoặc URL ký ngắn hạn. Không dùng publicUrl của storage hiện tại cho nguồn chứng cứ riêng tư rồi kỳ vọng ACL hồ sơ bảo vệ được file.
- Owner của clan không mặc nhiên có sự đồng ý xử lý dữ liệu cá nhân thay mọi thành viên. Có cơ chế tiếp nhận quyền của chủ thể, nguồn/căn cứ xử lý và bảo vệ trẻ em trước khi đưa dữ liệu thật lên production.
- Archive phục vụ phục hồi thao tác; không thay thế yêu cầu xóa/khử nhận dạng dữ liệu cá nhân. Khi có yêu cầu, xử lý cả alias, media, chỉ mục, audit có PII và chính sách lưu giữ/backup phù hợp.

### 3.6. Căn cứ Việt Nam và ranh giới áp dụng

Theo Điều 3(17–18) Luật Hôn nhân và gia đình, “ba đời” tính từ gốc chung: gốc là đời một, con là đời hai, cháu là đời ba. Trực hệ được xét riêng; không giới hạn thành ba bước nối. Điều 5 còn có các hạn chế liên quan quan hệ nuôi và một số quan hệ gia đình khác. Vì vậy không tìm thấy tổ tiên chung không đủ để kết luận được phép kết hôn. Điều 68 bảo vệ quyền của con không phụ thuộc tình trạng hôn nhân cha mẹ. [Luật Hôn nhân và gia đình, Điều 3, 5, 68](https://vbpl.vn/thanhtrachinhphu/Pages/vbpq-toanvan.aspx?ItemID=36870).

Đề xuất sản phẩm: chỉ giải thích quan hệ phả hệ và đưa cảnh báo có căn cứ khi đủ dữ liệu; không xây chức năng chứng nhận điều kiện kết hôn trong phạm vi này. Quan hệ được ghi lại và tư cách pháp lý phải có trường/căn cứ riêng. Luật hiện hành không được biến thành thao tác xóa lịch sử.

Luật Bảo vệ dữ liệu cá nhân 91/2025/QH15 có hiệu lực từ 01/01/2026. Thiết kế cần hỗ trợ quyền của chủ thể và căn cứ xử lý dữ liệu, không suy sự đồng ý từ việc owner nhập hồ sơ. [Văn bản chính thức](https://vanban.chinhphu.vn/?docid=214590&pageid=27160).

Điều 24 quy định việc công bố/tiết lộ đời sống riêng tư, bí mật cá nhân của trẻ từ đủ 7 tuổi cần sự đồng ý của cả trẻ và người đại diện theo pháp luật. Không diễn giải thành mọi hoạt động xử lý dữ liệu đều có cùng một điều kiện. UI công khai/chia sẻ cần kiểm tra riêng. [Chính phủ giải thích Điều 24](https://xaydungchinhsach.chinhphu.vn/quy-dinh-bao-ve-du-lieu-ca-nhan-cua-tre-em-nguoi-bi-mat-hoac-han-che-nang-luc-hanh-vi-dan-su-119250725165056743.htm).

Nghị định 356/2025/NĐ-CP có hiệu lực từ 01/01/2026; Điều 42 làm Nghị định 13/2023 hết hiệu lực. Không dùng Nghị định 13 làm căn cứ hiện hành cho thiết kế mới. Cần quy trình thực hiện quyền chủ thể và kiểm soát truy cập phù hợp. [Nghị định 356/2025/NĐ-CP](https://vbpl.vn/bocongan/Pages/vbpq-toanvan.aspx?ItemID=187276).

Không tự công khai hồ sơ người đã mất. Điều 25(2) Bộ luật Dân sự quy định về quan hệ dân sự liên quan quyền nhân thân của người mất tích/đã chết; cần xử lý tư cách người đại diện và phản đối theo căn cứ phù hợp. [Bộ luật Dân sự, Điều 25](https://vbpl.vn/boquocphong/Pages/vbpq-toanvan.aspx?ItemID=95942). Trước phát hành với dữ liệu thật, đối chiếu chính sách lưu trữ, nhà cung cấp và mô hình vận hành thực tế; danh mục trên là căn cứ thiết kế, chưa thay thế rà soát pháp lý cho toàn dịch vụ.

## 4. Mô hình dữ liệu đề xuất

Giữ Spring Boot, JPA, PostgreSQL và MapStruct. Bắt đầu bằng mở rộng entity hiện có; không cần Neo4j, Elasticsearch, Redis hoặc hệ thống AI suy đoán quan hệ.

| Thành phần | Thay đổi tối thiểu phục vụ yêu cầu |
|---|---|
| FamilyTree | Gốc hiển thị tùy chọn; cấu hình cách gọi có phiên bản; version để kiểm soát cập nhật đồng thời |
| FamilyMember | lifeStatus, visibility, trạng thái archive, version; ngày có độ chính xác; tách đời được khai báo khỏi đời tính theo một gốc |
| MemberName | Một tên hiển thị chính + nhiều alias có type, raw value, search value, visibility; unique chỉ để tránh lặp cùng alias của cùng hồ sơ |
| FamilyRelationship | treeId, loại cạnh chuẩn, subtype/vai trò, trạng thái PROPOSED/ACCEPTED/DISPUTED/REJECTED, khoảng hiệu lực, nguồn, visibility, version; đọc cạnh còn cần quyền cả hai endpoint |
| Parent-child edge | from = cha/mẹ, to = con; parentageKind = BIOLOGICAL/ADOPTIVE/LEGAL; vai trò cha/mẹ/không xác định độc lập gender |
| Partnership episode | Một loại bản ghi quan hệ có hai endpoint chuẩn hóa và ID giai đoạn; phân biệt kết hôn/quan hệ thực tế, trạng thái và thời gian |
| Other assertion | Giám hộ, nuôi dưỡng, anh chị em chưa biết cha mẹ hoặc thông tin chưa phân loại; không tự đưa vào đồ thị huyết thống |
| SiblingOrderAssertion | Thứ tự tương đối hoặc số thứ tự trong phạm vi nhóm cha/mẹ/anh chị em cụ thể; nguồn, trạng thái và căn cứ (tuổi/thứ tự gia đình), không dùng một birthOrder toàn cục |
| SourceEvidence / ModificationHistory | Tái sử dụng sau khi đối chiếu schema; cần tham chiếu được kết luận/cạnh, người cung cấp, người duyệt và thay đổi |
| ChangeProposal / ChangeReview | Tái sử dụng khi bật đề xuất–duyệt; không xây workflow engine tổng quát |

Đối với ngày, dùng một value object tái sử dụng cho ngày sinh/mất và mốc quan hệ: lịch, thành phần biết được, độ chính xác/qualifier, biên khoảng nếu có, văn bản nguồn. Giữ LocalDate như giá trị dương chính xác khi thực sự biết; không biến đổi mất thông tin dữ liệu cũ.

Không lưu ông bà–cháu và anh chị em được suy ra như cạnh nguồn chuẩn. Khi chuyển enum cũ, phải lập bảng ánh xạ và kiểm tra hướng ADOPTIVE_PARENT/ADOPTIVE_CHILD từng bản ghi; bản ghi không rõ hướng vào danh sách cần xác nhận. Các assertion độc lập có chứng cứ vẫn giữ riêng.

Một người có thể là con đầu bên mẹ nhưng con thứ bên cha. Thứ tự theo tuổi, thứ tự gia đình công nhận và danh xưng “con trưởng” là ba dữ kiện khác nhau; xung đột phải được hiển thị hoặc giải quyết theo policy, không ghi đè ngày sinh để ép thứ tự.

Ràng buộc DB: FK, CHECK from != to, unique cho cạnh chuẩn đã chấp nhận, khóa phù hợp cho mỗi giai đoạn hôn phối, index tree/type/from/to và member tree/name/status. Muốn DB bảo đảm cùng cây, dùng treeId cùng FK tổng hợp tới (treeId, memberId), ngoài kiểm tra service. Không đặt unique tên người; không đặt unique vĩnh viễn cho cặp hôn phối vì còn tái hôn.

Khi phát triển constraint theo vai trò cha/mẹ và trạng thái, kiểm thử trên PostgreSQL thật, đặc biệt NULL/partial unique index. Cạnh lịch sử/đang tranh chấp không được constraint vô tình loại bỏ. Ngăn chu trình cần transaction và kiểm tra đồ thị, không chỉ CHECK một dòng.

## 5. Thiết kế tìm hồ sơ

Luồng: xác định principal và quyền cây → chuẩn hóa query → lọc dữ liệu được phép → tìm tên/tên khác → xếp hạng → phân trang → DTO tối thiểu.

- Giữ tên gốc Unicode; tạo search value bằng chuẩn hóa Unicode, gộp khoảng trắng, lowercase độc lập locale, bỏ dấu kết hợp và ánh xạ riêng đ/Đ → d. Không sửa tên hiển thị.
- Truy vấn “nguyen van an” tìm được “Nguyễn Văn An”; “do” có thể khớp nhiều tên Đỗ/Đô/Do, phải trả danh sách, không coi là cùng người.
- Thứ tự đề xuất: trùng tên có dấu → trùng tên bỏ dấu → trùng alias → khớp các token → gợi ý lỗi gõ nếu bật. Các token phải cùng khớp một tên/alias hợp lệ; không tạo khớp giả bằng nối nửa tên này với nửa alias khác.
- Tie-break ổn định bằng tên chuẩn hóa và memberId; ranking diễn ra trước phân trang trên toàn tập phù hợp, không lấy một trang rồi mới sort trong Java.
- Bộ lọc: cây, hậu duệ của một người, gốc và đời nếu xác định được, năm sinh/khoảng năm, trạng thái sống, quê quán, loại quan hệ với người tham chiếu. Tham số không được hỗ trợ phải báo rõ, không âm thầm bỏ qua.
- Query rỗng = danh sách được phép xem với bộ lọc; query chỉ một/hai ký tự vẫn có cách tìm tên ngắn, giới hạn kết quả và tắt fuzzy. Đề xuất page size mặc định 20, tối đa 100; giới hạn chiều dài query và số token.
- Khớp gần đúng chỉ là “Có thể bạn muốn tìm”; không tự chọn hoặc gộp người. Không dùng stop-word tiếng Anh để bỏ mất thành phần tên Việt.
- Hồ sơ kết quả có memberId, tên hiển thị, năm sinh với nhãn ước lượng, đời theo gốc khi rõ, tóm tắt cha/mẹ nếu được phép. Điện thoại/email không đưa vào kết quả hoặc trường tìm mặc định.
- Literal %, _, dấu nháy được xử lý an toàn; tham số SQL bind, escape LIKE đúng, sort có allowlist. Search, suggest, count, export áp dụng cùng ACL.

Triển khai bước đầu bằng search value được tạo trong Java và truy vấn có scope. Repository vẫn dùng derived finder cho truy vấn đơn giản. Với bộ lọc tổ hợp/ranking, ghi rõ ngoại lệ convention derived-only và khoanh trong một repository tìm kiếm dùng JPA Criteria hoặc truy vấn có tham số; không sinh hàng chục hàm finder kết hợp.

Nếu đo hiệu năng cho thấy substring/fuzzy cần index, dùng pg_trgm trên PostgreSQL 16; tài liệu chính thức mô tả hỗ trợ similarity và GIN/GiST cho LIKE/ILIKE. Đây là lựa chọn tối ưu có điều kiện, cần test PG16, không được chứng minh chỉ bằng H2. [PostgreSQL 16 pg_trgm](https://www.postgresql.org/docs/16/pgtrgm.html).

## 6. Thiết kế tra quan hệ giữa hai người

### 6.1. Các bước xử lý

1. Kiểm tra A/B tồn tại trong cây và được phép truy vấn; A = B trả SAME_PERSON. Cross-tree chưa hỗ trợ thì trả mã lỗi rõ, không tự truy cập cây khác.
2. Chọn mode BLOOD (huyết thống) hoặc FAMILY (thêm nuôi/pháp lý/hôn phối); mặc định hiện tại, chỉ xét thời điểm quá khứ khi người dùng chọn.
3. Lấy snapshot nút/cạnh được phép và đang được chấp nhận, theo lô; không query từng cha/mẹ bằng N+1. Kiểm tra thay đổi version hoặc dùng snapshot transaction phù hợp để không ghép dữ liệu hai thời điểm.
4. Với huyết thống: duyệt tổ tiên của A và B theo parent edges, nhận diện trực hệ trước, sau đó các tổ tiên chung gần phù hợp. Lưu đường đi chứ không chỉ visited(memberId) rồi làm mất tuyến thứ hai. Giới hạn có kiểm soát để không liệt kê vô hạn mọi đường.
5. Phân loại dựa trên hướng và số thế hệ của từng tuyến: cha/mẹ, tổ tiên/hậu duệ, anh chị em, anh/chị/em của cha mẹ, anh chị em họ, họ hàng lệch thế hệ. Độ dài hai nhánh có ích cho phân loại, nhưng không thay thế loại cạnh, vai cha/mẹ và thứ tự trong gia đình.
6. Với FAMILY: thêm các mẫu quan hệ nuôi/hôn phối có ý nghĩa; BFS có thể tìm đường kết nối để giải thích nhưng đường ngắn nhất không tự quyết định tên quan hệ. Tuyến nhiều lần hôn phối không làm phát sinh huyết thống.
7. Gộp các tuyến tương đương (ví dụ chung cặp ông bà); giữ các quan hệ độc lập khi thực sự có nhiều nhánh. Xếp quan hệ trực tiếp và có nguồn rõ trước; không đánh đồng xếp hạng với độ chắc chắn pháp lý.
8. Từ cấu trúc quan hệ + dữ liệu thứ bậc + bộ từ gia đình, tạo nhãn B đối với A và chiều ngược lại. Nếu không đủ dữ liệu thì dùng mô tả trung tính và nêu thông tin thiếu được phép tiết lộ.
9. Trả quan hệ chính, các quan hệ bổ sung, đường giải thích, mode, thời điểm, phiên bản quy tắc và trạng thái đầy đủ/giới hạn. Không tìm được trong giới hạn phải khác kết quả đã duyệt hết phần dữ liệu cho phép.

Trước khi kết luận UNDETERMINED, kiểm tra assertion trực tiếp đã được chấp nhận và được phép xem: nếu tài liệu ghi A/B là anh em nhưng chưa biết cha mẹ, trả quan hệ được ghi nhận với basis=ASSERTION. Chỉ đưa vào BLOOD khi assertion nói rõ huyết thống; không tạo cha mẹ/tổ tiên chung giả và không suy tiếp các quan hệ mà assertion không chứng minh. Nếu assertion trái với kết quả đồ thị, trả AMBIGUOUS và chuyển người có quyền rà soát, không tự chọn nguồn thắng.

Ngày hiệu lực chưa biết không đồng nghĩa chắc chắn có hiệu lực tại mọi thời điểm. Với asOf, đánh dấu chưa đủ dữ liệu nếu không xác định được giai đoạn; ngày xét trước ngày sinh chính xác của một người không được trả quan hệ đang tồn tại tại thời điểm đó. Việc người đã mất vẫn nằm trong phả hệ không có nghĩa hôn phối của họ đang có hiệu lực hiện tại.

Đánh giá thời gian theo ba trạng thái: chắc chắn có hiệu lực, chắc chắn không có hiệu lực, có thể có hiệu lực. Cạnh thuộc trạng thái thứ ba chỉ làm căn cứ kết quả chưa chắc chắn, không im lặng coi có hoặc loại bỏ. createdAt/ngày duyệt là ngày ghi dữ liệu, không phải ngày quan hệ bắt đầu.

Thuật toán tổ tiên phải xử lý đồ thị DAG nhiều nhánh: tổ tiên lặp lại là cùng một người, không tự kết luận chu trình. Nếu số đường quá lớn, trả tối đa N đường giải thích cùng cờ kết quả chưa đầy đủ. Đề xuất mặc định N = 5, tối đa 20; giới hạn node/độ sâu/thời gian sẽ chốt bằng benchmark và luôn trả thông tin bị giới hạn.

### 6.2. Contract phản hồi tối thiểu

| Trường | Ý nghĩa |
|---|---|
| subjectMemberId / objectMemberId | A và B, tránh câu trả lời đảo hướng |
| status | RESOLVED / AMBIGUOUS / UNDETERMINED / SEARCH_LIMIT_REACHED; SAME_PERSON là loại quan hệ |
| structuralRelations | Quan hệ phả hệ có mã ổn định, tách khỏi từ xưng hô |
| objectToSubjectLabel / subjectToObjectLabel | Nhãn hai chiều, nêu rõ B đối với A và A đối với B |
| explanation / paths | Tuyến giải thích bằng những hồ sơ/cạnh được phép xem |
| basis | Sinh học, nuôi, pháp lý, hôn phối hoặc assertion; nguồn ở mức được phép |
| completeness / missingFacts | Đã duyệt hết phạm vi cho phép hay bị giới hạn; dữ kiện thiếu không tiết lộ hồ sơ ẩn |
| alternatives | Những quan hệ khác có căn cứ, không phải dự đoán bằng phần trăm |
| asOf / ruleSetVersion | Thời điểm và quy tắc xưng hô đã áp dụng |

Ví dụ nghiệm thu: A 45 tuổi, B 20 tuổi, B là em trai của cha A; hệ thống trả cấu trúc “em trai của cha” và cách gọi “chú” trong bộ từ tương ứng, không trả “em”. Nếu chưa biết B lớn/nhỏ hơn cha A, trả “anh/em trai của cha” và trạng thái thiếu thứ tự.

## 7. API và giao diện đề xuất

Giữ namespace /api/v1/family-trees và /api/v1/family-members đang có; các route cũ vẫn phải áp cùng authorization, không chỉ bảo vệ route mới.

| API đề xuất | Vai trò |
|---|---|
| PATCH /api/v1/family-members/{id} | Sửa allowlist, version, validate sau merge; ngày null khác với không gửi |
| GET /api/v1/family-trees/{treeId}/members/search | Query, bộ lọc, phân trang/ranking an toàn |
| GET /api/v1/family-trees/{treeId}/members/suggestions | Gợi ý tên có giới hạn, cùng ACL |
| POST /api/v1/family-trees/{treeId}/relationships | Thêm kết luận quan hệ hoặc giai đoạn hôn phối |
| PATCH /api/v1/family-trees/{treeId}/relationships/{id} | Sửa/tranh chấp/kết thúc quan hệ với version và audit |
| GET /api/v1/family-trees/{treeId}/kinship?fromMemberId=A&toMemberId=B&mode=BLOOD | Tra quan hệ; asOf tùy chọn |
| GET /api/v1/family-trees/{treeId}/graph?focusMemberId=A | Lấy phần đồ thị có giới hạn tổ tiên/hậu duệ, mở rộng theo nhu cầu |
| POST /api/v1/family-trees/{treeId}/members/{id}/merge-preview | Bản xem trước trùng hồ sơ, chỉ người có quyền |
| POST /api/v1/family-trees/{treeId}/members/{id}/merge | Gộp đã xác nhận, kiểm tra version/ràng buộc và audit trong transaction |

Các tên route là đề xuất, cần khóa contract trước viết FE. Dùng ApiResponse/DTO/MapStruct theo dự án; không serialize entity và collections đệ quy. Lỗi: 400 đầu vào, 401 chưa đăng nhập, 403 không được ghi vào phạm vi đã biết, 404 không tồn tại/không được xem, 409 xung đột version/đồ thị/trùng thao tác, 429 quá giới hạn. Không trả chi tiết cạnh riêng tư trong thông báo validation.

UI cần có: ô tìm tên; bộ lọc; kết quả đủ phân biệt tên trùng; chọn A/B; nút đảo chiều; kết quả vai vế và đường nối; chuyển huyết thống/gia đình; xem trạng thái chưa rõ và lý do. Chọn một kết quả phải định vị đúng nút trong cây, kể cả đang nằm trong nhánh thu gọn.

Hiển thị cây: nhiều gốc được phép; người phối ngẫu có thể đứng cạnh nhau nhưng mỗi con nối đúng cha/mẹ; nét/nhãn phân biệt nuôi, huyết thống, lịch sử và tranh chấp, không chỉ dựa vào màu. Một người có nhiều vị trí hiển thị vẫn chung memberId. Mobile có chế độ danh sách và giải thích bằng văn bản; hỗ trợ bàn phím và phóng to.

## 8. Toàn vẹn, chỉnh sửa và chuyển đổi dữ liệu

- Mỗi thay đổi cấu trúc cây chạy trong transaction. Khóa dòng tree trước khi kiểm tra chu trình và ghi cạnh để hai request A→B và B→A không cùng vượt kiểm tra. Các mutation cùng cây phải tuân một thứ tự khóa thống nhất; khi đụng quyền clan/member phải đối chiếu thứ tự khóa hiện có và đọc lại quyền dưới cơ chế đồng bộ phù hợp.
- Version phát hiện chỉnh sửa trên màn hình cũ; không last-write-wins âm thầm. Unique constraint bắt cạnh trùng trong race; exception được dịch thành 409 theo đúng constraint, không che mọi lỗi DB.
- Archive member không cascade xóa con, vợ/chồng, nguồn hoặc sự kiện. Màn hình cho biết tham chiếu cần xử lý; đường tính quan hệ xử lý trạng thái archive theo policy được chốt.
- Merge cần preview: trường giữ lại, alias, nguồn, user link, mọi cạnh/media/event. Sau merge không được tạo self-edge, chu trình, hai cha/mẹ mâu thuẫn hoặc làm rộng quyền. Không dùng tên/ngày sinh làm điều kiện tự gộp.
- Import nếu bổ sung phải qua staging/validation trước khi công bố; dữ liệu không hợp lệ được báo theo dòng, không bỏ qua im lặng. Luồng import phải dùng cùng invariant/ACL với CRUD.
- Lập inventory dữ liệu cũ: quan hệ sai hướng, cạnh trùng, chu trình, cross-tree, user link đáng ngờ, ngày không hợp lệ, generationLevel mâu thuẫn. Dry-run, backup, thống kê trước/sau, ánh xạ và cách rollback trước khi thay schema.
- Theo memory.md: tiếp tục làm việc trong giai đoạn base, đồng bộ V1 khi schema ổn định; không cộng dồn V2/V3 tùy tiện. Không suy điều đó thành quyền xóa/recreate DB hoặc migration đã apply. DB có dữ liệu cần script chuyển đổi được xem xét riêng.
- Không tự sửa ERD; cung cấp danh sách thay đổi để chủ dự án cập nhật theo quy ước hiện tại.

## 9. Lộ trình triển khai và điều kiện hoàn thành

| Giai đoạn | Công việc | Điều kiện qua giai đoạn |
|---|---|---|
| P0 — Chốt dữ liệu và quyền | Rà dữ liệu cũ; thống nhất vocabulary, vai cha/mẹ, status; vá authorization API tree/member hiện tại; chặn userId tùy ý; privacy cho nguồn/file | Test JWT khác clan, banned, owner-null, role giả, API cũ và file riêng tư không lọt |
| P1 — Mô hình và ghi quan hệ | Ngày thiếu/âm, alias/lifeStatus; FamilyRelationship slice; parent/partnership; validation, version, audit; chuyển dữ liệu enum cũ | Fixture mẫu đúng; DB constraint và race PG16 pass; nguồn bất đồng không tự thành sự thật |
| P2 — Tìm hồ sơ | Normalizer tiếng Việt, tên/alias và bộ lọc thuộc tính hồ sơ, ranking, suggestions, DTO riêng tư, index cơ bản | Tên trùng, đ/d, tên ngắn, alias riêng tư, phân trang và quyền cho kết quả đúng |
| P3 — Tra quan hệ | Ancestor traversal, phân loại, nhiều tuyến, mode BLOOD/FAMILY, từ xưng hô, fallback và thời điểm; tích hợp bộ lọc hậu duệ/đời theo gốc/quan hệ tham chiếu vào search | Ma trận vai vế và bộ lọc đồ thị được đối chiếu; kết quả thiếu dữ liệu không đoán |
| P4 — Cây và luồng người dùng | Graph giới hạn/lazy load, highlight kết quả, chọn A/B, lời giải thích, mobile, sửa và đề xuất | E2E tìm → chọn → tra → sửa → tra lại; không rò dữ liệu qua FE/network |
| P5 — Hoàn thiện phát hành | Merge/archive/restore, đề xuất–duyệt, benchmark, kiểm tra dữ liệu cá nhân, nâng index nếu cần, tài liệu API | Full regression, PG16, tiêu chí hiệu năng trên môi trường ghi rõ; hồ sơ rủi ro còn lại và hướng xử lý |

Sau P1, P2 với tên/thuộc tính hồ sơ và phần lõi thuật toán P3 có thể phát triển song song theo contract đã khóa; các bộ lọc dựa đồ thị chỉ hoàn thiện khi tích hợp P3. P2 có thể demo sớm; không gọi đó là đã hoàn thành yêu cầu nếu P3/P4 còn thiếu. Các trường hợp ngoại lệ đã liệt kê phải được lưu đúng và có fallback trong bản đầu, dù chưa có nhãn xưng hô chuyên biệt.

Sau mỗi phần có thay đổi code: chạy mvn clean install "-Duser.timezone=UTC", báo tổng số test/pass/fail thực tế trước phần tiếp theo; chạy thêm integration PG16 cho SQL/constraint/concurrency. Không thay kết quả hiện tại bằng số test trong memory. Cập nhật memory.md đúng phần đã verify; không commit/push khi chưa được yêu cầu.

## 10. Ma trận nghiệm thu

Mỗi dòng dưới đây là nhóm ca, có thể tách thành nhiều test tham số hóa. Đây là danh sách dự kiến, không phải số test đã chạy hoặc đã pass.

| Nhóm | Tình huống kiểm thử bắt buộc | Kết quả mong đợi |
|---|---|---|
| T01 | A = A; A/B không tồn tại; khác cây | SAME_PERSON hoặc lỗi scope đúng; không dò ra dữ liệu cây khác |
| T02 | Cha/mẹ–con; ông/bà–cháu; tổ tiên xa | Hai chiều đúng, nội/ngoại theo người hỏi |
| T03 | Anh chị em đủ hai cha mẹ chung | Đúng sibling và thứ tự khi đã biết |
| T04 | Cùng cha khác mẹ / cùng mẹ khác cha | Phân biệt loại; chiều và nhãn nhất quán |
| T05 | Chung một cha/mẹ, người còn lại chưa biết | Không kết luận full/half sibling |
| T06 | Anh/chị/em của cha và của mẹ | Cô/cậu/dì/bác/chú theo bộ từ và thứ bậc |
| T07 | Chú/cậu ít tuổi hơn cháu; vợ/chồng của bác nhỏ tuổi hơn cháu | Vai vế theo tuyến huyết thống/hôn phối tương ứng, không dựa tuổi hai người |
| T08 | Con bác ít tuổi hơn con chú | Theo chính sách gia đình, luôn kèm quan hệ cấu trúc |
| T09 | Sinh đôi, ngày sinh bằng nhau/thiếu | Không bịa thứ tự sinh |
| T10 | Anh em họ, lệch một hoặc nhiều thế hệ | Đúng tuyến; không chỉ so generationLevel |
| T11 | Cha mẹ nuôi + cha mẹ sinh học | BLOOD/FAMILY khác nhau có giải thích |
| T12 | Giám hộ, nuôi dưỡng, cha dượng/mẹ kế | Không tự trở thành huyết thống hoặc cha mẹ nuôi pháp lý |
| T13 | Nhiều hôn phối, con riêng và con chung | Không gắn sai cha/mẹ |
| T14 | Ly hôn, ly thân, góa, tái hôn cùng người | Hiện tại/lịch sử, episode và asOf đúng |
| T15 | Dâu/rể, thông gia, anh chị em vợ/chồng | Không suy huyết thống qua chuỗi hôn phối |
| T16 | Vừa họ hàng vừa hôn phối/thông gia | Không mất quan hệ huyết thống vì shortest path |
| T17 | Chung cả ông và bà | Không nhân đôi một quan hệ họ hàng |
| T18 | Chung tổ tiên qua hai nhánh độc lập | Giữ quan hệ bổ sung, không phát hiện chu trình giả |
| T19 | Hai gốc, thiếu nhánh nối, cùng họ | UNDETERMINED thay vì khẳng định không họ hàng |
| T20 | Không rõ giới tính/thứ bậc/cách gọi địa phương | Mô tả trung tính, không gán nhãn chắc chắn |
| T21 | Assertion anh em không có cha mẹ; assertion trái đồ thị | Trả quan hệ được ghi nhận hoặc AMBIGUOUS; không tạo tổ tiên giả |
| T22 | Quan hệ lịch sử bất thường, cùng giới, ART | Lưu đúng loại/căn cứ; không tự tuyên bố tư cách pháp lý |
| T23 | Tự nối; cycle 2/3/nhiều bước; sửa cạnh tạo cycle | Reject atomic, dữ liệu cũ nguyên vẹn |
| T24 | Hai request tạo chu trình/trùng cạnh/cha mâu thuẫn | Chỉ trạng thái cuối hợp lệ tồn tại trên PG16 |
| T25 | Concurrent sửa, archive, merge, revoke quyền | 409/deny đúng; không lost update/ghi trái quyền |
| T26 | Ngày đúng; thiếu ngày/tháng/năm; trước/sau/khoảng | Giữ độ chính xác, lọc năm không bịa ngày |
| T27 | Ngày âm có/không tháng nhuận, năm không rõ | Round-trip giữ nguyên; không tự quy đổi khi chưa đủ dữ kiện |
| T28 | Giỗ 30 âm, giỗ tháng nhuận, năm không có tháng nhuận | Dùng policy đã chọn, không âm thầm dời ngày |
| T29 | Can Chi không chu kỳ, tuổi mụ, nguồn bất đồng | Giữ nguyên nguồn và trạng thái chưa chắc chắn |
| T30 | Mất trước sinh chắc chắn; khoảng ngày chồng lấn | Chặn cái chắc chắn sai; không chặn oan do dữ liệu gần đúng |
| T31 | Cha mất trước sinh; mất không ngày; mất tích; cha/mẹ sinh học sinh sau con | Không suy diễn sai lifeStatus; chặn mâu thuẫn sinh học chắc chắn |
| T32 | Có dấu/không dấu, đ/Đ/d, Unicode NFC/NFD | Tìm nhất quán, giữ tên hiển thị gốc |
| T33 | Tên húy/tự/hiệu, bí danh, tên một từ/họ kép | Search đúng alias, không ép cấu trúc tên |
| T34 | Trùng tên/ngày sinh, nhiều cây có người cùng tên | Không auto-merge; đủ thông tin được phép để chọn |
| T35 | Tên ngắn, query trắng, khoảng trắng, đảo token | Theo contract, phân trang có giới hạn và ổn định |
| T36 | Gõ sai, %/_/nháy, query quá dài, sort lạ | Không injection/wildcard ngoài ý muốn; fuzzy có nhãn |
| T37 | Lọc đời theo nhiều gốc, quê quán cũ, UNKNOWN lifeStatus | Không loại nhầm hoặc gán đời giả |
| T38 | JWT lạ, cross-clan, banned, owner-null, role giả | Không đọc/sửa/search/kinship qua API cũ hay mới |
| T39 | Hồ sơ/cạnh/alias/nguồn bị ẩn ở giữa đường nối | Không lộ qua label, đường, count, rank, suggestions hoặc lỗi |
| T40 | userId người khác, claim trùng, người đại diện | Không chiếm hồ sơ hoặc tài khoản |
| T41 | Xóa/merge member có evidence, media, event, cạnh | Không mất dữ liệu ngoài dự kiến; không mở rộng ACL |
| T42 | Merge tạo self-edge/cycle/cha mẹ mâu thuẫn | Preview phát hiện; commit vẫn recheck dưới transaction |
| T43 | Graph lớn, nhiều nhánh, depth/time/node cap | Có cờ giới hạn, không “không liên quan” giả |
| T44 | Search khi sửa tên/quyền/quan hệ | Kết quả cập nhật đúng, không cache dữ liệu riêng tư cũ |
| T45 | Đường graph dài, nút hiển thị nhiều lần | Không duplicate identity, chọn và highlight đúng memberId |
| T46 | H2 pass nhưng PG khác NULL/index/lock/collation | Bộ PG16 là điều kiện phát hành phần liên quan |
| T47 | File riêng tư có public URL hoặc log chứa tên/query | Ngăn lộ ngoài endpoint; test khả năng truy cập trực tiếp |
| T48 | Yêu cầu xóa/khử nhận dạng và phục hồi archive | Hai luồng phân biệt; search/media/index không còn lộ dữ liệu đã xóa |

Fixture tối thiểu: gia đình huyết thống cơ bản; nhiều hôn phối và con riêng; nuôi/kế/giám hộ; dữ liệu lịch sử thiếu/ngày âm; họ hàng nhiều nhánh; hai clan để thử quyền. Mỗi fixture có bảng quan hệ mong đợi được duyệt thủ công; đảo A/B và thay role người gọi để kiểm tra tính nhất quán.

Mục tiêu hiệu năng đề xuất để đo, chưa phải cam kết đã đạt: dataset 10.000 hồ sơ/cây, thêm tập 50.000 để tìm giới hạn; search p95 dưới 500 ms, kinship thông thường p95 dưới 1 giây trên cấu hình test được ghi rõ. Đo có concurrency, số query, bộ nhớ và đường xấu nhất; thống nhất tải thực tế trước khi chọn index/cache. Mọi giới hạn phải hiển thị đúng trong API.

## 11. Quyết định sản phẩm cần khóa trước implementation

Phạm vi tìm hồ sơ và tra hai người đã được xác nhận. Các mặc định đề xuất để bắt đầu lập backlog:

1. Bản đầu chỉ truy vấn trong một cây được cấp quyền; không search toàn bộ gia tộc trên nền tảng.
2. Giữ đủ nội/ngoại, nuôi, kế và hôn phối; bộ lọc theo dòng nội là chế độ hiển thị.
3. Chỉ owner trực tiếp xác nhận thay đổi trước khi có cơ chế ủy quyền đáng tin cậy; thành viên gửi đề xuất.
4. Hồ sơ người còn sống và trẻ em không tự công khai; file nguồn có quyền riêng.
5. Nhãn quan hệ mô tả rõ nghĩa làm mặc định; cách gọi vùng/gia đình là cấu hình được kiểm thử.
6. Đời được công bố theo gốc và quy ước đã chọn; không dùng generationLevel nhập tay làm căn cứ quan hệ.
7. Ngày âm và dữ liệu thiếu được lưu đúng ngay từ nền model; chuyển đổi và ngày giỗ theo policy được xác nhận.
8. Kết quả luôn được phép nói “chưa đủ dữ liệu”; không dùng AI hoặc phần trăm tự tạo để xác nhận họ hàng.

Không cần chờ chốt tên gọi từng địa phương để làm P0/P1; nhưng trước khi chốt thuật toán xưng hô cần đại diện gia đình xác nhận bảng ví dụ. Những mục trên là quyết định sản phẩm trong kế hoạch, không phải yêu cầu người dùng phê duyệt thao tác ngay trong phiên lập kế hoạch.
