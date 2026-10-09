# Kế hoạch triển khai code: cây gia phả và tìm kiếm

Ngày lập: 03/10/2026. Cập nhật 04/10/2026: **backend/API G01–G14, G16 và G17 đã triển khai và kiểm thử**. Full sau review: H2/PG16.15 609/609 PASS; PG17.10 trước review 607/607 PASS; frontend G15 hoãn. Nghiệm thu cloud/văn hóa và chuyển DB production là bước vận hành còn lại, ghi rõ trong [báo cáo kiểm thử](genealogy-search-test-report.md).

Cập nhật triển khai 03/10/2026: đã lấy main tại 65f8d77, triển khai trên nhánh codex/genealogy-search. Người dùng chọn **hoàn thiện backend và API trước**; G15 frontend chưa thuộc đợt này. Bảng trạng thái phía cuối được cập nhật theo kết quả thực chạy, không theo công việc dự kiến.

Review 04/10/2026: full H2/PG16 mới nhất **609/609 PASS**. `service/` chỉ còn interface; helpers ở `support/`, snapshot ở `model/`, lỗi/handler gia phả ở `exception/`; response graph/kinship đi qua DTO mapper. Chi tiết: [familytree-code-review-2026-10-04.md](familytree-code-review-2026-10-04.md). Các tên file ở backlog ban đầu mô tả task lúc triển khai; package hiện tại dùng cấu trúc sau review.

Đặc tả nghiệp vụ và ma trận 48 nhóm nghiệm thu: [genealogy-search-implementation-plan-2026-10-03.md](genealogy-search-implementation-plan-2026-10-03.md).

Phạm vi được xác nhận: tìm hồ sơ thành viên trong cây và tra quan hệ/vai vế giữa hai người. **Quản lý nhánh/chi, trưởng chi và trưởng họ đã bị loại khỏi phạm vi**; không tạo FamilyBranch/MemberBranch, không thêm branchId/chiId, bộ lọc chi hoặc quyền quản trị theo chức danh này. Các tuyến cha/mẹ và tổ tiên chỉ phục vụ tính quan hệ, không phải module quản lý chi.

## 1. Quy ước thực hiện

- Giữ Spring Boot 3.2.5, Java 17, JPA, PostgreSQL/H2, MapStruct và ApiResponse/PageResponse hiện có.
- Module nghiệp vụ theo Controller → Service interface → Impl → Repository → Entity + Mapper. Helper chuẩn hóa và thuật toán thuần Java không cần thêm interface/factory.
- Dùng ClanAuthorization làm gốc tin cậy, dựa trên clan.owner_id; không cấp quyền từ tên role, userId trong request hoặc danh xưng gia đình.
- Không thêm cache, Neo4j, Elasticsearch, workflow engine hay AI suy đoán quan hệ. pg_trgm chỉ bổ sung nếu đo thấy cần.
- Derived finder cho truy vấn đơn giản. Search tổ hợp/ranking được khoanh trong một repository extension với Criteria/truy vấn có tham số; ghi rõ đây là ngoại lệ cần thiết của quy ước derived-only.
- Giữ namespace API cũ; sửa đồng bộ quyền của API cũ và mới. Không thay contract DELETE hoặc trường ngày cũ mà không ghi rõ phương án tương thích.
- Thay đổi schema theo quyết định giai đoạn base trong memory.md: đồng bộ V1 khi ổn định; không cộng dồn V2/V3 tùy tiện, không xóa migration đã apply, không reset DB có dữ liệu.
- Sau mỗi task có sửa code, chạy mvn clean install "-Duser.timezone=UTC", báo số test/pass/fail thật và cập nhật memory.md trước task tiếp theo. SQL, lock, partial unique/index phải kiểm tra PostgreSQL 16 thật.
- Không commit/push hoặc sửa ERD khi chưa có yêu cầu tương ứng. Checklist cuối ghi kết quả thực chạy; các con số tại từng mốc triển khai là lịch sử, full suite cuối là 607/607.

Các đường dẫn nghiệp vụ dưới đây tính từ src/main/java/com/company/project/module/familytree/ nếu không ghi khác. Sau refactor, enum ở enums/; hạ tầng và exception dùng common/*; clan/user/storage dùng module tương ứng. Không tạo lại package layer toàn cục. “Tạo” là file dự kiến cho task chưa hoàn thành.

## 2. Thứ tự và phụ thuộc

| Task | Đầu việc | Phụ thuộc | Mốc |
|---|---|---|---|
| G00 | Khóa contract và khảo sát dữ liệu | Không | Chuẩn bị |
| G01 | Vá authorization và API legacy | G00 | Nền quyền |
| G02 | Schema hồ sơ/quan hệ/ngày/nguồn | G00, G01 | Nền dữ liệu |
| G03 | CRUD hồ sơ, tên khác, ngày thiếu/âm | G02 | Dữ liệu đầu vào |
| G04 | CRUD quan hệ và ràng buộc đồ thị | G02, G03 | Dữ liệu đầu vào |
| G05 | Tìm hồ sơ và gợi ý tên | G03 | Search cơ bản |
| G06 | Đọc đồ thị có quyền và giới hạn | G04 | Hạ tầng truy vấn |
| G07 | Tra quan hệ huyết thống | G06 | Tra quan hệ |
| G08 | Quan hệ gia đình/hôn phối/theo thời điểm | G07 | Tra quan hệ |
| G09 | Xưng hô Việt Nam và thứ bậc | G07, G08 | Vai vế |
| G10 | Bộ lọc dựa trên đồ thị | G05, G07 | Search đầy đủ |
| G11 | Liên kết tài khoản với hồ sơ có xác nhận | G01, G03 | Hoàn thiện hồ sơ |
| G12 | Nguồn chứng cứ và file riêng tư | G02, G04 | Chứng cứ |
| G13 | Đề xuất, duyệt và audit | G04, G12 | Kiểm soát thay đổi |
| G14 | Archive/restore và merge an toàn | G03, G04, G13 | Bảo toàn dữ liệu |
| G15 | Giao diện tìm kiếm/cây/tra hai người | Contract G00; tích hợp G05–G14 | Tích hợp |
| G16 | PG16, kiểm thử đồng thời và hiệu năng | Các task backend liên quan | Xác minh |
| G17 | Schema cuối, tài liệu và nghiệm thu | G10–G16 | Hoàn thành |

Sau G03, G05 và phần G04 có thể phát triển độc lập. Sau G04, thuật toán quan hệ và workflow có thể phát triển độc lập theo contract. Search theo tên demo được trước; bộ lọc hậu duệ/đời/quan hệ phải đợi G10. Chưa hoàn thành yêu cầu nếu mới có G05.

## 3. Backlog triển khai cụ thể

### G00 — Khóa contract và dữ liệu mẫu

- [x] Đọc memory.md, style guide và source; inventory/restore schema main 65f8d77 trên DB test trước nâng cấp. Inventory DB triển khai thật vẫn là bước vận hành trước deploy.
- [x] Chốt hướng parent → child; vai cha/mẹ độc lập Gender; các loại BIOLOGICAL/ADOPTIVE/LEGAL và quan hệ khác không tự thành huyết thống.
- [x] Chốt trạng thái PROPOSED/ACCEPTED/DISPUTED/REJECTED, visibility MEMBERS_ONLY/RESTRICTED, lifeStatus và contract thời gian.
- [x] Lập bảng ánh xạ enum cũ PARENT_CHILD/SPOUSE/ADOPTIVE_PARENT/ADOPTIVE_CHILD/SIBLING/GRANDPARENT_GRANDCHILD/OTHER; không đoán hướng khi thiếu căn cứ.
- [x] Khóa request/response và mã lỗi; chuẩn bị fixture gia đình thường, tái hôn, nuôi/kế, dữ liệu thiếu, nhiều tổ tiên chung và hai clan.

Đầu ra: docs/genealogy-search-api-contract.md và dữ liệu fixture test. Danh sách dữ liệu cũ sai/mâu thuẫn được báo riêng; không sửa DB thật trong task khảo sát. G00 hoàn thành khi từng quan hệ mẫu có kết quả mong đợi hai chiều và các task sau không phải tự đoán ý nghĩa enum.

### G01 — Bảo vệ tree/member hiện tại

**Sửa:** controller/FamilyTreeController.java, controller/FamilyMemberController.java; service/FamilyTreeService.java, service/FamilyMemberService.java nếu đổi contract; hai Impl tương ứng; repository/FamilyTreeRepository.java, repository/FamilyMemberRepository.java. **Tạo:** service/FamilyTreeAuthorization.java để dùng chung scope cây, tái sử dụng ClanAuthorization.

- [x] Create/update/delete chỉ owner đáng tin cậy; đọc chỉ owner hoặc ACTIVE membership được cấp quyền. Clan thiếu owner phải fail-closed.
- [x] Kiểm tra clan/tree từ entity ở server, không tin clanId/userId do client tự khai. Detail không được xem trả 404; danh sách/count không chứa dữ liệu ngoài quyền.
- [x] Chặn userId khác null trong CRUD chung bằng lỗi hướng dẫn luồng G11; không âm thầm bỏ qua. Liên kết legacy đáng ngờ vào danh sách cần xác nhận.
- [x] Giới hạn page/size và bỏ log fullName/query; dùng mã định danh khi cần audit vận hành.
- [x] DELETE legacy có tham chiếu trả 409 theo đúng FK/in-use; không cascade xóa quan hệ hay con. Archive là endpoint riêng ở G14.

**Test:** FamilyTreeSecurityIntegrationTest, FamilyMemberSecurityIntegrationTest; cập nhật Mockito test hiện có cho owner principal. Nghiệm thu T38/T40 và phần xóa của T41, gồm API cũ, JWT khác clan, banned, owner-null và giả role. Không mở search trước khi task này pass.

### G02 — Nền schema không mất dữ liệu

**Sửa:** entity/FamilyTree.java, entity/FamilyMember.java, entity/FamilyRelationship.java, entity/enums/RelationshipType.java, entity/SourceEvidence.java khi cần; src/main/resources/db/migration/V1__baseline.sql.

**Tạo theo nhu cầu thực tế:** entity/MemberName.java, entity/SiblingOrderAssertion.java, entity/RelationshipEvidence.java; entity/value/GenealogyDate.java; enum cho trạng thái sống, trạng thái quan hệ, loại cha mẹ, lịch, độ chính xác ngày và visibility. Tái sử dụng enum sẵn có khi ý nghĩa thật sự khớp.

- [x] Thêm version riêng cho Tree/Member/Relationship; giữ nguyên BaseEntity auditing, không tự đổi version toàn bộ entity khác.
- [x] Member có tên gốc/search value, lifeStatus, visibility, archive metadata. Tên khác có loại, search value và visibility riêng.
- [x] Ngày có calendar, các thành phần biết được, precision/qualifier, khoảng với biên mở, rawText và tháng nhuận có trạng thái chưa biết. Dùng embeddable với override tên cột để tái sử dụng.
- [x] Giữ dateOfBirth/dateOfDeath chính xác tương thích trong giai đoạn chuyển đổi; request có cả dạng cũ và mới phải nhất quán hoặc trả 400. Ngày chỉ biết năm không được biến thành LocalDate 01/01.
- [x] Relationship có treeId, endpoint, loại/vai trò, status, visibility, khoảng hiệu lực và nguồn. Hôn phối lưu từng episode; không unique cặp người cho toàn bộ lịch sử.
- [x] Thứ tự anh chị em có phạm vi nhóm cha/mẹ và nguồn; không đặt một birthOrder toàn cục. generationLevel cũ là dữ kiện khai báo, không làm đầu vào tính vai vế.
- [x] RelationshipEvidence liên kết evidence hiện hữu với cạnh, giữ FK family_member_id hiện có nếu không có lý do thay đổi; không biến mọi evidence thành URL công khai.
- [x] FK/check/unique/index bảo đảm self-edge, trùng dữ kiện được chấp nhận, cùng cây và cardinality đúng vai trò. Partial unique của PG phải xét NULL/status/cạnh tranh chấp.

**Test:** GenealogyModelIntegrationTest, GenealogyDateTest và PG16 schema/constraint smoke. Nghiệm thu DT01–DT14, RE01/RE04/RE12/RE20 và T26–T31/T46. Báo cáo chuyển dữ liệu phải có backup/dry-run và số lượng trước/sau; không coi update schema tự động là đã chuyển dữ liệu đúng.

### G03 — CRUD hồ sơ và tên/ngày

**Sửa:** CreateFamilyMemberRequest.java, FamilyMemberResponse.java, FamilyMemberMapper.java, FamilyMemberService/Impl, FamilyMemberController và MemberRepository. **Tạo:** UpdateFamilyMemberRequest.java, GenealogyDateRequest/Response.java, MemberNameRepository.java và DTO tên khác; helper GenealogyDateValidator khi validation được tái sử dụng.

- [x] PATCH allowlist, phân biệt không gửi/null; kiểm tra sau khi merge dữ liệu để rollback atomic khi sai.
- [x] Cho phép tên Unicode một từ, họ kép, tên dân tộc/nước ngoài; sửa giới hạn min=2 hiện tại để không chặn tên một ký tự hợp lệ. Không bắt tách họ–đệm–tên.
- [x] UNKNOWN khác ALIVE; DECEASED không cần ngày mất; mất tích không tự thành đã chết.
- [x] Validate ngày chính xác và khoảng ngày; tuổi bất thường cảnh báo có nguồn, mâu thuẫn chắc chắn chặn xác nhận. Đối chiếu cạnh liên quan khi sửa ngày/gender/visibility.
- [x] Lưu ngày âm/ngày giỗ nguyên bản; chuyển âm–dương chỉ xuất khi miền và phương pháp đã kiểm chứng. Nếu chưa triển khai conversion, response nói rõ không có giá trị quy đổi, vẫn lưu dữ liệu đúng.
- [x] Alias và search value thay đổi cùng transaction; DTO tóm tắt không trả biography/userId/tài liệu nhạy cảm nếu không cần.

**Test:** FamilyMemberUpdateIntegrationTest, MemberNameTest, GenealogyDateValidationTest. Nghiệm thu ID01–ID05/ID10, DT01–DT14, T25–T35/T44. Ghi rõ các trường legacy và deprecation nếu có; không tự đổi generationLevel thành “đời đã chứng minh”.

### G04 — Slice quan hệ và mutation an toàn

**Tạo:** FamilyRelationshipController.java; FamilyRelationshipService.java và Impl; FamilyRelationshipRepository.java; Create/UpdateFamilyRelationshipRequest.java, FamilyRelationshipResponse.java, FamilyRelationshipMapper.java. Helper FamilyRelationshipValidator.java chỉ giữ logic dùng chung giữa create/update/merge/proposal.

- [x] Route POST/PATCH/GET dưới /api/v1/family-trees/{treeId}/relationships; ID cạnh phải thuộc đúng tree. Request không được tự cấp ACCEPTED hoặc quyền bằng field ngoài allowlist.
- [x] Owner ghi dữ kiện được chấp nhận; thành viên gửi đề xuất khi G13 sẵn sàng. Chưa có G13 thì trả lỗi rõ thay vì lưu thành dữ kiện thật.
- [x] Parent canonical một chiều; sibling/grandparent suy ra không lưu thành cạnh gốc. Assertion có nguồn nhưng thiếu parent giữ loại riêng.
- [x] Chu trình xét trên lớp phả hệ phù hợp; vòng qua hôn phối vẫn có thể hợp lệ. Kiểm tra lại khi đổi endpoint/type/status và khi merge.
- [x] Lock tree row trước check→write; tất cả đường ghi cấu trúc dùng cùng cơ chế. Chốt thứ tự khóa với clan/membership sau khi rà flow quyền hiện có; đọc lại quyền dưới cơ chế khóa phù hợp.
- [x] Cardinality theo loại/vai trò, không giới hạn tổng mọi cha mẹ bằng hai. Cha mất trước con sinh không tự chặn; cha/mẹ sinh học sinh sau con với ngày chắc chắn là mâu thuẫn.
- [x] Dịch unique/version/FK lỗi xác định sang 409; lỗi DB không liên quan phải đi đường lỗi chuẩn, không bị che thành “trùng”.

**Test:** FamilyRelationshipServiceTest, FamilyRelationshipSecurityIntegrationTest, FamilyRelationshipConcurrencyIntegrationTest trên PG16. Nghiệm thu RE01–RE20, T11–T24/T38/T39. Race A→B và B→A phải giữ trạng thái cuối hợp lệ, không chỉ chứng minh mỗi request đơn lẻ pass.

### G05 — Tìm hồ sơ tiếng Việt

**Sửa:** FamilyMemberService/Impl, FamilyMemberRepository, FamilyTreeController cho route scoped. **Tạo:** VietnameseNameNormalizer.java; FamilyMemberSearchRepository.java và Impl cho search tổ hợp; MemberSearchRequest.java, MemberSearchResponse.java hoặc DTO summary dùng chung.

- [x] GET /api/v1/family-trees/{treeId}/members/search và /members/suggestions; mọi predicate quyền nằm trước match/count/rank/page.
- [x] Unicode NFC cho tên gốc, NFD/remove combining marks cho search, xử lý đ/Đ, lowercase độc lập locale và gộp khoảng trắng. Tên hiển thị không bị bỏ dấu.
- [x] Rank trùng đúng dấu → bỏ dấu → alias → token; mọi token khớp cùng một tên/alias. Dùng EXISTS/distinct phù hợp để alias không nhân đôi member/count.
- [x] Ranking/tie-break trước pagination ở DB; memberId làm tie-break. Query rỗng theo list contract; tên ngắn có kết quả giới hạn, không bị fuzzy nuốt.
- [x] Bộ lọc scalar: trạng thái sống, quê quán, khoảng năm sinh, gender nếu được xem. Không nhận chiId/branchId; bộ lọc graph chưa sẵn sàng phải báo chưa hỗ trợ.
- [x] Bind SQL, escape LIKE %, _, ký tự escape, sort allowlist. Không đưa email/phone hoặc alias bị ẩn vào kết quả và lý do khớp.
- [x] Fuzzy chỉ mở nếu có nhu cầu đã kiểm chứng; chưa bật thì contract nêu rõ. Lỗi gõ không phải bằng chứng trùng danh tính.

**Test:** VietnameseNameNormalizerTest, FamilyMemberSearchIntegrationTest, FamilyMemberSearchSecurityIntegrationTest. Nghiệm thu T32–T39/T44, bao gồm tên một ký tự, NFC/NFD, nhiều alias, nhiều trang, query %/_ và không rò count.

### G06 — Đồ thị được phép xem

**Tạo:** FamilyGraphService.java và Impl; FamilyGraphResponse.java, GraphNodeResponse.java, GraphEdgeResponse.java; FamilyGraphSnapshot.java dạng DTO nội bộ bất biến. **Sửa:** TreeController và repository member/relationship cho fetch batch có scope.

- [x] GET /api/v1/family-trees/{treeId}/graph?focusMemberId=...; giới hạn ancestors/descendants/nodes/edges/depth.
- [x] Snapshot chỉ chứa nút, cạnh, trường người gọi được phép dùng; cạnh cần cả hai endpoint hợp lệ. Lọc tại truy vấn, không gửi dữ liệu ẩn để frontend tự xử lý.
- [x] Fetch theo lô, không N+1; quan hệ suy ra không khiến JSON đệ quy qua entity. Không load toàn bộ một cây không giới hạn rồi mới cắt response.
- [x] Snapshot dùng chung cho kinship; đảm bảo nhất quán bằng transaction snapshot hoặc kiểm tra version trước/sau với retry có giới hạn. ACL thay đổi cũng phải được xét, không chỉ tree.version.
- [x] Response có completeness/limitReached và version; node lặp vị trí hiển thị vẫn giữ một memberId.

**Test:** FamilyGraphIntegrationTest, FamilyGraphSecurityIntegrationTest. Nghiệm thu T18/T19/T23/T39/T43/T45; không dùng một visited(memberId) để loại mất mọi tuyến tổ tiên khác.

### G07 — Huyết thống và assertion trực tiếp

**Tạo:** KinshipService.java và Impl; KinshipRequest/Response.java; helper BloodKinshipCalculator.java và PathSummary.java khi thực sự cần. **Sửa:** TreeController để thêm route /kinship; dùng snapshot G06.

- [x] Có hướng fromMemberId=A, toMemberId=B; SAME_PERSON; 404/cross-tree theo scope.
- [x] Nhận diện trực hệ, sibling, uncle/aunt, cousin và lệch thế hệ từ parent paths. Nhánh cha/mẹ xác định theo vai trò được biết, không suy từ tên hoặc Gender.
- [x] Chung một parent, parent còn lại chưa biết: chỉ kết luận phần biết; full/half sibling chỉ khi đủ dữ kiện.
- [x] Tìm tập tổ tiên chung và đường tương ứng trong DAG; gộp tuyến tương đương nhưng giữ quan hệ độc lập. Không xem ancestor lặp lại là cycle.
- [x] Assertion trực tiếp được chấp nhận trả basis=ASSERTION, không bịa parent/LCA; xung đột assertion/graph trả AMBIGUOUS.
- [x] Không có kết nối trả UNDETERMINED; bị giới hạn trả SEARCH_LIMIT_REACHED hoặc completeness tương ứng. Không khẳng định chắc chắn không họ hàng.

**Test:** BloodKinshipCalculatorTest, KinshipIntegrationTest, KinshipSecurityIntegrationTest; fixture đảo A/B. Nghiệm thu T01–T10/T16–T21/T39/T43. BFS shortest path không quyết định nhãn quan hệ huyết thống.

### G08 — Gia đình, hôn phối và thời điểm

**Mở rộng:** KinshipServiceImpl/Response; tạo FamilyKinshipCalculator.java và RelationshipTemporalEvaluator.java cho phần logic riêng.

- [x] BLOOD chỉ cạnh/ assertion huyết thống; FAMILY bổ sung nuôi/pháp lý, kế, hôn phối, dâu/rể, quan hệ với người thân phối ngẫu.
- [x] Giám hộ/nuôi dưỡng không tự biến thành cha mẹ sinh học/nuôi hợp pháp. Con riêng không tự gắn với phối ngẫu mới.
- [x] Quan hệ lịch sử giữ episode; ly thân khác ly hôn; asOf dùng ngày quan hệ, không createdAt. Người đã mất vẫn có quan hệ phả hệ nhưng không tự thành phối ngẫu hiện tại.
- [x] Thời gian đánh giá chắc chắn có/chắc chắn không/có thể có; biên thiếu tạo kết quả chưa chắc chắn, không coi hiệu lực vô hạn.
- [x] Quan hệ hôn phối ngắn hơn không che mất huyết thống; quan hệ chưa có mẫu tên gọi vẫn trả mô tả đường đi.

**Test:** FamilyKinshipCalculatorTest, RelationshipTemporalEvaluatorTest; T11–T16/T22/T26–T31. Không trả “được phép kết hôn”; nội dung pháp lý chỉ dùng để phân biệt dữ kiện/cảnh báo theo đặc tả.

### G09 — Vai vế và xưng hô Việt Nam

**Tạo:** VietnameseKinshipResolver.java, KinshipRuleSet.java hoặc enum policy đơn giản, SiblingOrderAssertionRepository.java. **Sửa:** Tree settings DTO/mapper và KinshipResponse cho hai nhãn có hướng, ruleSetVersion và missingFacts.

- [x] Mặc định mô tả rõ nghĩa; bộ từ/policy được chọn theo gia đình, có phiên bản. Không xây engine quy tắc tổng quát.
- [x] Tách dữ kiện cấu trúc khỏi nhãn gọi; bác/chú/cô/cậu/dì xét tuyến và thứ bậc có nguồn.
- [x] Chú/cậu nhỏ tuổi hơn cháu vẫn vai trên. Anh/em họ dựa policy, thứ tự cha mẹ hoặc tuổi nếu chính sách đó được chọn.
- [x] Thứ tự thuộc nhóm cha/mẹ; sinh đôi, chỉ biết năm hoặc tuổi/nguồn mâu thuẫn phải trả chưa rõ, không tự ép thứ tự.
- [x] Nhãn hai chiều có thể khác nhau; OTHER/UNKNOWN gender hoặc thiếu thứ bậc dùng mô tả trung tính.

**Test:** VietnameseKinshipResolverTest theo bảng nghiệp vụ đã rà soát; T06–T10/T20. Nghiệm thu dựa cặp ví dụ, không chỉ snapshot chuỗi tạo từ chính implementation.

### G10 — Bộ lọc quan hệ cho search

**Mở rộng:** MemberSearchRequest, repository extension và FamilyMemberServiceImpl; tái sử dụng traversal G06/G07.

- [x] Lọc hậu duệ/ tổ tiên của một người được phép xem, đời theo gốc chỉ định và loại quan hệ với người tham chiếu.
- [x] generationLevel nhập tay không dùng làm nguồn sự thật; nhiều khoảng cách tới gốc phải có kết quả/nhãn không mơ hồ.
- [x] Áp filter lên tập trước ranking/page/count. Graph traversal bị giới hạn không được giả vờ trả đầy đủ totalElements; dùng response completeness/cursor riêng nếu chưa đếm được chính xác.
- [x] Input referenceId không được mở quyền sang cây khác; không có filter chi/nhánh quản trị.

**Test:** FamilyMemberGraphFilterIntegrationTest, T10/T19/T37/T39/T43. Kết quả search với filter quan hệ phải nhất quán với endpoint kinship cùng mode/snapshot.

### G11 — Tài khoản và hồ sơ người

**Tạo:** MemberAccountLink request/entity/repository và service slice nhỏ nếu cần trạng thái xác nhận. **Sửa:** MemberController/Service, mapper và constraint user–tree.

- [x] Owner đề nghị liên kết; tài khoản đích đang đăng nhập tự xác nhận. Không tạo user link chỉ vì owner gửi userId.
- [x] Một user tối đa một liên kết bản thân còn hiệu lực trong cây; unique ở DB và test race. Liên kết không cấp quyền biên tập tự động.
- [x] Đại diện trẻ em/người thân là quan hệ riêng, không giả thành “hồ sơ bản thân”. Chưa có luồng xác minh đại diện thì chưa mở chức năng đó.
- [x] Thu hồi/thay tài khoản/merge phải bảo toàn consent và audit; legacy không tự chuyển thành đã xác nhận.

**Test:** MemberAccountLinkSecurityIntegrationTest và concurrency PG16; ID07/ID08, T25/T40. Luồng xác nhận trong app không tự phát sinh gửi email/SMS hoặc thông báo ngoài phạm vi được yêu cầu.

### G12 — Chứng cứ và tài liệu riêng tư

**Mở slice:** SourceEvidenceController/Service/Impl/Repository/Mapper, DTO allowlist; RelationshipEvidenceRepository. **Sửa nếu cần:** storage service để cấp URL tải được phép.

- [x] Tái sử dụng entity hiện có nhưng ghi nguồn cho từng kết luận/cạnh và người cung cấp/người duyệt. “Có file” không tự chuyển status sang ACCEPTED.
- [x] Evidence có visibility; owner chỉ tiếp cận tài liệu trong phạm vi đã được phép. Endpoint/member cùng clan không tự mở quyền file.
- [x] File riêng tư dùng object key trong storage private và signed GET ngắn hạn sau authorization; presigned PUT hiện tại không thay thế quyền đọc. Không trả publicUrl cho nguồn riêng tư.
- [x] Không log fileUrl/query ký; xóa/khử nhận dạng phải xét file, alias, chỉ mục và bản audit có PII.

**Test:** SourceEvidenceSecurityIntegrationTest, PrivateEvidenceStorageTest; DT12, T39/T47/T48. Chạy với storage mock khi phù hợp; kiểm tra URL/file trực tiếp ngoài endpoint, không chỉ HTTP API.

### G13 — Đề xuất, duyệt và lịch sử sửa

**Mở slice:** ChangeProposalController/Service/Impl/Repository/Mapper; dùng ChangeReview và ModificationHistory hiện có, bổ sung repository/DTO cần thiết.

- [x] ACTIVE member gửi payload theo action/version được allowlist; không chạy JSON tùy ý như lệnh cập nhật entity.
- [x] Owner duyệt một lần; dưới transaction recheck quyền, version, chu trình, cardinality và nguồn trước áp dụng qua cùng logic G03/G04.
- [x] Hai lần duyệt đồng thời không áp dụng hai lần; đề xuất stale trả conflict hoặc yêu cầu sửa, không ghi đè dữ kiện mới.
- [x] Reject/dispute lưu trạng thái, không biến thành cạnh accepted. Audit phân quyền, hạn chế PII trong old/new value.

**Test:** ChangeProposalIntegrationTest và concurrency PG16; DT12, T21/T24/T25/T38/T39. Audit phải truy lại actor/action/version được phép, không coi “gia đình duyệt” là xác nhận pháp lý.

### G14 — Archive, restore và merge

**Mở rộng:** MemberService/Impl, MemberController, repository tham chiếu; tạo MemberMergePreviewResponse/MemberMergeRequest và helper tái sử dụng validation G04. Không tạo generic merge framework.

- [x] Archive/restore endpoint riêng; DELETE cũ còn kiểm tra dependency và báo rõ contract. Không tự cascade xóa người thân hoặc toàn cây.
- [x] Member archived mặc định không xuất hiện trong search thường; traversal không đi qua âm thầm. Owner chọn includeArchived thì nhận nhãn và giới hạn quyền rõ; archive có thể làm truy vấn thường thành UNDETERMINED.
- [x] Merge-preview liệt kê trường, alias, user link, source, edge, media/event. Commit kiểm tra version lại, lock tree rồi member theo thứ tự thống nhất, recheck invariant.
- [x] ID đã merge có trạng thái/redirect trong cùng scope; chặn tạo cạnh mới vào ID cũ. Không tự nối quyền hoặc chọn visibility ít hạn chế hơn.
- [x] Restore recheck constraint/cạnh và quyền; không hồi sinh dữ liệu đã xóa theo yêu cầu chủ thể. Archive khác xóa/khử nhận dạng.
- [x] Quyền chủ thể: owner/confirmed self gửi request, theo dõi được sau ban; process có version/attestation, durable hold trước storage I/O, chờ URL hết hạn, retry idempotent, xóa direct identifiers và mọi version file thuộc evidence. Key sai/cross-tree/merged chuyển manual review; graph/audit giữ lại có hạn chế không được gọi là anonymous.

**Test:** MemberArchiveIntegrationTest, MemberMergeIntegrationTest, race PG16; T25/T41/T42/T44/T48. Cung cấp phương án khôi phục merge đã xác nhận nếu thao tác sai, dựa audit và bản preview, không ghi “có thể undo” khi chưa thực hiện được.

### G15 — Giao diện và E2E

Repository được khảo sát chưa có package.json/frontend. Khi triển khai phải xác định frontend hiện hữu hoặc vị trí mới được người dùng chọn; không tự scaffold framework trước khi có ngữ cảnh đó. Trong lúc chưa có FE, backend vẫn hoàn thiện OpenAPI và integration flow.

- [ ] Tìm trên backend toàn tập được phép xem, không chỉ các node canvas đang tải.
- [ ] Danh sách tên trùng hiển thị năm sinh/đời/cha mẹ được phép; chọn kết quả định vị đúng memberId trong cây.
- [ ] Chọn A/B, đảo chiều, chọn BLOOD/FAMILY; hiển thị nhãn, cấu trúc, đường giải thích, thiếu dữ kiện và giới hạn.
- [ ] Đồ thị lazy load, nhiều gốc, phối ngẫu theo episode, nối đúng cha/mẹ; không dùng màu làm dấu hiệu duy nhất. Một member nhiều vị trí vẫn cùng ID.
- [ ] Chặn kết quả search cũ khi gõ nhanh bằng hủy request/sequence; ẩn action theo quyền nhưng backend vẫn quyết định quyền.
- [ ] Mobile/danh sách, bàn phím, phóng to; luồng đề xuất/sửa/merge chỉ hiển thị khi endpoint tương ứng hoàn thành.

**E2E:** tìm → chọn → tra hai chiều → sửa được duyệt → tra lại; đổi quyền → kết quả bị thu hồi; T01–T22/T34/T38/T39/T44/T45. Bộ UI không có màn hình quản lý chi hoặc trưởng chi.

### G16 — PostgreSQL, concurrency và performance

**Tạo:** test fixture/generator trong src/test, PostgreSQL integration profile/config theo quy ước hiện có; docs/genealogy-search-test-report.md ghi kết quả thực chạy.

- [x] Test unique/NULL/partial index/collation, lock cycle race, update/merge/proposal race và đổi quyền trên PG16.
- [x] Fixture 10.000 hồ sơ/cây, bổ sung 50.000 để đo giới hạn; ghi phần cứng/tải/phiên bản, p95, query count, memory và giới hạn traversal.
- [x] Mục tiêu đề xuất: search p95 < 500 ms, kinship thông thường p95 < 1 s; không công bố đạt nếu chưa đo với môi trường ghi rõ.
- [x] Xem execution plan trước nâng index; pg_trgm/fuzzy chỉ nếu cần, trong task riêng có PG test. Không thêm cache khi chưa có số liệu.
- [ ] T01–T48 phải có test tự động hoặc kịch bản thủ công ghi kết quả và người xác nhận; các ca văn hóa không thay bằng assert tự suy từ code.

Bằng chứng kỹ thuật đã được ánh xạ đủ 48 nhóm trong báo cáo. Nghiệm thu vocabulary vùng miền, dữ liệu lịch âm thực tế và private bucket cloud chưa thực hiện; checklist này không được đánh dấu hoàn tất cho nghiệm thu production.

**Nghiệm thu:** không lấy H2 pass làm bằng chứng cho PG lock/index. Test flaky cũ báo riêng; không sửa test để che hồi quy hoặc ghi lại số test lịch sử như kết quả mới.

### G17 — Đồng bộ schema và hoàn thành

- [x] V1 khớp model cuối cho DB mới; DB có dữ liệu dùng script chuyển đổi được kiểm tra và backup/rollback, không reset.
- [x] Bật lại Flyway/ddl-auto=validate theo quyết định khi schema thật sự ổn định; kiểm tra PG schema và deploy sạch trong môi trường phù hợp.
- [x] Cập nhật OpenAPI, hướng dẫn chạy và báo cáo test; ghi chính sách dữ liệu thiếu, xưng hô, ACL, archive và giới hạn search/graph.
- [ ] Rà 48 nhóm nghiệp vụ, cơ chế quyền của chủ thể và file riêng tư trước dữ liệu production.
- [x] Chạy full build, báo số test thật; cập nhật memory.md chỉ cho các task đã triển khai/verify. Danh sách thiếu/giới hạn còn lại ghi rõ, không đánh dấu tất cả hoàn thành để đóng task.

Ma trận kỹ thuật và privacy workflow đã được kiểm. Item nghiệm thu production còn mở cho đại diện gia đình/đơn vị vận hành; DB test không chứng minh dữ liệu thật hoặc cấu hình cloud.

Đầu ra đợt backend: code, schema/upgrade được kiểm trên DB test, API/OpenAPI và integration flow, báo cáo kiểm thử và memory cập nhật. Frontend/E2E UI hoãn; deployment DB thật và nghiệm thu thủ công vẫn phải theo điều kiện trong báo cáo. Commit/push là hành động riêng khi người dùng yêu cầu.

## 4. Checklist theo dõi

| Task | Trạng thái ngày 04/10/2026 | Bằng chứng thực chạy |
|---|---|---|
| G00 | Contract/fixtures/inventory schema main trên DB test hoàn thành; inventory production trước deploy | API contract, legacy fixture và upgrade report |
| G01 | API cũ/mới được bảo vệ; H2 + PG16/17 verified | 10 tree security; full 607/607 mỗi môi trường |
| G02 | Model/ngày/V1 và ràng buộc PostgreSQL hoàn thành | 8 date; 4 SQL schema checks PG16; fresh migrate + validate |
| G03 | CRUD hồ sơ/alias/ngày, ACL và đối chiếu quan hệ hoàn thành | 12 profile HTTP; full 607/607 |
| G04 | Quan hệ typed, invariants và tree lock hoàn thành | Opposite-parent race PG16/17; partial unique/composite FK SQL |
| G05 | SQL search/suggestions/rank/paging/ACL và backfill hoàn thành | Unicode/token/alias/rank tests; backfill 3 rồi 0 |
| G06 | Graph/snapshot/RR/ACL/limits hoàn thành | Graph HTTP và full PG16/17; source/delivery caps rõ |
| G07 | BLOOD/DAG/assertion/two-way/limits hoàn thành | 17 calculator + kinship HTTP; full 607/607 |
| G08 | FAMILY/asOf/episodes hoàn thành | 9 temporal + 7 family calculator + HTTP; full PG16/17 |
| G09 | Policy/order/resolver hoàn thành; vocabulary vùng miền cần gia đình xác nhận | Pure + HTTP resolver/order; DESCRIPTIVE fallback |
| G10 | Filter quan hệ/tổ tiên/hậu duệ/đời có completeness hoàn thành | 6 graph-filter HTTP; limited count không giả đầy đủ |
| G11 | Consent/link/revoke/unique hoàn thành | 7 HTTP gồm race; PG16 schema và upgrade verified |
| G12 | API/ACL/private sealing hoàn thành; bucket thật chưa kiểm | 7 HTTP + 6 SDK/mock, unknown versioning fail closed |
| G13 | Proposal/review/version/ACL/audit hoàn thành | Double-approval race; flow approve rồi search/kinship |
| G14 | Archive/restore/merge và DIRECT_IDENTIFIERS hold/retry hoàn thành | 13 lifecycle + 8 privacy HTTP; PG16 upgrade 48/48 |
| G15 | Frontend hoãn theo yêu cầu người dùng | OpenAPI và 3 backend integration flow; chưa E2E UI |
| G16 | PG16/17 full regression, concurrency, benchmark và EXPLAIN hoàn thành | 607/607 mỗi DB; 10k/50k đo p95/query/heap; ma trận T01–T48 |
| G17 | V1/upgrade/backfill/baseline/docs hoàn thành trên DB test | PG16 fresh 4/4, upgrade 48/48, baseline 17/17; production rehearsal còn lại |

Mỗi lần thực hiện cập nhật dòng task kèm ngày, file thực sửa và lệnh/kết quả kiểm chứng. File kế hoạch được tạo không đồng nghĩa task implementation đã hoàn thành.
