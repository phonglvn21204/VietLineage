# Refactor resolver xưng hô Việt Nam

Ngày 04/10/2026. Giữ kiến trúc calculator/resolver, API HTTP và ruleSetVersion v2 của bộ xưng hô đã triển khai. Thay đổi này chia trách nhiệm trong code để người đọc nhận ra vai của từng người và chiều so sánh thứ bậc.

## Cấu trúc sau refactor

Các lớp nằm trong `module/familytree/support`:

| Lớp | Trách nhiệm |
|---|---|
| `VietnameseKinshipResolver` | Điều phối các nhóm quan hệ; tạo mô tả, chọn danh xưng và gắn hai chiều lời gọi |
| `KinshipOrderResolver` | Thứ tự anh/chị/em có nguồn trong một nhóm cha/mẹ; khoảng ngày sinh; kết hợp bằng chứng; kiểm tra bắc cầu của nguồn thứ bậc |
| `RelativeOrder` | `OLDER`, `YOUNGER`, `UNKNOWN`, `CONFLICT`; `reverse()` đảo góc nhìn |
| `ParentSiblingContext` | Người cháu, cha/mẹ tham chiếu, anh/chị/em của cha/mẹ, tuyến cha/mẹ, giới tính và thứ bậc |
| `AffinalPath` | Các vai trong một đường chứng minh qua phối ngẫu đã được kiểm tra; giữ thêm parentRole và basis |
| `KinshipVocabularyTerms` | Bảng preset Bắc/Trung/Nam hiện có; gia đình vẫn có thể override |

`ParentSiblingContext` và `AffinalPath` là record nội bộ package. Tuyến cha/mẹ giữ các giá trị `PATERNAL`/`MATERNAL`/`UNSPECIFIED` đang dùng trong contract. Resolver nhận `KinshipOrderResolver` qua constructor injection của Spring; không thêm dependency.

Public API vẫn là:

```java
public Relation resolve(
        FamilyGraphSnapshot graph, Long from, Long to, Relation relation)
```

`KinshipServiceImpl` tiếp tục gọi API này. Calculator giữ trách nhiệm tìm cấu trúc, tổ tiên chung, paths, cơ sở BLOOD/FAMILY và thời gian. Resolver đọc snapshot và các paths đã cung cấp; không tìm thêm tuyến quan hệ.

## Ba luồng nghiệp vụ

`resolve()` khởi tạo mô tả từ kết quả calculator rồi áp dụng các guard về path, assertion và proof bị cắt. Ba nhánh xử lý riêng:

- `resolvePeers()`: anh/chị/em và anh/chị/em họ cùng thế hệ. `AGE_ORDER` xét khoảng ngày sinh của hai người anh/em họ; `PARENT_ORDER` xét thứ bậc các nhánh cha/mẹ. `DESCRIPTIVE` giữ mô tả của anh/em họ.
- `resolveParentSibling()`: cô/chú/cậu/dì/bác. Tạo `ParentSiblingContext`, xét anh/chị/em của cha/mẹ so với chính cha/mẹ đó, chọn từ gọi và giữ mô tả riêng.
- `resolveParentSiblingSpouse()`: thím/mợ/dượng và các danh xưng phối ngẫu theo preset/override. Chỉ dùng đường được `parseAffinalPath()` xác nhận đủ cạnh.

## Thứ bậc luôn có nhóm cha/mẹ

Chữ ký tách ra giữ thêm `parentId` so với ví dụ đề xuất:

```java
public RelativeOrder resolve(
        FamilyGraphSnapshot graph,
        Long parentId,
        Long firstMemberId,
        Long secondMemberId)
```

`SiblingOrderAssertion` gắn với một cha/mẹ cụ thể. Helper chỉ nhận nguồn thuộc `parentId` và có cả hai cạnh cha/mẹ–con trong snapshot. Vì vậy một lời ghi nhận trong nhóm khác, hoặc một cạnh đã bị lọc khỏi snapshot, không trở thành bằng chứng thứ bậc cho nhóm đang xét.

`resolveFromAssertions()` xây cạnh người lớn hơn → người nhỏ hơn và dùng `reachable()` cho nguồn thứ bậc bắc cầu. Đây là duyệt nguồn thứ tự, không duyệt graph để tìm họ hàng. `resolveFromBirthRange()` chỉ kết luận khi hai khoảng ngày sinh không chồng lấn. `combine()` giữ bốn trạng thái cũ; nguồn và ngày trái nhau, hoặc các proof cho kết luận trái nhau, trả `CONFLICT`.

## Ví dụ An và Hoa

An là con của Lan; Lan và Hoa cùng có cha/mẹ; Hoa là em gái Lan. Path calculator cung cấp cho truy vấn An → Hoa dẫn đến context:

```text
subjectId           = An
referenceParentId   = Lan
parentSiblingId     = Hoa
side                = MATERNAL
parentSiblingGender = FEMALE
order               = YOUNGER
```

`memberBelowCommonAncestor()` đặt tên cho việc lấy người nằm ngay dưới tổ tiên chung trên mỗi path. `resolveBranchOrder()` vẫn kết hợp tất cả proof; `referenceParentId` trong context chỉ đặt tên người cha/mẹ trong proof hợp lệ đầu tiên, không thay thế việc kết hợp đó.

Với truy vấn An → Hoa, thứ bậc giữa hai nhánh An/Hoa là Lan so với Hoa; `reverse()` chuyển nó thành Hoa so với Lan. Với truy vấn Hoa → An, thứ bậc đã có đúng góc nhìn đó. Mỗi trường hợp đều tạo cùng context nghiệp vụ.

Policy `PARENT_ORDER`, preset có vai `MATERNAL_YOUNGER_SISTER = dì`, cấu hình `CON` cho kết quả:

```json
{
  "fromCallsTo": "dì (em của mẹ)",
  "toCallsFrom": "con",
  "fromToDescription": "em của mẹ",
  "toFromDescription": "cháu"
}
```

`buildBidirectionalResult()` đổi bốn trường này khi from là người vai cô/chú. Type, basis, paths, khoảng cách thế hệ và thời gian giữ đúng chiều truy vấn của calculator.

## Chuẩn hóa đường qua phối ngẫu

Parser nhận explanation gồm 5 người và 4 cạnh, kiểm tra endpoints from/to rồi chuẩn hóa về:

```text
subject → referenceParent → commonAncestor → parentSibling → spouse
```

Trước khi tạo `AffinalPath`, parser xác nhận ba cạnh `PARENT_CHILD` đúng hướng và cạnh `SPOUSE` nối đúng hai người. Các chỉ số `0..4` nằm trong parser; nhánh nghiệp vụ dùng các accessor có tên của record. ParentRole của cạnh cháu–cha/mẹ và basis của ba cạnh được giữ để chọn tuyến và nhãn nuôi/pháp lý/lịch sử.

Nhiều explanation không tương thích, đường sai cạnh hoặc `PARTNER` giữ kết quả mô tả của calculator. Preset phối ngẫu vẫn kiểm tra giới tính phù hợp vai; override và fallback giữ hành vi trước refactor.

## Hành vi được giữ

- `UNKNOWN`: chỉ chọn từ gọi nếu hai khả năng lớn/nhỏ cho cùng nhãn; vẫn giữ missingFacts về thứ bậc.
- `CONFLICT`: giữ mô tả và `ORDER_CONFLICT`; proof bị cắt giữ `ORDER_PROOFS_TRUNCATED`.
- Override ưu tiên preset. `DESCRIPTIVE` giữ mô tả, không dùng danh xưng tùy chỉnh hoặc CON.
- Lời gọi và mô tả là các trường riêng; CON không đổi quan hệ cháu thành cha mẹ.
- Giữ qualifier anh/em cùng một cha/mẹ, nuôi/pháp lý và quan hệ lịch sử.
- Endpoint, payload, schema, version string và các calculator không thay đổi trong refactor này.

## Kiểm thử đã chạy

- Focused: **138/138 PASS**, gồm vocabulary **103**, settings/API **25**, resolver **8** và order helper mới **2**.
- Full `mvn clean install` H2: **739/739 PASS**, 71 suite, **0 fail/error/skip**.
- Full `mvn clean install` PostgreSQL 17.10: **739/739 PASS**, 71 suite, **0 fail/error/skip**; database mới `genealogy_kinship_refactor_20261004`, cổng 15434, Flyway V1 rồi Hibernate validate, 50 bảng ứng dụng và một Flyway history.
- Hai full run đều chạy lại vocabulary **103/103**, settings/API **25/25**, resolver **8/8** và order helper **2/2**.
- Parser: **191 file Java** familytree, gồm 156 production + 35 test; **0** inline qualified type/annotation, wildcard import, thiếu braces, sai package hoặc sai boundary.

Hai test mới bảo vệ phạm vi nhóm cha/mẹ khi nhiều nguồn trái nhau và loại bỏ nguồn thiếu cạnh cha/mẹ–con tương ứng trong snapshot. Các assertion xưng hô/settings cũ được giữ; chỉ cập nhật cách khởi tạo resolver trong hai unit test.

Lệnh full H2 dùng `-Duser.timezone=UTC` và `-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true`; full PostgreSQL thêm `-Dspring.profiles.active=postgres` với DB_URL trỏ database test mới. Kết quả **737/737** của lần triển khai bộ từ trước là lịch sử, không được dùng làm bằng chứng cho refactor. Không đổi schema nên các lượt SQL constraints/upgrade/baseline và benchmark trước đó không được chạy lại trong phiên này. Chi tiết tại [báo cáo kiểm thử](genealogy-search-test-report.md).
