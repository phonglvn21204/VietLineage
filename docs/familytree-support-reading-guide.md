# Cách đọc code hỗ trợ gia phả

Luồng bắt đầu tại `KinshipServiceImpl.kinship()`. Service lấy snapshot đã lọc quyền, tính quan hệ, chọn lời xưng hô và tạo response. Các lớp thuật toán không tự đọc repository hoặc bổ sung dữ kiện nằm ngoài snapshot.

```mermaid
flowchart LR
    A[KinshipServiceImpl] --> B[FamilyGraphService: snapshot đã lọc quyền]
    B --> C[BloodKinshipCalculator: quan hệ huyết thống]
    B --> D[FamilyKinshipCalculator: bổ sung quan hệ gia đình]
    C --> E[VietnameseKinshipResolver: chọn xưng hô]
    D --> E
    E --> F[KinshipResponse]
```

`FamilyKinshipCalculator` chỉ chạy khi chọn FAMILY. Kết quả của nó được bổ sung vào kết quả BLOOD; quan hệ nuôi/pháp lý hoặc một đường qua phối ngẫu không thay thế quan hệ huyết thống đã tìm được.

| Nơi đọc | Trách nhiệm |
|---|---|
| `support/kinship/BloodKinshipCalculator` | Chọn cạnh sinh học, gọi thuật toán đường cha–con dùng chung, bổ sung nguồn xác nhận huyết thống và sắp ưu tiên kết quả |
| `support/kinship/FamilyKinshipCalculator` | Điều phối quan hệ cha–con nuôi/pháp lý, quan hệ trực tiếp và phần thông gia theo thời gian |
| `support/kinship/ParentPathKinshipCalculator` | Duyệt các đường tổ tiên và gom bằng chứng; được cả Blood và Family dùng trực tiếp |
| `support/kinship/ParentPathKinshipDescriber` | Phân loại đường đã chứng minh thành trực hệ, anh/chị/em, cô/chú hoặc anh/em họ và tạo mô tả cấu trúc |
| `support/kinship/FamilyAffinityCalculator` | Duyệt đường có phối ngẫu/partner, giữ giới hạn và gom các episode theo đường/thời gian |
| `support/kinship/KinshipWords` | Các từ mô tả cha/con cơ bản dùng chung giữa đường cha–con và đường thông gia |
| `model/KinshipAnalysis` | Kết quả bất biến dùng chung: relations, limited và conflictingAssertion |
| `support/kinship/VietnameseKinshipResolver` | Điều phối ba nhóm quan hệ: đọc proof → chọn từ → tạo lời gọi → áp chiều truy vấn |
| `support/kinship/KinshipProofReader` | Đọc vai và thứ bậc từ các proof đã có, chuẩn hóa về người cháu và anh/chị/em của cha/mẹ |
| `support/kinship/KinshipAddressFormatter` | Định dạng lời gọi/mô tả, qualifier, missingFacts và đảo bốn trường nhãn theo chiều truy vấn |
| `support/kinship/KinshipOrderResolver` | Kết hợp nguồn thứ bậc trong đúng nhóm cha/mẹ với khoảng ngày sinh; trả OLDER/YOUNGER/UNKNOWN/CONFLICT |
| `support/kinship/KinshipVocabularyTerms` | Chọn danh xưng theo policy, thứ bậc, preset và override; chọn lời gọi cháu/con |
| `support/kinship/RelationshipTemporalEvaluator` | Xét thời gian từng cạnh; quy tắc dùng cạnh và tổng hợp trạng thái thời gian của đường FAMILY |
| `support/kinship/ParentSiblingContext`, `AffinalPath`, `RelativeOrder` | Các vai và hướng so sánh nội bộ; không phải entity hoặc API riêng |
| `support/MemberGraphFilter` | Giao các bộ lọc hướng, thế hệ và loại quan hệ; giữ nhiều khoảng cách thế hệ |
| `support/FamilyTreeAuthorization` | Kiểm quyền đọc/ghi; `lockTreeForWrite` lấy khóa cây cho luồng ghi |
| `service/FamilyRelationshipInvariantService`, `service/impl/FamilyRelationshipInvariantServiceImpl` | Kiểm toàn cây, chu trình, trùng cạnh, vai cha/mẹ và ngày dưới transaction/khóa cây của caller |
| `support/GenealogyAudit`, `VietnameseNameNormalizer` | Ghi metadata phiên bản; chuẩn hóa tên cho lưu trữ, tìm kiếm và maintenance |

Ví dụ: An là con của Lan, Lan và Hoa có cha/mẹ chung, Hoa là em gái Lan. Với tuyến mẹ, thứ bậc rõ và preset cho phép, An gọi Hoa là “dì (em của mẹ)”. Hoa gọi An là “cháu” hoặc “con” theo cấu hình. Truy vấn Hoa → An đảo hai lời gọi; cấu trúc quan hệ và chiều đường chứng minh vẫn theo truy vấn.

```text
An → Lan → tổ tiên chung ← Hoa

subjectId           = An
referenceParentId   = Lan
parentSiblingId     = Hoa
side                = MATERNAL
order               = YOUNGER  (Hoa so với Lan)
```

Đọc `resolveParentSibling()` cho ví dụ này. `KinshipProofReader.parentSibling()` xác định vai; `KinshipOrderResolver` xét thứ bậc; `KinshipVocabularyTerms` xác định vai trong bộ từ; resolver tạo mô tả/lời gọi rồi `KinshipAddressFormatter.inQueryDirection()` áp chiều truy vấn. Tuổi Hoa so với An không quyết định Hoa là cô/dì hay cháu.

Đọc `resolveParentSiblingSpouse()` khi có thêm phối ngẫu. `AffinalPath.fromExplanation()` chỉ dùng đường chứng minh đã có, kiểm đúng ba cạnh cha–con và một cạnh SPOUSE. `KinshipProofReader.parentSiblingSpouse()` kết hợp proof/thứ bậc, còn resolver xử lý fallback hoặc chọn từ. PARTNER hoặc một đường thiếu cạnh không tự trở thành vai thím/mợ/dượng.

Trong calculator, `fromCallsTo` là lời FROM gọi TO, `toCallsFrom` là lời TO gọi FROM. `DirectionalLabels` đặt tên hai chiều này. `RelationGroupKey` và `AffinityKey` thể hiện tiêu chí gom bằng chứng; `LinkedHashMap` giữ thứ tự gặp các nhóm.

Hai loại giới hạn có nghĩa khác nhau:

- `explanationsTruncated`: quan hệ đã được tìm thấy nhưng chỉ giữ một phần đường giải thích; không tự có nghĩa toàn bộ tìm kiếm đã hết ngân sách.
- `limited`/`SEARCH_LIMIT_REACHED`: dữ liệu hoặc số trạng thái/cặp/quan hệ vượt giới hạn; kết quả có thể chưa đầy đủ, kể cả khi danh sách quan hệ rỗng.

Trong `MemberGraphFilter`, trạng thái duyệt gồm `(memberId, depth)`. Một người có thể có nhiều khoảng cách tới root do các đường tổ tiên khác nhau; không thay bằng tập ID đã thăm hoặc `generationLevel` nhập tay. Khi kết hợp root với hướng, các tập ID được lấy giao, còn khoảng cách giữ theo root.

Các test nên đọc cùng code: `BloodKinshipCalculatorTest`, `FamilyKinshipCalculatorTest`, `VietnameseKinshipVocabularyTest`, `KinshipOrderResolverTest` trong `support/kinship`, và `MemberGraphFilterTest` trong `support`. Test HTTP kinship/search kiểm việc nối thuật toán với API, snapshot và quyền xem.

Đối với luồng ghi, đọc service use case trước: lấy khóa cây bằng `lockTreeForWrite` → kiểm phiên bản/quyền và dựng thay đổi → `FamilyRelationshipInvariantService` kiểm trạng thái cuối → lưu/audit trong cùng transaction. `validator/` giữ các kiểm tra input thuần; preview merge phải được kiểm lại khi commit dưới khóa.

Đọc hai calculator chính theo trách nhiệm:

- Blood: cạnh sinh học → `ParentPathKinshipCalculator` → đối chiếu nguồn huyết thống → sắp ưu tiên.
- Family: tính thời gian → `ParentPathKinshipCalculator` cho tuyến nuôi/pháp lý → cạnh gia đình trực tiếp → `FamilyAffinityCalculator` cho thông gia.

Family không gọi Blood. Hai lớp dùng chung thuật toán đường cha–con và `KinshipAnalysis`; chế độ FAMILY của API vẫn do `KinshipServiceImpl` ghép kết quả BLOOD với phần bổ sung. Overload tổng quát trước đây nằm trong Blood đã chuyển thành method nội bộ của helper đường cha–con; constructor của Family chỉ nhận `RelationshipTemporalEvaluator`. Các helper thuần Java ở package-private, không có interface/factory/Spring bean riêng.

Với resolver, bắt đầu ở `resolve()`: bảo đảm mô tả ban đầu → guard đường/nguồn/giới hạn → chọn nhóm peer, cô/chú hoặc phối ngẫu. Các nhánh không đủ dữ kiện giữ mô tả hiện có. `KinshipProofReader` không tìm thêm đường quan hệ; `AffinalPath.fromExplanation()` yêu cầu đủ cạnh trong snapshot hiện tại. Mâu thuẫn thứ bậc được xử lý trước khi dựng nhãn; `KinshipAddressFormatter` chỉ đảo lời gọi/mô tả, giữ nguyên cấu trúc và đường chứng minh.
