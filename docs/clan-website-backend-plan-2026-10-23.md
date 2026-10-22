# Kế hoạch hoàn thiện backend Clan Website

Ngày: 2026-10-23. Phạm vi người dùng đã chọn: **hoàn thiện backend Clan Website**.

Trạng thái: **kế hoạch đề xuất; chưa triển khai hoặc chạy kiểm thử trong phiên lập kế hoạch**.
Đối chiếu source tại commit `17070df`, nhánh `codex/subscription-backend-20261021`.
Các kết quả test trong tài liệu cũ là bằng chứng lịch sử, không phải kết quả của commit này.

## 1. Kết quả cần đạt

Hoàn thiện luồng chủ clan quản lý website/bài viết, thành viên đọc nội dung đã xuất bản và khách đọc bằng mã được cấp; bàn giao API ổn định để frontend tích hợp.

Đề xuất chia thành hai mốc có thể nghiệm thu riêng:

- **Mốc A — nội bộ PRIVATE:** quản lý website và bài viết, owner/member đọc đúng quyền; có thể bàn giao trước khi mở chia sẻ khách.
- **Mốc B — chia sẻ PROTECTED:** mã truy cập, token khách, thu hồi, giới hạn truy cập và chính sách vận hành được thực thi trên môi trường đích.

`PUBLIC` đã có nhánh xử lý trong code nhưng đề xuất mở sau mốc B, khi phạm vi nội dung công khai được xác định. Đây là thứ tự triển khai đề xuất, không xóa enum hoặc API hiện có.

## 2. Hiện trạng đã đối chiếu source

| Thành phần | Đã có | Phần còn phải hoàn thiện |
|---|---|---|
| Website — 6 API | Tạo, xem quản lý, sửa, publish/unpublish, đọc nội dung; một website/clan | Xác nhận contract hiện hành và nghiệm thu trên revision triển khai |
| Post — 9 API | CRUD quản lý, publish/hide, danh sách/chi tiết nội dung; DRAFT/PUBLISHED/HIDDEN/DELETED | Xác nhận lifecycle, lỗi version, DTO và phân trang trong tài liệu bàn giao |
| Access code — 3 API | Tạo, danh sách, revoke; mã mới lưu digest, secret trả một lần | Chính sách sử dụng thực tế; tạo mã hiện bị policy mặc định chặn |
| Guest — 4 API | Website, danh sách bài, chi tiết bài, đổi mã lấy token | Chính sách chia sẻ cho môi trường đích; request hợp lệ hiện gặp 503 tại gate |
| Quyền và dữ liệu | Quản lý theo current `clan.owner_id`; owner/member ACTIVE đọc nội dung hợp lệ; version/audit/epoch | Giữ nguyên các kiểm tra khi bổ sung chính sách, kiểm lại quyền và trạng thái hiện tại trên đường đọc |
| Chống lạm dụng | Limiter DB dùng chung, 129 dòng cố định, HMAC peer; 500/global và 30/shard mỗi 60 giây | Ngưỡng vận hành, khóa độc lập, proxy/transport, rotation/recovery và theo dõi lỗi |
| Schema/test | Migration Website/Post/Sharing, integration/native race/HTTP/restore/load harness đã có | Chọn đúng schema của toàn ứng dụng và chạy các gate phù hợp thay đổi cuối |

Nguồn chính: [WebsiteController](../src/main/java/com/company/project/module/website/controller/WebsiteController.java), [PostController](../src/main/java/com/company/project/module/website/controller/PostController.java), [AccessCodeController](../src/main/java/com/company/project/module/website/controller/AccessCodeController.java), [GuestWebsiteController](../src/main/java/com/company/project/module/website/controller/GuestWebsiteController.java).

`UnapprovedWebsiteSharingPolicy` là implementation được đăng ký bằng `@Component`; `requireApproved()` luôn từ chối. `LocalProtectedSharingPolicy` đã có logic cụ thể cho phạm vi local được review nhưng không tự đăng ký thành bean production. Không thể hoàn thành mốc B chỉ bằng việc bỏ exception 503 hoặc bật lại policy test.

**Lưu ý schema:** phần Website nằm ở legacy V5–V7 / fresh V2–V4. Toàn source hiện tại đã có legacy V12 / fresh V9; `application-postgres-fresh-upgrade.yml` đang đặt `target: "9"`. Các số target 4/7 trong tài liệu lịch sử không đủ làm hướng dẫn chạy toàn ứng dụng hiện tại. Cần đối chiếu lại revision và guard lúc thực hiện; không sửa SQL đã apply.

## 3. Phạm vi MVP và hành vi giữ lại

- Owner hiện tại quản lý website, bài viết và mã; không suy quyền quản lý từ `CLAN_ADMINISTRATOR` hoặc `CLAN_MANAGER`.
- Member ACTIVE đọc website/bài đã xuất bản hợp lệ; trang quản lý vẫn chỉ dành cho owner.
- Website dùng theme `DEFAULT`; nội dung dạng text. Không thêm trình dựng trang hoặc HTML tùy ý.
- Website đang published phải unpublish trước khi sửa. Bài đang PUBLISHED phải hide trước khi sửa/xóa; sửa bài HIDDEN đưa về DRAFT.
- Đổi visibility khi website chưa published làm ẩn các bài PUBLISHED và tăng audience/access epoch. Unpublish vô hiệu grant cũ qua access epoch.
- Mã chỉ hiển thị một lần; đổi mã thành token gửi bằng `X-Website-Access-Token`. Token không phải JWT và không cấp quyền tới API clan/gia phả.
- Giữ soft-delete và slug đã giữ chỗ; hide/delete/expiry không đồng nghĩa xóa vật lý dữ liệu.
- Giữ schema và 22 API hiện tại làm điểm xuất phát; chỉ thêm endpoint/schema khi một yêu cầu cụ thể không thể đáp ứng bằng phần đã có.

Chưa đưa vào MVP: media/ảnh đại diện bài viết, custom domain, theme builder, bình luận, tìm kiếm nâng cao, lịch xuất bản, quyền biên tập theo role, liên kết gói subscription hoặc xuất bản dữ liệu gia phả/Event/Donation. Các phần này cần yêu cầu nghiệp vụ riêng.

## 4. Các bước thực hiện

### CW-BE-01 — Chốt contract và nghiệm thu bản PRIVATE

**Việc làm**

1. Đối chiếu 22 mapping, DTO, mã lỗi và lifecycle với `docs/frontend/12-website.md`; phân biệt hành vi source đã rõ với câu hỏi sản phẩm thực sự còn mở.
2. Xác nhận luồng tạo website → tạo bài → publish → member đọc → hide/sửa/publish lại → unpublish; kiểm tra version conflict và trường hợp khác clan.
3. Sửa sai lệch đã tái hiện giữa contract và implementation, nếu có; không coi mọi mục `[CẦN XÁC NHẬN]` là yêu cầu viết thêm API.
4. Cập nhật hướng dẫn schema/profile theo toàn revision hiện tại.

**Đầu ra:** contract PRIVATE xác định rõ, danh sách lỗi có bằng chứng hoặc ghi rõ không phát hiện, kết quả regression của revision đã kiểm tra.

**Hoàn thành khi:** owner thực hiện được lifecycle; member/outsider không quản lý được; draft/hidden/deleted không lọt vào nội dung đọc hoặc `totalElements`; bản mặc định vẫn đóng guest sharing. Đây là điểm bàn giao **mốc A**.

### CW-BE-02 — Hoàn thiện chính sách chia sẻ PROTECTED

**Phụ thuộc:** CW-BE-01 và các quyết định cần thiết về nội dung được chia sẻ, TTL/số lượt, quản lý khóa, trách nhiệm thu hồi và môi trường đích. Dùng hồ sơ OPS hiện có, không tạo lại bộ policy/checklist.

**Việc làm**

1. Bổ sung implementation `WebsiteSharingPolicy` phù hợp môi trường đích; giữ default đóng khi thiếu điều kiện. Không sửa `LocalProtectedSharingPolicy` thành policy toàn hệ thống bằng cách bỏ các guard local.
2. Thực thi audience/scope được phép ở cả publication, issuance/exchange và guest reads. Nếu MVP chỉ cho PROTECTED thì dữ liệu PUBLIC đã tồn tại cũng không được lọt qua site/detail/list/count.
3. Cấp HMAC key độc lập qua cơ chế secret của môi trường; kiểm startup, consistency giữa instance, thiếu/sai khóa và đóng chia sẻ khi có sự cố.
4. Giữ phát hành grant và tăng lượt dùng trong cùng transaction; không hoàn lại lượt dùng chỉ vì client mất response.
5. Giữ kiểm current owner, publication approval, version/epoch, code revoke và expiry ở mỗi lần đọc. Không dùng cache để bỏ qua thu hồi quyền.

**Đầu ra:** policy có thể cấu hình/đăng ký rõ ràng cho môi trường đã chọn, test bật/tắt/thiếu điều kiện và hướng dẫn thu hồi. Chính sách retention, backup và người phụ trách được dẫn từ hồ sơ OPS tương ứng.

**Hoàn thành khi:** PROTECTED đi trọn luồng cấp mã → đổi token → đọc; sai phạm vi/thu hồi/hết hạn bị từ chối; policy không mở nhầm PUBLIC hoặc API nội bộ; stop/revoke/unpublish còn dùng được khi sharing bị đóng và quyền/DB vẫn hợp lệ.

### CW-BE-03 — Hoàn thiện giới hạn request và vận hành

**Phụ thuộc:** cấu trúc proxy/TLS và ngưỡng vận hành đã chọn; có thể chuẩn bị song song theo tiến độ CW-BE-02.

**Việc làm**

1. Áp giới hạn body theo byte, header, timeout và connection tại ingress/container trước khi body lớn được đọc thành String. Tận dụng cấu hình hạ tầng hiện có; không coi kiểm chiều dài JSON là đủ.
2. Xác minh peer thực tế sau proxy; header Forwarded/X-Forwarded-* do client tự gửi không được điều khiển limiter shard.
3. Giữ limiter DB dùng chung và không fallback bộ nhớ khi DB/key lỗi. Chỉ đổi ngưỡng 500/30/60 khi có yêu cầu vận hành và test tương ứng.
4. Kiểm log ứng dụng/proxy/APM không ghi code, token, Authorization, digest hoặc toàn bộ nội dung bài; theo dõi lỗi 429/503, latency và contention bằng dữ liệu kỹ thuật tối thiểu.
5. Hoàn thiện cách đóng chia sẻ, restart/rotation, restore trong trạng thái đóng và áp lại revoke/unpublish sau backup. Phạm vi xóa vật lý theo retention cần công việc riêng nếu chính sách yêu cầu; không thêm purge job mặc định.

**Đầu ra:** cấu hình/hướng dẫn vận hành cụ thể cho môi trường đích và kiểm thử các kiểm soát mới. Local loopback test chỉ là bằng chứng local, không thay nghiệm thu proxy thật.

### CW-BE-04 — Nghiệm thu backend trên PostgreSQL

**Phụ thuộc:** source/config cuối của CW-BE-02 và CW-BE-03.

| Nhóm | Ca bắt buộc |
|---|---|
| Quyền | Owner, member ACTIVE, membership bị thu hồi, user inactive, outsider, khác clan, role admin nhưng không phải owner |
| Lifecycle/version | Publish/hide/update/delete, stale version, đổi visibility/unpublish; không lộ trạng thái bị ẩn qua list/detail/count |
| Sharing | Mã/token chỉ trả một lần; đúng website; expiry; maxUses; revoke; token cũ sau đổi epoch; Authorization sai không fallback guest |
| Đồng thời | Hai exchange tranh lượt cuối chỉ một thành công; publish/update/revoke cạnh tranh; rollback không để grant hoặc audit/lượt dùng sai |
| Chính sách mới | Default đóng; PROTECTED thành công; PUBLIC bị chặn cả dữ liệu cũ nếu ngoài scope; mất key/DB/điều kiện trả lỗi đóng |
| Hạ tầng | Body/header quá lớn, slow request, giả forwarding header, limiter qua hai instance, restart/rotation và lỗi DB theo phạm vi đã chốt |
| Schema/restore | Cả legacy và fresh lineage của revision; constraint/checksum, Hibernate validate, dữ liệu website/post/code/grant sau restore; không tự mở lại nội dung đã thu hồi |

Tái sử dụng `WebsiteIntegrationTest`, `PostIntegrationTest`, `WebsiteSharingIntegrationTest`, các lớp `*Postgres*` và harness HTTP/restore/load hiện có. Thêm test cho hành vi mới hoặc lỗi thực sự, không tạo lại toàn bộ suite đã có.

Sau mỗi phần thay đổi code, chạy `mvn clean install` và báo số test thực tế theo quy ước repo. Lượt H2 nhanh hiện dùng:

```text
mvn clean install -Duser.timezone=UTC -Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true -DexcludedGroups=postgres-concurrency
```

Lượt này loại nhóm native, không chứng minh concurrency PostgreSQL. Gate PostgreSQL 16 chạy trên DB test mới do runner sở hữu, với native tests được bật và profile đúng lineage. Không trỏ runner tới DB đang dùng. Báo riêng số pass/fail/error/skip, các nhóm bị loại và giới hạn thử nghiệm; không ấn định trước tổng test bằng số lịch sử.

**Hoàn thành khi:** những hành vi đã thay đổi có test phù hợp, full regression bắt buộc xanh, bằng chứng PostgreSQL/HTTP và kiểm soát môi trường đích đủ cho mốc B. Tải thử chỉ chứng minh mức đã đo; không tự chuyển thành cam kết công suất.

### CW-BE-05 — Bàn giao API và chuẩn bị release

1. Cập nhật `docs/frontend/12-website.md` và phần Website trong `99-open-questions.md`: request/response, 409 version conflict, 429/503, flow hide-edit-publish, token và xử lý mất response.
2. Cung cấp ví dụ request hoặc collection có biến môi trường, không có secret thật. Frontend nhận rõ tính năng PRIVATE đã sẵn sàng và điều kiện dùng PROTECTED.
3. Lập release checklist từ OPS hiện có: code revision, cấu hình policy, schema lineage, test evidence, rollback ứng dụng và restore DB.
4. Khi có thay đổi code, cập nhật `memory.md` bằng đúng kết quả đã chạy. Commit/push, migration vào DB đang dùng và mở sharing thật thực hiện theo yêu cầu riêng.

**Đầu ra:** bộ API đủ tích hợp, báo cáo kiểm thử và gói cấu hình có thể review. Backend hoàn thiện trên staging không tự đồng nghĩa đã deploy production.

## 5. Thứ tự ưu tiên và ước lượng

| Thứ tự | Công việc | Ước lượng công sức một backend developer |
|---|---|---|
| 1 | CW-BE-01: contract + PRIVATE | 1–2 ngày |
| 2 | CW-BE-02: policy PROTECTED | 2–3 ngày |
| 3 | CW-BE-03: transport/vận hành | 2–3 ngày |
| 4 | CW-BE-04: native/HTTP/regression | 2–3 ngày |
| 5 | CW-BE-05: bàn giao | 0,5–1 ngày |

Tổng sơ bộ **7,5–12 ngày công**, không tính thời gian chờ quyết định nghiệp vụ, môi trường đích hoặc lỗi ngoài phạm vi phát hiện qua test. Các con số là ước lượng lập kế hoạch, không phải lịch cam kết. PRIVATE có thể bàn giao sau bước 1; chia sẻ khách cần hoàn thành các bước phụ thuộc.

Việc nên bắt đầu: **CW-BE-01**, đối chiếu contract và nghiệm thu PRIVATE trên revision hiện tại. Không cần chờ chính sách public để hoàn thành phần này.

## 6. Tài liệu và điểm sửa chính

- Domain hiện có: `module/website/{controller,dto,service,service/impl,repository,entity,enums,mapper,support}`. Input validator mới đặt trong `validator/`; invariant/version/lock giữ trong service. Không mở refactor cấu trúc toàn module chỉ để phục vụ kế hoạch.
- [Contract frontend Website](frontend/12-website.md).
- [Website/Post/Sharing contract](clan-web-01d-sharing-contract.md).
- [Operating policy S01–S12](clan-web-ops-01-operating-policy.md) và [release checklist D01–D08](clan-web-ops-01-acceptance-checklist.md): tái sử dụng, đối chiếu các mốc schema lịch sử với source mới.
- [Local protected policy](sharing-policy-01-local-protected.md), [enable verification](sharing-enable-01-verification.md), [recovery verification](sharing-recovery-01-verification.md): phân biệt implementation/test đã có với việc kích hoạt môi trường thật.
- [Schema lineage](db-baseline/README.md) và [cấu hình fresh hiện hành](../src/main/resources/application-postgres-fresh-upgrade.yml).

Phiên này chỉ tạo kế hoạch. Không thay source, config, schema hoặc trạng thái sharing; không chạy Maven, kết nối DB, commit/push.
