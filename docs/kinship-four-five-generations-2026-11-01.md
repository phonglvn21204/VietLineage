# Xưng hô trực hệ và nhánh bên đến khoảng cách 5 thế hệ

Ngày đối chiếu: 01/11/2026. Bộ quy tắc `vn-{policy}-{vocabulary}-{juniorAddress}-v4`.

## Cách đếm và căn cứ từ ngữ

Khoảng cách thế hệ là số cạnh cha–con được chứng minh, không phải trường số đời nhập trên hồ sơ. Bản thân → cha → ông → cụ → kỵ là 4 cạnh nhưng gồm 5 đời người.

| Khoảng cách | NORTHERN / CENTRAL | SOUTHERN | Chiều xuống |
|---|---|---|---|
| 1 | cha/mẹ | cha/mẹ (giữ quy tắc hiện có) | con |
| 2 | ông/bà nội hoặc ngoại | ông/bà nội hoặc ngoại | cháu |
| 3 | cụ ông/cụ bà | ông cố/bà cố | chắt |
| 4 | kỵ ông/kỵ bà | ông sơ/bà sơ | chút |
| 5 | tổ tiên bên nội/ngoại | tổ tiên bên nội/ngoại | chít |

Căn cứ: [Trần Văn Giang, *Sẽ có một ngày*, trang in 185](https://www.nongnghiephaingoai.com/wp-content/uploads/2019/02/Cuon6_SeCoMotNgay_By_TranVanGiang.pdf) phân biệt cha mẹ, ông bà, cụ, kỵ rồi các bậc tổ tiên; [Cao Đài Từ Điển, quyển 1, trang in 178](https://www.daotam.info/booksv/pdf/NguyenVanHong/CaoDaiTuDien%28v2012%29%20Q1.pdf) ghi cách gọi ông sơ ở hàng cao tổ. Nguồn sau được dùng để đối chiếu từ “sơ”, không áp đặt hệ nghi lễ lên mọi gia đình. [Vương Trung Hiếu, Thanh Niên, 02/09/2022](https://thanhnien.vn/chau-chat-chut-chit-va-cac-ten-goi-thu-bac-truyen-thong-trong-gia-dinh-nguoi-viet-xua-va-nay-1851495736.htm) đối chiếu các bậc chắt, chút, chít với khoảng cách 3, 4, 5 và phân biệt biến thể lịch sử.

Ở khoảng cách 5, “tổ tiên” là tên gọi chung của bậc trên, không phải danh xưng riêng chỉ duy nhất đời thứ 5. Số thế hệ vẫn nằm trong mô tả và `fromUp/toUp`; không tự gán người này là thủy tổ của dòng họ. Các preset là quy ước mặc định, chưa phải bộ từ bao phủ mọi địa phương; CENTRAL tiếp tục dùng cách gọi chung cụ/kỵ. Không thêm schema hoặc cấu hình override trực hệ.

## Quy tắc nhánh bên

- Anh/chị/em của ông/bà thuộc hàng ông/bà; khi đủ vai và thứ bậc, dùng ông bác, ông chú, ông cậu, bà bác, bà cô, bà dì tùy preset. [Bảng thuật ngữ quan hệ gia đình, Washington Department of Health](https://doh.wa.gov/sites/default/files/2024-03/344085-GeneticsGlossary-Vietnamese.pdf) cũng phân biệt nhóm ông chú/cậu/bác và bà cô/dì/bác với ông/bà trực hệ.
- Anh/chị/em của cụ/kỵ dùng nhãn theo hàng vai vế có chữ “họ” và kèm mô tả cụ thể, ví dụ `cụ ông họ (anh của cụ ông nội)` hoặc `bà sơ họ (chị của kỵ ông nội)`. Đây là cách trình bày quan hệ của sản phẩm, không khẳng định mỗi nhãn là tên gọi địa phương duy nhất. Nhánh bên lệch 5 thế hệ giữ mô tả cụ thể, ví dụ `anh của tổ tiên bên nội`, không tạo danh xưng ghép chưa có căn cứ.
- Anh/chị/em họ của cha/mẹ có thể là bác/chú/cô/cậu/dì **họ**. Họ hàng ngang đời dù tổ tiên chung cách 4 hoặc 5 thế hệ vẫn là anh/chị/em họ. Không dùng tổng số cạnh đường đi để suy ra vai ông/cụ.
- Với nhánh bên lệch 1–2 thế hệ, chiều xuống là cháu (hoặc cháu họ); lệch 3, 4, 5 lần lượt là chắt, chút, chít. Không biến nhánh bên thành con hoặc khẳng định anh em ruột khi nguồn chỉ chứng minh cùng cha/mẹ.
- `PARENT_ORDER` đọc thứ bậc của hai nhánh tại tổ tiên chung. `AGE_ORDER` đối với anh em họ lệch đời so người họ hàng với **tổ tiên của người trẻ ở cùng thế hệ**, không so trực tiếp tuổi của hai đầu truy vấn. `DESCRIPTIVE` giữ cách mô tả cho nhánh bên. `CON` tiếp tục chỉ áp dụng cho các tuyến cô/chú/bác/phối ngẫu gần đã hỗ trợ; không thay chắt/chút/chít hay họ hàng xa thành con.

## Tính nhất quán của API

- Trực hệ dùng vai cha/mẹ từ cạnh cuối, nội/ngoại từ cạnh đầu nhìn từ người trẻ. Nhánh bên lấy vai của tổ tiên tham chiếu ở cùng thế hệ với người họ hàng. Reader chỉ đọc proof đã cấp; kiểm đủ cạnh, chiều và điểm đầu/cuối, không tìm thêm đường.
- Mọi đường đã gộp cùng quan hệ đều được xét. Vai khác nhau được hạ về trung tính; thứ bậc mâu thuẫn giữ mô tả gốc và `ORDER_CONFLICT`. Proof bị cắt hoặc thiếu cạnh không được dùng để gán danh xưng mới.
- Đổi vocabulary chỉ đổi `fromCallsTo/toCallsFrom`. Mô tả nhánh bên dùng từ chung Bắc để giữ `fromToDescription/toFromDescription` ổn định giữa các lựa chọn vùng miền. Đảo FROM/TO hoán đổi đủ bốn trường lời gọi/mô tả.
- Giữ nguyên type, basis, số cạnh, degree/removed, nguồn, thời gian, phạm vi đọc. Đường nuôi/pháp lý giữ chú thích nguồn; đường có phối ngẫu giữ FAMILY_PATH và mô tả phối ngẫu, không bị đổi thành huyết thống chỉ vì có 4–5 cạnh.
- FE dùng `*Calls*` cho danh xưng/“gọi là”; dùng `*Description` và proof cho phần giải thích. Không suy danh xưng từ số đời hồ sơ, không hardcode `ruleSetVersion`.

## Phạm vi kiểm thử

`VietnameseKinshipExtendedGenerationTest` kiểm tên gọi trực hệ 4–5, nhánh bên và anh em họ lệch đời, AGE_ORDER, thiếu/mâu thuẫn thứ bậc, thiếu/truncated proof, nuôi, phối ngẫu và hai chiều. Ma trận 180 ca bao gồm 20 dạng khoảng cách từ hai đầu đến tổ tiên chung trong phạm vi 0–5 × 3 policy × 3 vocabulary; giữ kiểm tra khoảng cách, nguồn, degree và đối xứng bốn trường đầu ra.

`KinshipQueryVocabularyIntegrationTest` bổ sung HTTP cho trực hệ 4–5, chuyển preset, đảo hai đầu, giới hạn độ sâu, hồ sơ trung gian bị ẩn và cousin lệch đời trên nhánh sâu 5 thế hệ. Kết quả chạy thực tế được ghi tại `memory.md`; không coi kiểm thử H2 là bằng chứng UI hoặc PostgreSQL/native concurrency.
