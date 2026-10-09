# Bộ xưng hô theo vùng và gia đình

Ngày 04/10/2026. Backend/API; cấu hình độc lập với chính sách xác định thứ bậc.

## Cấu hình và API

Chủ cây dùng `PATCH /api/v1/family-trees/{treeId}/settings`. Lấy version hiện tại từ response cây trước khi PATCH. Ví dụ:

```json
{
  "expectedVersion": 12,
  "kinshipPolicy": "PARENT_ORDER",
  "kinshipVocabulary": "SOUTHERN",
  "kinshipJuniorAddress": "CON",
  "kinshipTermOverrides": {
    "PATERNAL_OLDER_SISTER": "o",
    "PATERNAL_YOUNGER_SISTER": "o"
  }
}
```

`DESCRIPTIVE` mặc định dùng mô tả. `PARENT_ORDER`/`AGE_ORDER` bật danh xưng theo bộ từ; hai policy khác nhau ở cách xét anh/em họ. Thứ bậc của cô/chú/cậu/dì/bác xét với cha/mẹ tương ứng, không xét tuổi cháu.

Bộ từ mặc định `NORTHERN`, cách gọi chiều cháu mặc định `CHAU`; chọn `CON` là lựa chọn riêng, không tự bật khi chọn `SOUTHERN`. Bỏ một trường PATCH giữ nguyên; gửi map `{}` xóa tùy chỉnh; gửi map có key thay toàn bộ map. Trường mới không nhận null; key phải thuộc enum, tối đa 16 vai, nhãn tối đa 40 ký tự, không trắng/điều khiển/`<>`. Owner và expectedVersion được kiểm trong transaction khóa cây; validation sai không ghi một phần.

Response cây trả ba trường cấu hình. Response kinship trả `kinshipVocabulary`/`kinshipJuniorAddress`, `ruleSetVersion=vn-{policy}-{vocabulary}-{junior}-v2` (chữ thường, ví dụ `vn-parent_order-southern-con-v2`) và graphVersion. Mỗi relation có `fromCallsTo`, `toCallsFrom` cùng `fromToDescription`, `toFromDescription`. Ví dụ chọn CON, người cô gọi cháu là “con”, nhưng mô tả vẫn “cháu” và type/basis/path không đổi thành quan hệ cha mẹ.

## Bộ từ khởi đầu

Mỗi preset là quy ước khởi đầu để gia đình chọn; không suy từ địa chỉ và không khẳng định mọi người cùng vùng dùng giống nhau. Gia đình có thể ghi “o”, “già”, “bác gái”… bằng overrides.

| Vai đối với cha/mẹ của cháu | Key | NORTHERN | CENTRAL | SOUTHERN |
|---|---|---|---|---|
| Anh cha | PATERNAL_OLDER_BROTHER | bác | bác | bác |
| Em trai cha | PATERNAL_YOUNGER_BROTHER | chú | chú | chú |
| Chị cha | PATERNAL_OLDER_SISTER | bác | cô | cô |
| Em gái cha | PATERNAL_YOUNGER_SISTER | cô | cô | cô |
| Anh mẹ | MATERNAL_OLDER_BROTHER | bác | cậu | cậu |
| Em trai mẹ | MATERNAL_YOUNGER_BROTHER | cậu | cậu | cậu |
| Chị mẹ | MATERNAL_OLDER_SISTER | bác | dì | dì |
| Em gái mẹ | MATERNAL_YOUNGER_SISTER | dì | dì | dì |

Tám key phối ngẫu thêm hậu tố `_SPOUSE` vào key cùng dòng:

| Phối ngẫu của | NORTHERN | CENTRAL | SOUTHERN |
|---|---|---|---|
| Anh cha | bác | bác | bác |
| Em trai cha | thím | thím | thím |
| Chị cha | bác | mô tả | dượng |
| Em gái cha | chú | mô tả | dượng |
| Anh mẹ | bác | mợ | mợ |
| Em trai mẹ | mợ | mợ | mợ |
| Chị mẹ | bác | mô tả | dượng |
| Em gái mẹ | chú | mô tả | dượng |

Preset phối ngẫu trên dùng khi giới tính hai người phù hợp tên gọi truyền thống đó. Khi giới tính chưa rõ/cặp cùng giới, giữ mô tả; chủ cây có thể chọn override của vai đã xác định. `PARTNER` không tự nhận danh xưng dành cho `SPOUSE`.

## Quy tắc suy luận và giới hạn

1. Calculator xác định cấu trúc trước; resolver chỉ bổ sung lời gọi và mô tả, không sửa type/basis/tổ tiên/đường chứng minh.
2. Đọc thứ tự có nguồn trong cùng nhóm cha/mẹ, có bắc cầu; kết hợp khoảng ngày sinh đủ chắc chắn. Ngày âm chưa quy đổi, ngày thiếu/chồng lấn không chứng minh lớn/nhỏ.
3. Thiếu thứ bậc: so nhãn của cả hai khả năng. Hai nhãn giống nhau mới dùng danh xưng và vẫn giữ `PARENT_SIBLING_ORDER_UNAVAILABLE`; khác nhau giữ mô tả.
4. Nguồn trái ngày hoặc thứ tự các tuyến trái nhau: giữ mô tả, `ORDER_CONFLICT`; service trả `AMBIGUOUS`. Proof bị rút gọn giữ `ORDER_PROOFS_TRUNCATED`.
5. Cơ sở nuôi/pháp lý có thể dùng từ gọi trong FAMILY, nhưng lời gọi/mô tả vẫn ghi “tuyến gia đình được ghi nhận: nuôi/pháp lý”. Lịch sử vẫn có nhãn và temporalState, asOf vẫn do calculator lọc trước.
6. Thím/mợ/dượng dựa tuyến bốn cạnh thật: cháu → cha/mẹ → ông/bà → anh/chị/em của cha/mẹ → SPOUSE, hoặc chiều ngược. Tuyến không khớp, nhiều tuyến bất đồng hoặc vai chưa rõ giữ mô tả.

Phạm vi tùy chỉnh hiện tại là cô/chú/cậu/dì/bác và phối ngẫu, cùng chiều cháu/con. Các biến thể bố/ba/tía, mẹ/má/mạ, ông/bà/cụ/kỵ, xưng hô theo dân tộc hoặc từng người chưa có key riêng. Không coi 3 preset là bao phủ mọi cách gọi Việt Nam. Thuật toán vẫn giữ mô tả cho vai họ hàng xa và các tuyến không được hỗ trợ.

## Thiết kế code và schema

`FamilyTree` lưu enum và `@ElementCollection Map<KinshipTerm,String>` trong `family_tree_kinship_terms`; không thêm dependency hoặc engine cấu hình. Snapshot copy bất biến settings trong cùng transaction với facts đã authorize. `VietnameseKinshipResolver` dùng `KinshipVocabularyTerms` package-private làm bảng preset. HTTP DTO có mô tả riêng, không phụ thuộc entity/snapshot.

Sau refactor cùng ngày, resolver chia `resolvePeers`/`resolveParentSibling`/`resolveParentSiblingSpouse`; `KinshipOrderResolver` giữ nguồn thứ bậc trong nhóm cha/mẹ, khoảng ngày sinh, combine và reachability. `RelativeOrder.reverse()` đổi góc nhìn; `ParentSiblingContext` và `AffinalPath` đặt tên các vai. Parser kiểm đủ bốn cạnh trước khi tạo đường phối ngẫu. API `resolve(graph, from, to, relation)`, HTTP contract, calculator, schema và ruleSetVersion v2 giữ nguyên. Cách đọc code và ví dụ An–Lan–Hoa tại [mô tả refactor](kinship-resolver-refactor-2026-10-04.md).

Base V1 và script nâng cấp từ main `65f8d77` bổ sung 2 cột và 1 bảng (50 bảng ứng dụng). DB đã apply V1 cũ phải giữ migration/history đã apply và thiết kế migration tăng thêm trên bản sao; không repair checksum hoặc chạy lại script main. Hướng dẫn tại [schema README](genealogy-schema/README.md).

## Cơ sở chọn preset

- [Grace Chew, luận án Huddersfield 2015, bảng 4-2/4-3](https://eprints.hud.ac.uk/id/eprint/26897/1/Grace_Chew_Chye_Lay_Final_Dissertion.pdf#page=109): so sánh Hà Nội/Huế/TP.HCM, có biến thể trong vùng. NORTHERN dùng “bác” cho vai trên cha/mẹ làm mặc định; cách gọi “già” có thể override.
- [Lê Sao Mai, luận án UED 2023, tr.109–111](https://daotao.ued.udn.vn/wp-content/uploads/2023/11/LUAN-AN_sao-mai_BAN-IN-BV-CAP-TRUONG-28.11.pdf#page=121): từ ngữ Quảng Nam–Đà Nẵng cho thấy các biến thể khác Huế. CENTRAL vì vậy giữ mô tả cho chồng của cô/dì tới khi gia đình chọn nhãn.
- [Sở Văn hóa và Thể thao TP.HCM, tài liệu giao tiếp trong gia đình, mục 2.2.3.1](https://svhtt.hochiminhcity.gov.vn/tin-chi-tiet/-/chi-tiet/tai-lieu-chuyen-%C4%91e-giao-tiep-ung-xu-van-hoa-trong-%C4%91oi-song-gia-%C4%91inh-phan-2-19273-1955.html): ghi nhận cách gọi con/cháu trong giao tiếp miền Nam; code giữ lựa chọn CHAU/CON độc lập với cấu trúc quan hệ.

## Kết quả kiểm thử thực chạy

- Sau refactor resolver: full `mvn clean install` H2 **739/739** và PostgreSQL 17.10 **739/739**, 0 fail/error/skip mỗi môi trường; PG17 dùng DB mới `genealogy_kinship_refactor_20261004`, Flyway V1 rồi Hibernate validate. Baseline **737/737** trên H2/PG17 thuộc lần triển khai bộ từ trước refactor.
- Hai full run mới chạy lại vocabulary **103/103**, settings/API **25/25**, resolver **8/8** và order helper mới **2/2**; focused **138/138**. Bao gồm luồng PATCH → snapshot → kinship hai chiều.
- Phiên triển khai bộ từ trước refactor: fresh PG17 SQL **6/6**, gồm constraints mới. Restore fixture main và upgrade 43→50 bảng, giữ 3 profiles/4 statements/1 evidence/1 proposal; backfill 3 rồi 0. Regression trên upgrade **34/34** trước baseline, **9/9** sau baseline với Flyway bật. Không chạy lại các lượt này trong refactor vì không đổi schema.
- Parser sau refactor: 156 file production + 35 file test familytree, 0 inline qualified type/annotation, wildcard import, thiếu braces hoặc lỗi package/boundary.

PG16 và benchmark cũ chưa chạy lại cho bộ từ mới; cấu hình map thêm truy vấn collection nên số SQL/độ trễ cũ không phải phép đo mới. DB kiểm thử riêng được dừng sau kiểm tra; DB triển khai thật chưa được chuyển đổi. Chi tiết tại [báo cáo kiểm thử](genealogy-search-test-report.md).
