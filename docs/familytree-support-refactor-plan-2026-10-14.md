# Kế hoạch điều chỉnh familytree/support

Ngày lập: 14/10/2026. Trạng thái: **đã triển khai S00–S05 và W01; kết quả kiểm chứng ở cuối tài liệu**.

Mục tiêu: đọc được luồng tính quan hệ và xưng hô theo các bước nghiệp vụ rõ ràng; nhận biết vai trò của từng người và ý nghĩa từng kết quả trung gian. Giữ hành vi hiện có của API, thuật toán, phân quyền và dữ liệu.

Kế hoạch dựa trên working tree đang có thay đổi chưa commit, bao gồm việc chuyển validator sang package riêng và thay đổi `MemberGraphFilter`. Những thay đổi này là đầu vào của kế hoạch, không reset hoặc ghi đè. Kết quả test lịch sử trong `memory.md` không phải kết quả kiểm chứng working tree hiện tại. Tại thời điểm lập kế hoạch chưa sửa source hoặc chạy test. Người dùng sau đó yêu cầu triển khai; kết quả thực hiện được ghi riêng ở cuối tài liệu.

**1. Phạm vi và hướng thiết kế**

| Thành phần | Điều chỉnh dự kiến | Kết quả cần đạt |
|---|---|---|
| `BloodKinshipCalculator` | Chia các bước duyệt tổ tiên, gom bằng chứng, kiểm assertion; tên biến theo vai; khóa gom nhóm có kiểu | Đọc hàm chính biết thứ tự xử lý; kiểm mâu thuẫn không còn ternary lồng sâu |
| `FamilyKinshipCalculator` | Tách ba nhóm quan hệ; đặt tên chiều lời gọi; làm rõ việc gom theo thời gian | Quan hệ nuôi/pháp lý, trực tiếp và thông gia có luồng riêng |
| `VietnameseKinshipResolver` | Làm rõ chọn vai, chọn từ, thiếu/mâu thuẫn thứ bậc và đảo chiều | Người đọc theo được từ bằng chứng đến hai lời gọi mà không phải giải mã boolean/chuỗi ghép |
| `MemberGraphFilter` | Tách ba bước lọc, dựng danh sách kề và duyệt; đặt tên giới hạn | Giao của các bộ lọc và cách báo kết quả chưa đầy đủ thể hiện rõ |
| Các helper nhỏ | Giữ cấu trúc hiện có; chỉ chỉnh tên/chú thích liên quan khi cần | Không tạo thêm tầng để thay thế các helper vốn đã ngắn, đúng trách nhiệm |

Giữ kiến trúc modular monolith và các use-case interface hiện có. Ưu tiên private method và record nội bộ; không thêm interface/Impl cho calculator thuần Java, generic graph engine, strategy theo từng danh xưng, cache hoặc dependency mới. Không nhân đôi `KinshipResponse.Relation/Path` thành model rồi thêm mapper chỉ để đổi tầng trong đợt này. Giữ chữ ký public `calculate(...)`, `resolve(...)` và ruleSetVersion v2.

**2. Các chặng thực hiện**

Thứ tự: **S00 → S01 → S02 → S03 → S04 → S05**. Mỗi chặng thay đổi code phải hoàn tất kiểm chứng và báo số test trước khi chuyển chặng tiếp theo. Không chạy nhiều Maven build đồng thời trong cùng checkout.

| Chặng | Phạm vi file | Công việc và điều kiện hoàn tất |
|---|---|---|
| S00 — Baseline | Working tree, test hiện có | Ghi nhận diff sẵn có; chạy full H2 `clean install`; đọc số test thực tế. Nếu lỗi, phân biệt lỗi có sẵn/môi trường với lỗi do thay đổi sau này trước khi tiếp tục. Không tự mở rộng sang sửa module khác. |
| S01 — Quan hệ huyết thống | `support/BloodKinshipCalculator.java`, test tương ứng | Làm rõ các bước thuật toán và dữ liệu gom nhóm; kết quả, thứ tự, giới hạn và cờ mâu thuẫn giữ nguyên. |
| S02 — Quan hệ gia đình | `support/FamilyKinshipCalculator.java`, test tương ứng | Tách ba nhóm quan hệ và diễn đạt hai chiều lời gọi; giữ nguyên episode, thời gian và cách bổ sung BLOOD. |
| S03 — Xưng hô | `support/VietnameseKinshipResolver.java`, `KinshipVocabularyTerms.java`, các kiểu phụ trợ/test liên quan khi cần | Điều phối rõ ba nhóm quan hệ; chọn vai tường minh; giữ nguyên fallback, override và cả hai chiều. |
| S04 — Bộ lọc đồ thị | `support/MemberGraphFilter.java`, test tương ứng | Tách các bước lọc và duyệt, giữ dữ liệu nhiều khoảng cách thế hệ và propagation của `limited`. |
| S05 — Tổ chức và tài liệu | Nhóm kinship, import caller/test, tài liệu | Đánh giá gom package sau khi luồng đã rõ; chỉ di chuyển package trong một diff riêng. Bổ sung hướng dẫn đọc có ví dụ. |

**S01 — Chi tiết thay đổi calculator huyết thống**

- Đổi `a/b/pa/pb` thành `fromAncestry/toAncestry/fromPath/toPath`; dùng `fromMemberId/toMemberId` tại nơi có thể nhầm vai.
- Tách private method theo trách nhiệm: lập index cha/mẹ theo con, thu thập quan hệ theo đường tổ tiên, loại cặp có người chung dưới tổ tiên đang xét, bổ sung assertion, kiểm tương thích assertion, sắp xếp và giới hạn kết quả. Tên dự kiến: `indexParentsByChild`, `collectStructuralRelations`, `hasSharedMemberBelowAncestor`, `addRecordedAssertions`, `isAssertionCompatible`, `sortAndLimitRelations`.
- Đổi khóa nối chuỗi thành record nội bộ `RelationGroupKey`, giữ đúng các trường đang dùng: khoảng cách hai phía, nhánh hai phía và basis. Giữ `LinkedHashMap` và thứ tự duyệt hiện tại.
- Bỏ tham số `graph` không dùng trong `describe`. Không thay đổi điều kiện hoặc thời điểm tăng bộ đếm khi di chuyển code.
- Giữ việc duyệt nhiều đường tổ tiên; không thay bằng shortest path hoặc gộp mọi traversal thành một framework dùng chung.

**S02 — Chi tiết thay đổi calculator gia đình**

- Tách bước tính trạng thái thời gian của từng cạnh khỏi ba luồng: `collectNonBiologicalParentRelations`, `collectDirectFamilyRelations`, `collectAffinityRelations`.
- Thay `String[]` và `labels[0]/labels[1]` bằng record nội bộ `DirectionalLabels(fromCallsTo, toCallsFrom)`.
- Thay khóa nối chuỗi đường/thời gian bằng `AffinityKey(memberIds, temporalState)`; danh sách trong key phải bất biến và giữ thứ tự người trên đường.
- Bỏ map `byId` đang chỉ được tạo/ghi mà không đọc. Đặt tên cho giới hạn 20 proof trung gian, phân biệt với `maxPaths` do request yêu cầu.
- Tiếp tục tái sử dụng overload tính đường cha–con hiện có. Chưa tách `ParentPathKinshipCalculator` hay chuyển `Analysis` sang model riêng: chỉ xét lại nếu sau chia method vẫn có trách nhiệm dùng chung khó nhận biết.

**S03 — Chi tiết thay đổi resolver**

- Giữ ba nhánh `resolvePeers`, `resolveParentSibling`, `resolveParentSiblingSpouse` và dùng lại `KinshipOrderResolver`, `RelativeOrder`, `ParentSiblingContext`, `AffinalPath`.
- Phân biệt rõ: xác định vai từ bằng chứng → xét thứ bậc → chọn danh xưng → tạo lời gọi/mô tả → đảo chiều. Việc xét thứ bậc tiếp tục gắn với đúng nhóm cha/mẹ.
- Thay ghép chuỗi rồi `KinshipTerm.valueOf()` bằng ánh xạ tường minh tới các enum đã có. Dùng tên method thể hiện việc chọn từ cho người thân hoặc phối ngẫu; loại bỏ cách đọc phải suy nghĩa từ hai boolean tại caller. Không tạo enum/policy class cho mọi nhánh nhỏ.
- Mặc định giữ `parseAffinalPath` là private method và làm rõ các bước kiểm tra. Chỉ tách một parser thuần Java nếu sau chỉnh sửa phần kiểm đường vẫn che khuất luồng chọn lời gọi; parser không tự tìm đường mới hoặc đọc DB.
- Chú thích ngắn về hướng so sánh, lý do giữ mô tả và nguồn thứ bậc; không thêm comment diễn giải lại từng dòng code.

**S04 — Chi tiết bộ lọc**

- Đổi `r/a/f/s/lo/hi` thành `request/bloodAnalysis/familyAnalysis/nextStep/minGeneration/maxGeneration` theo ngữ cảnh.
- Tách lọc hướng, lọc khoảng thế hệ và lọc loại quan hệ thành private method; giữ nguyên thứ tự và phép giao các tập ID.
- Tách dựng adjacency khỏi vòng duyệt; giữ trạng thái đã thăm theo cặp `(memberId, depth)`, vì một người có thể xuất hiện ở nhiều khoảng cách thế hệ.
- Đặt tên giới hạn 1.000 ứng viên và 40.000 trạng thái; giữ nguyên vị trí tăng/kiểm bộ đếm và ý nghĩa `limited`. Không đổi sang chỉ lưu một khoảng cách cho mỗi người.
- Giữ input validation ở validator/service theo thay đổi hiện có; không đưa phần đó trở lại `support`.

**S05 — Package và tài liệu**

Đích tổ chức đề xuất là `support/kinship/` cho chín lớp có sẵn: `BloodKinshipCalculator`, `FamilyKinshipCalculator`, `VietnameseKinshipResolver`, `KinshipOrderResolver`, `KinshipVocabularyTerms`, `RelationshipTemporalEvaluator`, `RelativeOrder`, `ParentSiblingContext`, `AffinalPath`. Quyết định di chuyển sau S04, dựa trên việc nhóm này có giúp tìm code dễ hơn mà vẫn giữ các kiểu nội bộ ở package-private. Không chia tiếp thành nhiều thư mục chỉ chứa một lớp.

Giữ `MemberGraphFilter`, `FamilyTreeAuthorization`, `GenealogyAudit`, `VietnameseNameNormalizer` ở `support/`. Cập nhật import của `KinshipServiceImpl`, `MemberGraphFilter` và toàn bộ caller/test thực tế khi di chuyển. Giữ `FamilyGraphSnapshot` ở `model/`, DTO ở `dto/response/`. S05 chỉ di chuyển package/import và cập nhật tài liệu, không đồng thời sửa thuật toán.

Hướng dẫn đọc cần có sơ đồ `snapshot đã lọc quyền → tính quan hệ → chọn xưng hô → response`, bảng trách nhiệm từng lớp và ví dụ An là con Lan, Hoa là em gái Lan; thể hiện cả An → Hoa và Hoa → An. Không dùng số dòng hoặc số class làm chỉ tiêu chất lượng.

**3. Hành vi bắt buộc giữ nguyên**

| Nhóm | Tiêu chí hồi quy |
|---|---|
| Huyết thống | Giữ nhiều đường tổ tiên và các tuyến nội/ngoại độc lập; tổ tiên lặp không tự trở thành cycle; chỉ kết luận full/half siblings khi đủ dữ kiện. Assertion không tạo cha/mẹ hoặc tổ tiên chung giả. |
| Bằng chứng và thứ tự | Khóa mới gom đúng như khóa cũ; thứ tự relations, paths, ancestor IDs và lựa chọn khi chạm cap giữ nguyên. Phân biệt cắt đường giải thích với hết ngân sách tìm kiếm. |
| Giới hạn | Giữ cap 5.000 trạng thái của calculator, 50.000 cặp của BLOOD, 20 quan hệ, proof trung gian FAMILY, maxDepth/maxPaths và các cap riêng của bộ lọc. Không biến SEARCH_LIMIT_REACHED thành kết luận không có quan hệ. |
| Gia đình và thời gian | FAMILY bổ sung BLOOD; nuôi/pháp lý, giám hộ/chăm sóc, phối ngẫu/partner và các episode giữ nghĩa riêng. Giữ asOf, khoảng ngày chưa chắc chắn và lịch sử; quan hệ sinh học không mất do chết/ly hôn. |
| Xưng hô | Giữ policy, ba preset, override, CHAU/CON và fallback độc lập theo request. UNKNOWN/CONFLICT/proof bị cắt không được suy đoán thêm; PARTNER không tự thành SPOUSE. Lời gọi và mô tả giữ riêng; hai chiều đúng vai. |
| Quyền và API | Chỉ tính trên snapshot đã được lọc quyền, không tự query thêm node/cạnh kín. Giữ JSON, status/error code, ruleSetVersion, tính bất biến và việc request xưng hô không ghi DB. |
| Tìm kiếm | Bộ lọc chạy trước paging/count; giữ nhiều khoảng cách thế hệ; kết quả giới hạn không được công bố tổng như thể đã tìm đủ. |

**4. Kiểm chứng khi triển khai**

Tận dụng test đang có, bổ sung trường hợp đầu vào/đầu ra có giá trị khi thiếu coverage; không viết test cho từng private method chỉ vì vừa tách method.

| Chặng | Nhóm test tập trung |
|---|---|
| S01 | `BloodKinshipCalculatorTest`, `KinshipIntegrationTest`; chú ý assertion hai chiều/có hoặc thiếu số thế hệ, gom proof và limit |
| S02 | `FamilyKinshipCalculatorTest`, `RelationshipTemporalEvaluatorTest`, `FamilyKinshipIntegrationTest`; chú ý episode, temporal state khác nhau và hướng thông gia |
| S03 | `VietnameseKinshipResolverTest`, `VietnameseKinshipVocabularyTest`, `KinshipOrderResolverTest`, `KinshipVocabularySettingsIntegrationTest`, `KinshipQueryVocabularyIntegrationTest` |
| S04 | `FamilyMemberGraphFilterIntegrationTest`, `FamilyMemberSearchIntegrationTest`; bổ sung case kết hợp root+direction và budget ứng viên/trạng thái nếu hiện chưa được bảo vệ |
| S05 | Full suite và rà import/package/caller; không thêm test chỉ để chứng minh file đã chuyển thư mục |

Sau từng chặng có thay đổi code, chạy:

```powershell
mvn clean install "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
```

Nếu `mvn` không có trên PATH, xác minh Maven executable cục bộ trước khi dùng đường dẫn ghi trong `memory.md`. Ghi tổng tests/failures/errors/skipped từ Surefire của lần chạy mới; báo môi trường, lệnh và lỗi nếu có. Kiểm `git diff --check`, phạm vi diff và quy ước import/braces/package. Không đổi expected output để làm test xanh nếu chưa xác định đó là thay đổi nghiệp vụ được yêu cầu.

Mỗi chặng chỉ hoàn tất khi test liên quan và full H2 đều pass, không thêm test skipped để che lỗi, và không có khác biệt hành vi chưa giải thích. Sau mỗi phiên có sửa code, cập nhật `memory.md` bằng kết quả đã chạy thật. Nếu cần kiểm chứng PostgreSQL, dùng DB test riêng; không chạy trên DB thật. Không khẳng định hiệu năng được cải thiện khi chưa đo; chỉ đo lại khi có thay đổi về số lần duyệt/độ phức tạp hoặc bằng chứng hồi quy.

**5. Hạng mục riêng về khóa cây và invariant**

Hạng mục W01 tách khỏi S01–S05 vì chạm luồng ghi, approve và merge. Trạng thái hiện tại: `validator/FamilyRelationshipValidator` đọc repository, kiểm duplicate/parent conflict/cycle/toàn cây và sửa canonical key. Những caller đã kiểm tra vẫn lấy khóa cây trước khi gọi; việc đặt class trong `validator/` là vấn đề ranh giới trách nhiệm, chưa đủ kết luận có race.

Phương án W01:

- Đổi `FamilyTreeAuthorization.writeTree` thành `lockTreeForWrite` và cập nhật mọi caller; giữ nguyên transaction, thời điểm khóa, ACL và lỗi 403/404.
- Đưa invariant dùng chung vào `FamilyRelationshipInvariantService` + implementation theo quy ước service của dự án, dùng từ các luồng relationship/member/lifecycle. Giữ một bản kiểm toàn cây; không sao chép thuật toán vào mỗi service.
- Input-only validation ở `RelationshipRequestValidator`; invariant đọc trạng thái cây phải được kiểm trong transaction sau khi khóa cây. Merge preview có thể tính trước, nhưng commit phải kiểm lại dưới khóa. Không mở `REQUIRES_NEW` cho invariant.
- Kiểm chứng `FamilyRelationshipIntegrationTest`, `FamilyMemberUpdateIntegrationTest`, `MemberLifecycleIntegrationTest`, `ChangeProposalIntegrationTest`, `FamilyTreeSecurityIntegrationTest`; chú ý opposite-parent race, concurrent merge, stale version, rollback và cycle khi approve. Chạy regression khóa/concurrency trên PostgreSQL test riêng trước khi xác nhận tương đương hành vi khóa.

W01 không phải điều kiện để cải thiện khả năng đọc của calculator; cần theo dõi như một chặng riêng và không ghi là đã xử lý sau khi chỉ hoàn thành S01–S05.

**6. Điều kiện nghiệm thu toàn đợt support**

- Hàm chính thể hiện rõ các bước; người đọc nhận ra chiều FROM/TO và vai từng người bằng tên biến/accessor.
- Các trách nhiệm hiện có được sắp xếp rõ hơn, không phát sinh framework hoặc chuỗi helper phải nhảy qua nhiều file mới hiểu một quy tắc.
- Có bằng chứng test mới cho đúng code đã sửa; giữ contract, dữ liệu, quyền, giới hạn và thứ tự kết quả.
- Tài liệu đọc code và `memory.md` phản ánh đúng việc đã hoàn thành. Các quyết định hoãn, gồm W01 hoặc di chuyển package nếu không cần, được ghi rõ.
- Không thay schema/migration, không commit/push/deploy nếu chưa có yêu cầu tương ứng.

**7. Kết quả triển khai ngày 14/10/2026**

| Chặng | Kết quả full H2 clean install |
|---|---|
| S00 baseline trên working tree có sẵn | 758/758 PASS, 73 suite |
| S01 calculator huyết thống và regression nguồn tổ tiên | 762/762 PASS, 73 suite |
| S02 calculator gia đình và regression episode/thời gian | 764/764 PASS, 73 suite |
| S03 resolver với ánh xạ vai tường minh | 764/764 PASS, 73 suite |
| S04 filter và regression giao bộ lọc/ngân sách | 768/768 PASS, 74 suite |
| S05 chín lớp/sáu test kinship chuyển package, cập nhật caller | 768/768 PASS, 74 suite |
| W01 invariant service và tên thao tác khóa cây | 768/768 PASS, 74 suite |

Các lượt PASS trên đều 0 failures/errors/skipped. Lượt S01 đầu tiên có một error: test mới với số thế hệ null phát hiện ternary unbox `Integer null` trong builder của nguồn tổ tiên. Đã thay builder thành nhánh tường minh, giữ thế hệ chưa biết là null và chạy lại full build thành công. Đây là sửa lỗi hành vi đã xác định, ngoài việc tổ chức lại code.

Chín lớp đã vào `support/kinship`. Parser đường thông gia được giữ private trong resolver; không thêm parser/engine/dependency. Các record khóa và lời gọi có tên nằm nội bộ calculator. `FamilyRelationshipInvariantService` dùng chung cho các writer; các method kiểm tra tương đương source cũ sau đổi tên/class, không mở transaction mới. Predicates ancestry/partnership chuyển sang `RelationshipType`. Caller lấy khóa qua `lockTreeForWrite` ở đúng vị trí cũ.

Hướng dẫn đọc: [familytree-support-reading-guide.md](familytree-support-reading-guide.md). Không sửa schema/migration, không commit/push. Full PostgreSQL 17.10 `clean install`: **768/768 PASS**, 74 suite, 0 failures/errors/skipped. Dùng database mới `genealogy_support_refactor_20261014`, Flyway V1 và Hibernate validate trên cụm native tạm loopback cổng 15434; cụm đã dừng sau kiểm chứng. Không dùng credential hoặc database triển khai có sẵn. Javac parser kiểm **203 Java file**: 0 lỗi cú pháp/package/wildcard/control-block/concrete type trong thư mục service-interface. Diff whitespace PASS. Chưa đo lại benchmark; PG16, Docker và live upstream không chạy trong phiên này.

**8. Điều chỉnh sau phản hồi về hai calculator**

Người dùng phản hồi hai lớp vẫn dài và khó hiểu sau đợt S01–S05. Kiểm tra source trước lượt điều chỉnh: Blood 508 dòng, Family 401 dòng; overload tổng quát, mô tả cấu trúc và kiểu Analysis vẫn thuộc Blood dù Family cần dùng chung.

Đã tách theo trách nhiệm thực tế:

- `ParentPathKinshipCalculator`: duyệt tổ tiên và gom bằng chứng dùng chung, giữ nguyên các vị trí đếm ngân sách và thứ tự duyệt.
- `ParentPathKinshipDescriber`: bốn nhóm phân loại bằng private method rõ nghĩa, dùng một builder cho mỗi quan hệ; không trộn mô tả với traversal.
- `FamilyAffinityCalculator`: đường qua phối ngẫu/partner, gồm gom proof theo thời gian và nhãn hai chiều; hướng bước dùng enum nội bộ.
- `KinshipWords`: từ cha/con cơ bản được dùng bởi cả hai loại đường.
- `model/KinshipAnalysis`: record kết quả chung, thay kiểu lồng `BloodKinshipCalculator.Analysis`; không nhân đôi Relation/Path của HTTP DTO.

Blood hiện tập trung vào sinh học, nguồn xác nhận và ưu tiên kết quả. Family phối hợp các nhóm quan hệ gia đình, chỉ inject temporal evaluator và không phụ thuộc Blood. Đã cập nhật các constructor/kiểu kết quả nội bộ tại test; chữ ký HTTP và assertion đầu ra giữ nguyên. Các helper mới package-private, không thêm interface/Impl/engine/factory/dependency.

C01 shared parent paths/describer: full H2 clean install **768/768 PASS**. C02 affinity/temporal: full H2 clean install **768/768 PASS**. Mỗi lượt 74 suite, 0 failures/errors/skipped. Full PostgreSQL 17.10 của lượt điều chỉnh này: **768/768 PASS**, 74 suite, 0 failures/errors/skipped, DB mới `genealogy_calculator_refactor_20261014` trên cụm native tạm 15434, Flyway V1/Hibernate validate; cụm đã dừng. Parser **208 Java file PASS**, diff whitespace PASS. Blood hiện 129 dòng; Family 209 dòng. Kết quả PG17 ở mục 7 vẫn thuộc lượt trước; đây là lần chạy mới cho cấu trúc calculator mới. Chưa đo lại benchmark.

**9. Điều chỉnh VietnameseKinshipResolver sau phản hồi**

Resolver trước lượt điều chỉnh này có 496 dòng, còn trộn đọc proof, policy/preset/override và định dạng lời gọi. Đã giữ resolver làm lớp điều phối, chuyển đọc vai/thứ bậc vào `KinshipProofReader`, chuyển lựa chọn từ vào `KinshipVocabularyTerms` hiện có, chuyển định dạng/chiều nhãn vào `KinshipAddressFormatter`. `AffinalPath.fromExplanation()` tạo đường có vai rõ sau khi kiểm đủ ba PARENT_CHILD và một SPOUSE; đối chiếu source xác nhận điều kiện kiểm đường tương đương method cũ sau di chuyển.

Giữ constructor `VietnameseKinshipResolver(KinshipOrderResolver)`, `resolve(...)`, `version(...)`, ruleSetVersion v2 và contract HTTP. Không thêm interface/strategy/engine hoặc Spring bean cho helper mới. Đọc proof theo snapshot hiện tại; mâu thuẫn thứ bậc được xử lý trước việc dựng context/nhãn của phối ngẫu.

Thêm hai case public resolver (hai chiều) bảo vệ việc không dùng danh xưng phối ngẫu khi cạnh SPOUSE không còn trong snapshot. Full H2 R01 clean install: **770/770 PASS**, 74 suite, 0 failures/errors/skipped. Sau đối chiếu guard và chuẩn hóa trình bày, full PG17.10 clean install **770/770 PASS**, 74 suite, 0 failures/errors/skipped. DB mới `genealogy_resolver_refactor_20261014`, cụm native tạm loopback 15434, Flyway V1/Hibernate validate; cụm đã dừng. Parser **210 Java file PASS**, diff whitespace PASS. Resolver hiện 181 dòng, proof reader 131, vocabulary 161, formatter 87, affinal path/parser 93; không dùng số dòng làm mục tiêu thay cho phân chia trách nhiệm. Chưa benchmark mới, không commit/push.
