# Contract backend gia phả

## Yêu cầu khử thông tin định danh (G14)

POST /family-trees/{treeId}/privacy-requests nhận memberId/reason: owner hoặc tài khoản có confirmed self link; legacy userId không chứng minh danh tính. GET collection và /{id} chỉ owner/requester, requester vẫn theo dõi khi membership bị gỡ. Người chưa có verified link phải xác minh danh tính qua quy trình thủ công của đơn vị vận hành.

POST /privacy-requests/{id}/process chỉ owner, nhận expectedVersion/expectedMemberVersion, confirmation=REMOVE_DIRECT_IDENTIFIERS và externalCopiesHandled=true sau rà soát bản sao ngoài scope tự động. Thiếu attestation hoặc subject đã merged trả REQUIRES_MANUAL_REVIEW. Hold archive/RESTRICTED commit trước storage I/O; hồ sơ/file không được chỉnh/restore/cấp download mới. Nếu đã cấp file URL, purgeNotBefore là thời điểm được thử process lại (6 phút từ hold). Storage lỗi 503 giữ PROCESSING, lấy GET mới để retry với version mới. Không có scheduler ngầm; client/operator theo dõi trạng thái và gọi lại.

COMPLETED chỉ có scope=DIRECT_IDENTIFIERS: gỡ tên/alias/search keys/ngày/tiểu sử/URL của profile, file và metadata nguồn, notes incident, proposal/review liên quan; tách media và gỡ text event của subject; revoke consent và bỏ recovery payload trong cây. S3 kiểm trạng thái versioning và xóa cả phiên bản/delete marker; lỗi quyền/object lock/API không hỗ trợ versioning không được báo hoàn tất. Không restore profile này. Đồ thị liên kết, IDs và audit/consent metadata hạn chế vẫn giữ; **không phải cam kết ẩn danh hoàn toàn**, không xóa User hoặc file dùng chung của người khác. Owner phải xử lý public/CDN/media copies, free text ở hồ sơ khác, bản backup và chính sách retention riêng trước attestation. Bộ mock không chứng minh xóa cloud thật.

Ngày lập: 03/10/2026; cập nhật 04/10/2026. Source nền: main 65f8d77; module com.company.project.module.familytree. Backend đã triển khai; trạng thái và giới hạn được ghi trong kế hoạch và báo cáo test. Genealogy responses có Cache-Control: no-store.

Review package/mapper 04/10 giữ HTTP status/errorCode và JSON graph/kinship, gồm parent/partnership và các trường ngày. Lỗi nghiệp vụ dùng GenealogyException/handler trong package exception, log chỉ metadata; HTTP DTO tách khỏi model snapshot nội bộ.

## Phạm vi và quyền

- Backend/API trước theo xác nhận của người dùng. Không có module quản lý chi, branchId/chiId hoặc chức danh trưởng chi/trưởng họ.
- Caller từ JWT principal; persisted clan.owner_id là nguồn quyền ghi. ACTIVE clan membership được đọc MEMBERS_ONLY; RESTRICTED chỉ owner. Null-owner và người ngoài không được đọc cây.
- Scope cây → hồ sơ → cạnh → trường/alias/nguồn. Không dùng dữ kiện bị ẩn để suy ra kết quả cho caller.
- User là tài khoản; member là người trong gia phả. userId không được gán qua CRUD chung; nhận hồ sơ phải qua đề nghị/xác nhận riêng.

## Đầu vào và đầu ra

| Endpoint | Contract |
|---|---|
| POST/GET/DELETE /api/v1/family-trees và /family-members | Giữ route cũ, bổ sung quyền; DELETE có tham chiếu trả 409 |
| PATCH /api/v1/family-members/{id} | Allowlist, expectedVersion, validate atomic; null khác không gửi |
| POST/GET/PATCH /api/v1/family-trees/{treeId}/relationships | Parent hướng parent→child; hôn phối canonical pair và từng episode; assertion độc lập có nguồn |
| GET /api/v1/family-trees/{treeId}/members/search | q, page/size, filter được hỗ trợ; rank trước paging; count chỉ dữ liệu được xem |
| GET /api/v1/family-trees/{treeId}/members/suggestions | Cùng ACL/ranking, giới hạn số kết quả, không kết luận danh tính |
| GET /api/v1/family-trees/{treeId}/graph | focusMemberId, độ sâu/phạm vi/giới hạn; nodes/edges, completeness, version |
| GET /api/v1/family-trees/{treeId}/kinship | fromMemberId/toMemberId, mode BLOOD/FAMILY, asOf tùy chọn; nhãn hai chiều, cấu trúc, đường giải thích, alternatives |

Mã status kết quả kinship: RESOLVED, AMBIGUOUS, UNDETERMINED, SEARCH_LIMIT_REACHED. SAME_PERSON là loại quan hệ. Không tìm thấy tuyến không có nghĩa chắc chắn không họ hàng. Không trả kết luận điều kiện kết hôn.

400 đầu vào sai/field không hỗ trợ; 401 không có principal hợp lệ; 403 ghi trái quyền vào phạm vi đã biết; 404 không có/không được xem; 409 version/constraint/in-use; 429 quá giới hạn; 503 storage chưa cấu hình hoặc xử lý file chưa thành công. Lỗi không tiết lộ tên/ngày/nguồn riêng tư. Vi phạm DB được nhận diện theo named constraint; lỗi DB không nhận diện trả 500 và log chỉ loại lỗi/SQLState, không raw SQL/stack có dữ liệu hồ sơ.

Giữ ApiResponse/PageResponse hiện có; ngày sinh/mất LocalDate cũ chỉ có giá trị khi biết ngày dương chính xác. Ngày mở rộng lưu lịch, độ chính xác, thành phần biết được, khoảng/qualifier và văn bản nguồn. Không tự điền 01/01 hoặc coi thiếu ngày mất là còn sống.

## Bất biến và thời gian

- Parent→child không self-edge hoặc chu trình trong phả hệ accepted; hôn phối không tham gia kiểm tra DAG.
- Cardinality theo vai trò/loại dữ kiện, không giới hạn tổng mọi cha mẹ bằng hai. Nguồn tranh chấp không tự được accepted.
- Sibling và grandparent suy ra không lưu cạnh nguồn trùng; assertion tài liệu khi thiếu parent giữ riêng và không tạo tổ tiên giả.
- Mỗi mutation cấu trúc khóa cây trước check→write; version bảo vệ màn hình cũ; role và userId không mở quyền.
- asOf xét ba trạng thái chắc chắn có/chắc chắn không/có thể có. createdAt không thay ngày quan hệ bắt đầu.
- Xưng hô dựa cấu trúc và thứ tự có nguồn; chú/cậu trẻ hơn cháu vẫn vai trên. Thiếu thông tin dùng mô tả trung tính.

## Fixture và kết quả chuẩn

1. Gia đình cơ bản: cha/mẹ → hai con; đủ hai cha mẹ chung mới kết luận sibling đầy đủ.
2. Chung cha, mẹ của một con chưa biết: chỉ kết luận chung cha, không đoán ruột hoặc cùng cha khác mẹ.
3. Tái hôn: con riêng nối đúng parent; phối ngẫu mới không tự thành parent sinh học.
4. Con nuôi đồng thời là cháu huyết thống: BLOOD/FAMILY có cơ sở khác nhau; giữ cả hai quan hệ.
5. Chú/cậu ít tuổi hơn cháu: nhãn dựa tuyến và thứ bậc cha mẹ, không dựa tuổi A/B.
6. Chung ông và bà: gộp một quan hệ họ; nhiều tuyến độc lập vẫn có alternatives.
7. Hai clan và một hồ sơ/alias/cạnh riêng tư: search/count/path không lộ dữ kiện không được xem.
8. A→B và B→A đồng thời: trạng thái cuối không được có cycle; test trên DB thật.

Inventory DB thật là bước dry-run riêng trước áp dụng schema. Không coi dữ liệu mẫu hoặc H2 in-memory là bằng chứng dữ liệu PostgreSQL của người dùng đã được chuyển đổi.

Privacy process cũng chuyển REQUIRES_MANUAL_REVIEW nếu còn reference legacy sang cây khác hoặc object key không đúng prefix server của evidence đó; không xóa object đoán từ key. URI nguồn evidence phải HTTP(S) tuyệt đối, có host và không user-info, không tự fetch URL. Scheme kiểm tra không phân biệt hoa/thường; URI tương đối trả 400.

## Kinship hiện thực (G07–G08)

GET kinship nhận fromMemberId/toMemberId bắt buộc, mode=BLOOD mặc định hoặc FAMILY, asOf=yyyy-MM-dd tùy chọn (mặc định hôm nay tại Việt Nam), maxDepth=20 (1–40), maxPaths=5 (1–20), includeArchived=false. BLOOD tìm tổ tiên trong DAG, giữ nhiều tuyến; không lấy tuyến thông gia ngắn nhất để quyết định huyết thống. FAMILY giữ cả cơ sở sinh học và nuôi/pháp lý, từng episode phối ngẫu, giám hộ/chăm sóc và thông gia. Không tự suy cha/mẹ từ phối ngẫu.

GET cũng nhận `kinshipVocabulary=NORTHERN|CENTRAL|SOUTHERN` và `kinshipJuniorAddress=CHAU|CON` tùy chọn. Mỗi trường không truyền lấy mặc định từ cây; trường có truyền chỉ áp dụng trong request, không ghi settings/đổi graphVersion. Response và ruleSetVersion phản ánh cấu hình thực tế đã dùng. Chỉ đổi danh xưng, giữ cấu trúc/type/basis/path/thời gian/quyền. Giá trị rỗng/không hợp lệ hoặc parameter không hỗ trợ trả 400. `kinshipPolicy` vẫn theo cây: DESCRIPTIVE giữ mô tả; danh xưng `kinshipTermOverrides` của gia đình vẫn ưu tiên hơn preset vùng đã chọn.

```http
GET /api/v1/family-trees/900001/kinship?fromMemberId=901019&toMemberId=901014&mode=BLOOD&kinshipVocabulary=SOUTHERN&kinshipJuniorAddress=CON
```

fromCallsTo là FROM gọi TO; toCallsFrom ngược lại. fromToDescription/toFromDescription giữ mô tả quan hệ riêng với danh xưng, vì cách gọi “con” của cô/cậu không biến cháu thành con trực hệ. kinshipVocabulary/kinshipJuniorAddress và ruleSetVersion trả cấu hình đã dùng; graphVersion phân biệt lần cập nhật overrides. Paths chứa member/edge ID thực được phép xem; pathNodes chỉ trả dữ kiện tối thiểu cho giải thích. temporalState trên từng quan hệ/path phân biệt DEFINITELY_ACTIVE, POSSIBLY_ACTIVE, INACTIVE, HISTORICAL, NOT_APPLICABLE. Ngày không biết giữ bất định; createdAt không dùng thay ngày hiệu lực. Quan hệ sinh học là NOT_APPLICABLE, không mất khi người chết. Truy vấn FAMILY mặc định có thể hiển thị quan hệ lịch sử có nhãn; asOf cụ thể loại cạnh chắc chắn chưa/không còn hiệu lực. Không tìm ra quan hệ trả UNDETERMINED; budget chạm giới hạn trả SEARCH_LIMIT_REACHED. Nguồn assertion mâu thuẫn hoặc quan hệ chỉ có thời điểm khả dĩ trả AMBIGUOUS.

ADOPTIVE/LEGAL PARENT_CHILD và SPOUSE/PARTNER hỗ trợ episode (mặc định UUID); accepted cùng cặp/episode bị trùng trả 409. BIOLOGICAL không có episode. Owner nhận warnings PARTNERSHIP_PERIODS_MAY_OVERLAP khi khoảng hôn phối có thể chồng lấn; cảnh báo không tự cấm hay chứng nhận tình trạng pháp lý.

## Xưng hô và thứ tự (G09)

PATCH /api/v1/family-trees/{id}/settings nhận expectedVersion cùng một hoặc nhiều settings, owner-only. kinshipPolicy giữ DESCRIPTIVE mặc định; PARENT_ORDER chọn anh/em họ theo thứ tự nhánh cha mẹ trong tuyến tổ tiên, AGE_ORDER chọn anh/em họ theo khoảng ngày sinh không chồng lấn. Với cô/chú/cậu/dì/bác, thứ bậc luôn so người đó với cha/mẹ trong tuyến, không so với tuổi cháu.

kinshipVocabulary=NORTHERN|CENTRAL|SOUTHERN là bộ từ khởi đầu do gia đình chọn (mặc định NORTHERN), không suy vùng từ nơi sinh/địa chỉ và không đại diện mọi phong tục trong vùng. kinshipJuniorAddress=CHAU|CON mặc định CHAU, chỉ áp dụng chiều cháu của cô/chú/cậu/dì/bác và phối ngẫu trong các tuyến được hỗ trợ. DESCRIPTIVE bỏ qua bộ từ/overrides/CON và giữ mô tả. kinshipTermOverrides thay toàn bộ map khi gửi; bỏ trường giữ nguyên, {} xóa tùy chỉnh. Ba trường mới không nhận null. Map tối đa 16 key KinshipTerm, nhãn 1–40 ký tự, không trắng, không ký tự điều khiển hoặc <>; JSON boolean/enum/key sai trả 400, không ghi một phần.

Hai policy có danh xưng dùng preset hoặc overrides cho tám vai cha/mẹ × anh/chị/em trai/em gái và tám vai phối ngẫu tương ứng. Khi thiếu thứ bậc, chỉ dùng danh xưng nếu cả hai khả năng lớn/nhỏ cho cùng một nhãn; vẫn báo PARENT_SIBLING_ORDER_UNAVAILABLE. Mâu thuẫn hoặc proof bị rút gọn giữ mô tả. FAMILY nhận diện thím/mợ/dượng/bác/chú qua đúng cạnh SPOUSE trong tuyến cha mẹ → anh/chị/em → phối ngẫu, giữ cơ sở nuôi/pháp lý và thời gian; PARTNER giữ mô tả. Preset CENTRAL giữ mô tả cho phối ngẫu của cô/dì vì biến thể Huế/Quảng Nam khác nhau; gia đình có thể override. Giới tính chưa rõ/cặp không phù hợp cách gọi giới tính của preset giữ mô tả; override là lựa chọn riêng của gia đình khi vai anh/chị/em đã rõ. Danh xưng không đổi type/basis hoặc proof.

Bảng preset, 16 key và ví dụ PATCH tại [triển khai xưng hô vùng miền](kinship-vocabulary-implementation-2026-10-04.md).

POST /family-trees/{treeId}/sibling-orders: parentId/olderMemberId/youngerMemberId/sourceNote/visibility, owner-only; cả hai phải có cạnh parent accepted với cùng parent. Thứ tự bắc cầu chỉ trong nhóm đó. GET phân trang 0/20 (size≤100), nguồn text chỉ owner; DELETE /{id}?expectedVersion=... owner-only. Không có birthOrder toàn cây. Ngày cùng năm/chồng lấn/âm không quy đổi không đủ chứng minh thứ tự. Nguồn trái ngày hoặc hai parent-group trái thứ tự giữ mô tả + ORDER_CONFLICT; proof bị rút gọn giữ ORDER_PROOFS_TRUNCATED, không đoán từ tuyến được hiển thị.

## Search theo graph (G10)

Search thêm referenceMemberId + một trong direction=ANCESTORS|DESCENDANTS hoặc relationType (type của kết quả kinship với FROM là reference, TO là ứng viên); rootMemberId + generationFrom/To (0 là gốc), mode=BLOOD|FAMILY, asOf và maxDepth=20 (1–40). Các filter có thể kết hợp; reference/root phải được phép xem cùng cây. generationDistances giữ nhiều khoảng cách, không coi generationLevel nhập tay là chứng cứ. ACL/filter chạy trước rank/page/count. completeness=SCOPE_COMPLETE mới có totalElements/totalPages/last chính xác; LIMIT_REACHED chỉ có scopedTotalElements của phần đã duyệt, cần thu hẹp filter. Lọc relationType giới hạn 1000 ứng viên/snapshot, traversal giới hạn 40k state, không giả vờ toàn bộ khi bị cắt. Search không có graph filter vẫn chạy trực tiếp SQL trên toàn tập được phép xem.

## Account link (G11)

POST /family-trees/{treeId}/account-links nhận memberId/targetUserId, owner-only. Target phải ACTIVE và xem được profile trong clan; không được gắn tài khoản từ CRUD chung. GET collection (page/size) và /{id}: owner hoặc target, kiểm tra lại quyền profile. POST /{id}/confirm nhận expectedVersion: chính target đang đăng nhập xác nhận, không owner xác nhận thay; named unique bảo đảm một confirmed user/tree và một confirmed link/member. POST /{id}/revoke nhận expectedVersion: owner hoặc target; target vẫn được thu hồi consent dù membership đã bị gỡ. Lưu actor/time/status, không chuyển consent legacy/đại diện trẻ em thành hồ sơ bản thân. Không tự gửi mail/SMS hay cấp quyền sửa; userId legacy không xuất ở member DTO.

## Evidence và private file (G12)

POST /family-trees/{treeId}/evidence: memberId/title/description/sourceType/sourceUrl/visibility (mặc định RESTRICTED)/relationshipIds (≤30). PUT /{id} thay metadata/attachments, expectedVersion bắt buộc, không đổi memberId; GET collection/memberId và /{id} kiểm tra ACL. FileUrl/objectKey do client nhập bị từ chối; legacy fileUrl không trả. URL nguồn chỉ HTTP(S) không credentials, backend không fetch. Attach nguồn không tự đổi cạnh thành ACCEPTED.

POST /{id}/upload-url (owner): expectedVersion/contentType/fileSize≤25MB, PDF/JPEG/PNG/WebP. Trả PUT URL 5 phút và evidenceVersion; chưa VERIFIED chưa tải được. POST /{id}/verify-file (owner): expectedVersion, HEAD kiểm size/type, copy có điều kiện ETag sang key riêng không có PUT URL, rồi ghi VERIFIED. GET /{id}/download-url: kiểm quyền hiện tại, signed GET attachment 60 giây. URL đã cấp có thể còn dùng tới hết hạn sau khi thu hồi quyền; không thể coi URL ký là cơ chế thu hồi tức thì.

STORAGE_PRIVATE_BUCKET phải khác bucket công khai; chỉ set STORAGE_PRIVATE_BUCKET_CONFIRMED=true sau kiểm anonymous GET thật và tắt public/CDN access. Thiếu cấu hình trả 503. Test mock/local signing không chứng minh bucket thật riêng tư hay quét được nội dung; MIME/HEAD là kiểm metadata, không antivirus. Cấu hình lifecycle cho object upload tạm/orphan trong vận hành.

## Proposal và audit (G13)

POST /family-trees/{treeId}/proposals: action=PATCH_MEMBER|CREATE_RELATIONSHIP|PATCH_RELATIONSHIP, targetId (chỉ PATCH), title/description/payload. Member ACTIVE gửi, endpoints phải được xem; PATCH payload có expectedVersion, cùng allowlist API sửa. Người gửi không được đặt relationship status. Lưu PENDING, chưa ảnh hưởng suy quan hệ. GET collection phân trang không payload; GET /{id} có payload, owner/proposer và quyền endpoints hiện tại.

POST /proposals/{id}/review owner-only: expectedVersion, decision=APPROVED|REJECTED|REQUEST_CHANGES, comment bắt buộc. APPROVED revalidate trong transaction rồi apply qua service chung; stale/cycle rollback cả apply/review/status. REJECTED không apply; REQUEST_CHANGES chuyển DRAFT, gửi đề xuất sửa mới. Một review final/proposal và tree lock tránh double apply. Legacy JSON chưa có action không chạy như lệnh. GET /history owner-only là actor/action/entity/version, không bản sao PII; tree có audit là dữ liệu tham chiếu, DELETE trả 409.

## Archive/merge (G14)

POST /family-trees/{treeId}/members/{id}/archive hoặc /restore nhận expectedVersion, owner-only. Archive giữ references, mặc định không vào search/graph/path; restore recheck dates, không restore ID đã merged. GET /merge-preview nhận sourceMemberId/targetMemberId/preferSourceFields (comma separated, tùy chọn): source/target/projectedTarget, tree/member versions, referenceCounts/conflicts/warnings, consentRevocationRequired. Phải cùng cây và active profile, không auto merge theo tên/DOB.

POST /merge: source/target IDs, expectedTreeVersion/expectedSourceVersion/expectedTargetVersion, preferSourceFields (mặc định giữ target), revokeSourceConsent (bắt buộc true khi source có link confirmed). Owner-only, recheck toàn bộ dưới lock. Không tạo self/cycle/cha mẹ mâu thuẫn/order cycle; accepted canonical duplicate giữ một accepted + statement DISPUTED, không xóa nguồn cạnh. Aliases và danh tính tên cũ giữ riêng, evidence/event/media chuyển refs; visibility chặt nhất. Pending proposal của source CANCELLED; consent source REVOKED có actor/time, target phải xác nhận mới nếu cần. DuplicateSuggestion giữ source ID lịch sử, không chạy như lệnh merge.

Response mergeRecordId/source/target versions/graphVersion, recoveryMode=MANUAL_RECOVERY_FROM_RESTRICTED_SNAPSHOT. GET /merge-records/{id} chỉ owner: before snapshot cho khôi phục thủ công dưới DBA/reviewer, cần đối chiếu version hiện tại và backup; không có undo tự động, không tự khôi phục consent. Giới hạn merge 20k cạnh/10k order, vượt trả MERGE_LIMIT_REACHED. Không reset hay xóa cây để khôi phục. Snapshot có PII phải purge khi xử lý erasure. API gia phả trả Cache-Control: no-store.

## Nguồn tên, giỗ và cảnh báo dữ kiện

Aliases có COURTESY (tên tự), PEN_NAME (hiệu/bút danh), sourceNote≤2000 chỉ owner đọc. deathAnniversary là GenealogyDate DAY/EXACT có day/month, calendar, leapMonth ba trạng thái, rawText và không có year; độc lập deathDate. Không dùng ngày giỗ để điền năm mất. Settings có anniversaryLeapPolicy=UNSPECIFIED|LEAP_ONLY|REGULAR_MONTH|BOTH và anniversaryDay30Policy=UNSPECIFIED|EXACT_ONLY|LAST_DAY. Policy được lưu nhưng anniversarySchedulingStatus luôn NOT_SCHEDULED: chưa tự chọn ngày giỗ năm tới/chuyển âm–dương vì chưa có converter lịch Việt được kiểm chứng. Không âm thầm dời ngày 30/tháng nhuận.

Warning UNUSUAL_BIOLOGICAL_PARENT_AGE_REVIEW_SOURCE chỉ owner khi mọi tuổi khả dĩ nằm ngoài khoảng tham chiếu 12–70; đây là nhắc rà nguồn, không luật hay kết luận sinh học. Parent sinh đúng/sau ngày sinh child chắc chắn vẫn bị chặn accepted, adoptive/legal không áp ngưỡng này.

## Search hiện thực (G05)

`GET /family-trees/{treeId}/members/search`: q (tối đa 255 ký tự/8 token), page=0, size=20 (1–100), gender, lifeStatus, hometown, birthYearFrom/To, includeArchived=false (true chỉ owner). Mọi filter khác trả 400; graph filters bổ sung tại G10. Năm lọc là năm ghi trong nguồn, không tự quy đổi năm âm. Ranking chạy SQL trên toàn tập đã lọc quyền; tie-break id. EXACT giữ dấu sau NFC + lowercase, NORMALIZED bỏ dấu/đ, ALIAS qua alias được xem, TOKENS cùng một tên hoặc alias. Không fuzzy, không suy danh tính từ kết quả. Suggestions chỉ nhận q/limit (1–20). Summary không biography/userId/nguồn hoặc alias ẩn. Values search của dữ liệu legacy phải rebuild trong upgrade G17.

## Graph hiện thực (G06)

GET /family-trees/{treeId}/graph: focusMemberId tùy chọn, direction=FAMILY|ANCESTORS|DESCENDANTS, depth=3 (0–20), maxNodes=500 (1–1000), maxEdges=1000 (1–4000), includeArchived=false (giữ tham số tương thích; true chỉ owner). Người lưu trữ trong quyền luôn được trả dạng nút nối đã che dữ kiện, kể cả khi false; true không mở dữ kiện riêng trên graph. Xem [hợp đồng lưu trữ trên cây](archived-tree-connectors-fe-api.md). Depth là phạm vi cạnh nguồn được tải. Snapshot không chứa account/biography/source text; parent date bounds là biên khả dĩ, không phải ngày sinh được làm đầy. hasMore báo có thể mở rộng phạm vi, LIMIT_REACHED báo bị cắt bởi giới hạn thực thi. Snapshot nguồn hiện giới hạn 10.000 node, 40.000 edge và 10.000 order/cây; required ID được kiểm tra riêng trong ACL. Giá trị này cần đo tại G16; không báo toàn bộ khi bị cắt.
