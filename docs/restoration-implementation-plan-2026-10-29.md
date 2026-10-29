# Kế hoạch triển khai module Restoration — 29/10/2026

Trạng thái: kế hoạch backend/API, chưa triển khai module Restoration. Các mục dưới đây là hành vi cần xây dựng và kiểm thử, không phải tính năng đã hoàn thành.

## 1. Phạm vi và quyết định

Đã thống nhất với người dùng:
- Phục hồi ảnh nằm trong module `restoration`.
- Nhà cung cấp dự kiến đầu tiên là Gemini; có thể thay bằng dịch vụ khác.
- Hạn mức dùng chung cho clan, cấp theo từng kỳ mua gói: 30/365 ngày có tổng lượt riêng; không cấp lại hàng tháng cho gói năm.
- Backend/API trước, kết nối cấu hình gói của Platform Admin.

Đề xuất MVP:
- Chủ clan ACTIVE, đã xác minh email được tạo và xem yêu cầu; chưa mở quyền dùng quỹ chung cho mọi thành viên.
- Một ảnh đầu vào → một ảnh đầu ra → một lượt khi kết quả hợp lệ đã lưu và được ghi nhận hoàn tất.
- Hai chế độ cố định: `RESTORE` và `RESTORE_AND_COLORIZE`; cùng giá 1 lượt. Prompt do backend quản lý, không nhận prompt tự do.
- Giữ ảnh gốc; kết quả là bản AI xử lý riêng, không tự gắn làm ảnh đại diện hoặc công bố.
- FREE = 0 lượt, không chuyển lượt dư sang kỳ sau. Đây là đề xuất kế thừa kế hoạch Subscription, không phải bảng giá thương mại.
- Upload ảnh riêng cho Restoration trong MVP. Import ảnh từ Event/gia phả là bước mở rộng có kiểm quyền nguồn riêng, không nhận mediaId/URL tùy ý.

Không đưa thêm hệ thống plugin, message broker hay bảng giá theo token vào MVP. Quota sản phẩm độc lập với chi phí thực tế Gemini tính cho hệ thống.

## 2. Hiện trạng code và phần cần nối

| Thành phần | Hiện trạng quan sát | Phần cần làm |
|---|---|---|
| `RestorationRequest` | Có originalMedia, restoredMedia, requester, status, note/resultNote, requestedAt | Bổ sung clan/kỳ/quota/idempotency/worker/provider và bảo toàn dữ liệu legacy |
| `RestorationStatus` | PENDING, PROCESSING, DONE, REJECTED | Thêm trạng thái lỗi, lưu kết quả, hủy và kết quả chưa rõ |
| Controller/service/repository Restoration | Chưa có | Xây vertical slice đầy đủ |
| Subscription | Có MAX_RETRO_RESTORATIONS, snapshot đơn và retroRequestsEnabled trong working tree | Nối admission/usage/quyết toán; có scalar quota chưa phải enforcement |
| MediaAsset | Không có clanId hoặc version; uploader không chứng minh quyền clan | Ticket upload do server cấp gắn clan/requester, trỏ đến ảnh đã seal |
| StorageService/PrivateMediaObjects | Đã có private upload, seal, download; key validator hiện chỉ nhận event-media | Thêm namespace Restoration có kiểm scope và bounded binary read/write; giữ nguyên kiểm tra Event |

Tham chiếu:
- [Entity hiện tại](../src/main/java/com/company/project/module/restoration/entity/RestorationRequest.java)
- [StorageService](../src/main/java/com/company/project/module/storage/service/StorageService.java)
- [PrivateMediaObjects](../src/main/java/com/company/project/module/storage/support/PrivateMediaObjects.java)
- [Kế hoạch Platform Admin, mục 4.3](platform-admin-subscription-plan-2026-10-28.md)

## 3. Kiến trúc nhỏ nhất đáp ứng yêu cầu

```text
RestorationController
  → RestorationService / impl
      → Subscription entitlement + policy
      → Repository: upload ticket, request, transition history
      → Private storage

RestorationWorker
  → claim/checkpoint trong DB
  → ImageRestorationProvider
      → GeminiRestorationProvider
  → lưu output private
  → settle quota + DONE + audit trong một transaction
```

- API điều phối, quota và worker thuộc `module/restoration`; không đặt HTTP Gemini trong Subscription.
- Slice: controller, dto/request, dto/response, service/impl, repository, entity, enums, mapper, validator, support.
- `ImageRestorationProvider` là port được yêu cầu để thay nhà cung cấp. DTO domain độc lập kiểu dữ liệu SDK Gemini.
- Port tối thiểu nhận ảnh đã kiểm tra + chế độ + cấu hình model/prompt đã snapshot; trả ảnh và metadata chuẩn hóa hoặc lỗi có phân loại.
- Adapter đầu tiên dùng REST qua HTTP client có sẵn nếu đáp ứng timeout/giới hạn phản hồi; tránh thêm SDK chỉ để gọi một endpoint.
- Không mặc định mọi provider hỗ trợ jobId, polling hay idempotency. Reference nội bộ chỉ phục vụ tương quan, không tự chứng minh upstream chống gọi trùng.
- Mỗi request lưu providerCode, model, promptVersion, adapterConfigRevision không chứa secret. Đổi cấu hình chỉ ảnh hưởng request mới; adapter cũ phải còn trong thời gian xử lý các request đang chờ.
- Không tự chuyển provider khi kết quả lần gọi trước chưa rõ. Nếu kết thúc thất bại đã xác nhận, người dùng tạo yêu cầu mới theo thao tác riêng.

## 4. Luồng ảnh đầu vào và lưu trữ

1. Owner yêu cầu ticket upload: backend kiểm clan/quyền, giới hạn pending upload và file metadata.
2. Trả presigned PUT vào private staging bucket/prefix; trình duyệt upload trực tiếp lên storage.
3. Finalize ticket: kiểm scope, expiry, metadata và conditional copy sang key nguồn đã seal để PUT URL cũ không thay được ảnh dùng phục hồi.
4. Đọc có giới hạn để kiểm magic bytes, decode, kích thước ảnh/pixel, checksum và hướng ảnh. Tạo bản đã chuẩn hóa/loại metadata nhạy cảm để gửi provider; bảo toàn ảnh gốc private.
5. Chỉ ticket VERIFIED được tạo request. Ticket expiry chỉ áp lúc nhận nguồn mới; ảnh đã được request tham chiếu không hết hiệu lực chỉ vì upload URL hết hạn.

Thông số kỹ thuật khởi đầu đề xuất:
- JPEG/PNG, một ảnh tĩnh; từ chối SVG/ảnh động/file không decode được. WebP bổ sung khi có decoder và test phù hợp.
- Input tối đa 10 MiB, 20 megapixel; kiểm cả bytes truyền và kích thước giải nén, không chỉ Content-Type.
- PUT URL 5 phút, GET URL 60 giây; kế thừa thời hạn đang có của kho private.
- Output có trần bytes/pixel riêng, ví dụ 20 MiB/20 megapixel; phải validate nội dung thực trước DONE.
- Ticket không tiêu quota phục hồi nhưng có giới hạn riêng để tránh upload vô hạn, ví dụ tối đa 3 ticket chưa finalize còn hạn mỗi user/clan.
- Không lưu base64 ảnh, signed URL hoặc response thô của provider vào audit/log.
- Kết quả lưu ở key ổn định theo request, có checksum và marker hoàn tất; retry lưu file không tạo ảnh mới.

Storage adapter cần thêm read/write nội bộ có giới hạn bằng SDK S3/R2, không tải URL do client đưa. Tách rõ namespace staging/source/result; không nới validator Event thành nhận mọi key. Ảnh Restoration không được đi qua uploader public.

## 5. Vòng đời request và quota

| Job status | Quota state | Ý nghĩa |
|---|---|---|
| PENDING | RESERVED | Đã nhận bền vững, chờ dispatch |
| PROCESSING | RESERVED | Đã đánh dấu dispatch, có thể đã gửi provider |
| SAVING | RESERVED | Đang lưu/xác minh output |
| DONE | CONSUMED | Output hợp lệ đã lưu, DB đã chốt kết quả |
| FAILED | RELEASED | Thất bại cuối cùng đã xác nhận, không còn output có thể hoàn tất |
| REJECTED | RELEASED | Provider từ chối xử lý, có phản hồi cuối cùng |
| CANCELLED | RELEASED | Hủy trước dispatch |
| UNKNOWN | RESERVED | Không xác định được kết quả lần gọi hoặc kết quả lưu |

Giữ enum legacy nhưng không suy diễn quota của row cũ. Không phải mọi tổ hợp status/quota đều hợp lệ; CHECK và transition guard phải bảo vệ bảng trên cho request mới.

### Admission

- Kiểm shape trước; trong transaction lấy khóa user → clan → ticket/request.
- Xác minh current owner, ACTIVE/email verified, ticket thuộc clan/requester và đã VERIFIED.
- Lookup idempotency trước công tắc nhận mới, quota và readiness; replay hợp lệ sau kiểm ACL vẫn trả job cũ kể cả đã hết kỳ hoặc đang tắt nhận mới.
- Unique `(clan_id, requester_id, idempotency_key)`; digest gồm ticket/source checksum + mode + contractVersion. Không đưa default model/prompt hiện tại vào digest khiến replay cũ xung đột khi deploy.
- Cùng key khác payload → 409. Request mới với key khác có thể tiêu thêm lượt cho cùng ảnh.
- Đọc kỳ đang hiệu lực tại một thời điểm Instant; lưu cố định periodId và limit snapshot. Không cho client chọn kỳ hoặc số lượt.
- `remaining = max(0, limit - consumed - reserved)`. Count từ DB dưới khóa clan; mọi writer đổi quota phải dùng cùng khóa.
- Nếu đủ quyền/lượt và cấu hình provider/storage sẵn sàng, ghi PENDING/RESERVED + audit trong cùng transaction; trả 202 sau commit.
- Readiness trong transaction chỉ kiểm cấu hình cục bộ, không gọi mạng.

### Kỳ mua gói

- Lấy limit từ `maxRetroRestorationsSnapshot` của đơn tạo kỳ, không đọc lại quota catalog hiện tại.
- Gói năm dùng tổng lượt cả năm; không nhân/chia quota theo tháng.
- Gia hạn sớm không mở quota của kỳ tương lai. Kỳ mới có quỹ mới khi startsAt tới.
- Job nhận trước khi hết kỳ được hoàn tất vào kỳ gốc; không trừ sang kỳ mới.
- Xóa/ẩn ảnh kết quả không hoàn lại lượt CONSUMED.
- Một job chỉ được CONSUMED hoặc RELEASED một lần; settle cùng audit và history phải rollback nguyên tử khi lỗi.

### Công tắc nhận mới

`retroRequestsEnabled=false` chỉ chặn admission mới. Job đã nhận vẫn có thể xử lý/settle và người dùng vẫn đọc kết quả nếu có quyền. Công tắc worker vận hành là cấu hình riêng để dừng dispatch; không xóa queue hoặc tự trả quota.

## 6. Worker, Gemini và phục hồi lỗi

Dùng PostgreSQL làm hàng việc bền vững, scheduler chỉ kích hoạt quét batch nhỏ. Không dùng executor RAM làm nguồn công việc duy nhất và không gọi Gemini trong DB transaction.

Worker chọn candidate ID không khóa lâu; sau đó khóa theo thứ tự user → clan → ticket/request, kiểm lại PENDING/quyền/nguồn và claim atomically. Hai worker cùng chọn một ID chỉ một worker được dispatch. Claim token/fencing token gắn mọi lần ghi kết quả; không tạo lock inversion request → clan.

- Trước dispatch: đọc nguồn có giới hạn, snapshot cấu hình, kiểm quyền lại và persist dispatch marker trước external call.
- Lỗi trước dispatch có bằng chứng chưa gửi provider: retry chuẩn bị tối đa 3 lần với backoff; hết giới hạn thì FAILED/RELEASED.
- Sau dispatch: HTTP timeout, connection reset, 5xx không đủ chắc chắn hoặc worker crash → UNKNOWN/RESERVED. Không retry submit chỉ vì lease hết.
- Phản hồi provider từ chối hoặc không có ảnh hợp lệ: phân loại lỗi chuẩn hóa theo response thực. Hoàn lượt khi xác nhận xử lý kết thúc, không coi mọi HTTP khác 200 là chắc chắn chưa tạo kết quả.
- Thành công: validate ảnh → lưu private object/manifest → transaction gắn output + DONE/CONSUMED.
- Crash sau lưu object, trước commit DB: reconciler kiểm manifest/checksum/request/token và finalize cùng output, không gọi Gemini lần hai.
- Nếu ảnh chỉ ở RAM rồi process mất trước khi lưu bền vững, không giả có thể tải lại: UNKNOWN nếu adapter không hỗ trợ lookup/result retrieval.
- UNKNOWN không tự trả slot hoặc tự mở lại sau một số phút. Trước rollout phải có quy trình đối chiếu theo khả năng provider và kết quả storage; MVP không cung cấp nút force-release không có chứng cứ.

Trần ban đầu đề xuất: mỗi clan 1 request đang xử lý, mỗi instance 2 provider calls đồng thời, HTTP connect timeout 10s và tổng deadline 120s. Chọn batch tương ứng, không queue executor vô hạn. Đây là giới hạn kỹ thuật đề xuất, không SLA; nhiều instance cần tổng concurrency/rate budget chung theo project Gemini trước khi mở rộng.

Gemini hỗ trợ chỉnh sửa ảnh bằng text + image; adapter sẽ dùng model có khả năng xuất ảnh, không dùng model chỉ hiểu ảnh. Chọn/pin model qua cấu hình khi triển khai, lưu trên request; không hardcode tên model trong schema hoặc tính quota theo tên model. Tài liệu chính thức: [Image generation/editing](https://ai.google.dev/gemini-api/docs/image-generation).

Endpoint và cấu trúc request/response phải đối chiếu [generateContent API](https://ai.google.dev/api/generate-content). Thiết kế hiện không giả định có upstream idempotency hoặc status lookup cho synchronous generateContent; xác minh contract trước khi cho retry.

Prompt phiên bản đầu yêu cầu sửa nhiễu/vết xước, giữ bố cục và đặc điểm gương mặt, tô màu chỉ khi chọn chế độ. Kết quả AI có thể thay đổi chi tiết; response gắn nhãn AI-assisted để người dùng so sánh ảnh gốc, không coi đây là bản phục dựng lịch sử chính xác đã được xác minh.

## 7. Dữ liệu và migration

Ưu tiên mở rộng bảng hiện có; không thay bằng hệ job/quota tổng quát.

### restoration_requests

Thêm:
- `clan_id`, `subscription_period_id`, `source_upload_id`, `version`.
- `quota_state`, `idempotency_key`, `request_digest`.
- `mode`, `provider_code`, `model`, `prompt_version`, `adapter_config_revision`.
- `dispatch_token`, `provider_request_id` nullable, `attempt_count`, `next_attempt_at`.
- Các mốc Instant `queued_at`, `dispatched_at`, `completed_at`; giữ requestedAt cũ không tự suy timezone.
- `failure_code`, `result_key`/manifest binding, `result_checksum`; raw provider error không ra response.
- OriginalMedia/restoredMedia tiếp tục liên kết MediaAsset; key private nằm ở binding quản lý bởi server.

Index: queue(status,nextAttemptAt,id), usage(clanId,periodId,quotaState), history(clanId,id). Unique idempotency; composite FK bảo đảm period thuộc clan, upload thuộc scope, kết quả không gắn hai request. Không dùng chỉ string clanId khai báo từ client.

### restoration_uploads

Ticket gắn clan/uploader, version/status, source/sealed key, MIME/size/checksum, expiry và mediaAsset khi verified. Xác minh lại binding trên finalize/replay. Upload lease nếu có chỉ được retry thao tác storage an toàn, không dùng để retry Gemini.

### restoration_request_transitions

Append-only lịch sử status/quota, actor hoặc worker, thời điểm, reasonCode, dispatch token/reference an toàn. Không lưu ảnh, prompt chứa dữ liệu riêng tư hoặc lỗi provider nguyên văn. Audit chung chỉ ghi ID/code/version; nghiệp vụ đầy đủ nằm trong request/history có ACL.

Dữ liệu legacy thiếu clan/kỳ/quota: giữ nguyên, không auto-dispatch, không auto cấp/tiêu lượt, không tự suy clan từ uploader. Không đưa legacy vào normal owner listing nếu chưa xác minh binding.

Working tree hiện có migration admin legacy V13/fresh V10. Dự kiến migration Restoration tiếp theo V14/fresh V11, nhưng kiểm tra head thực tế trước khi tạo; cập nhật protected fresh target/test. Không sửa migration đã apply, không apply DB đang dùng chỉ từ task lập kế hoạch.

## 8. API đề xuất

Prefix owner: `/api/v1/clans/{clanId}`.

| Method + path | Hành vi |
|---|---|
| POST /restoration-uploads | Tạo ticket và presigned PUT |
| POST /restoration-uploads/{uploadId}/finalize | Seal, kiểm ảnh, trả nguồn VERIFIED |
| POST /restoration-requests | Idempotency-Key; giữ 1 lượt, trả 202 |
| GET /restoration-requests | Danh sách metadata, phân trang/filter status |
| GET /restoration-requests/{id} | Trạng thái/quota/kết quả metadata |
| POST /restoration-requests/{id}/cancel | expectedVersion; chỉ trước dispatch |
| GET /restoration-requests/{id}/original | URL ngắn hạn sau kiểm ACL |
| GET /restoration-requests/{id}/result | URL ngắn hạn khi DONE và có quyền |
| GET /restoration-usage | Quỹ hiện tại hoặc periodId thuộc clan để xem lịch sử |

Request tạo:
```json
{
  "uploadId": 123,
  "uploadVersion": 1,
  "mode": "RESTORE"
}
```
Body không nhận clanId/requesterId/provider/model/quota/sourceUrl. Version của nguồn được cấp bởi ticket, không giả MediaAsset hiện có @Version.

Response metadata: requestId, status, quotaState, periodId, mode, version, queuedAt/completedAt, errorCode, hasResult, aiAssisted. Không kèm ảnh/base64/signed URL tự động trong list.

Nối `GET /clans/{clanId}/subscription/usage` thêm `retro: {periodId,limit,consumed,reserved,remaining,startsAt,endsAt}`, giữ nguyên dữ liệu quota cây/hồ sơ.

Admin:
- GET `/api/v1/admin/restoration-requests`: filter clanId/periodId/status/quotaState/date, metadata chuẩn hóa.
- GET `/api/v1/admin/clans/{clanId}/retro-usage`: quỹ/kỳ.
- Platform Admin không mặc nhiên được xem ảnh hoặc signed URL; không tự gán quyền domain, không force settle.

Strict JSON: reject unknown/duplicate/trailing/wrong-type; page mặc định20, tối đa100; filters/offset bounded; no-store.
Lỗi: 400 input, 401 auth, 403 không đủ quyền, 404 nguồn/job không thuộc scope hoặc không được xem, 409 hết quota/idempotency/version/state, 429 giới hạn kỹ thuật, 503 thiếu cấu hình/provider/storage sẵn sàng.

## 9. Quyền và vòng đời dữ liệu

- Mỗi thao tác đọc/ghi kiểm quyền hiện tại. User bị khóa hoặc owner thay đổi không được tiếp tục truy cập bằng URL API cũ.
- Job chưa dispatch mất quyền thì dừng/RELEASED. Job đã dispatch vẫn settle quỹ gốc; kiểm ACL mới khi đọc, không trả ảnh cho requester đã mất quyền.
- URL đã cấp có thể còn hiệu lực tới hết 60s; không hứa thu hồi bản đã tải.
- Hold/erasure của nguồn domain liên kết phải chặn dispatch/reads. Upload riêng MVP không tự gắn hồ sơ gia phả; về sau import nguồn phải lưu provenance và tái dùng guard của domain.
- Storage cleanup không xóa source/result đang được request tham chiếu hoặc đang đối chiếu. Không xóa ledger khi dọn file, không hoàn quota đã consumed.
- Retention ảnh gốc/kết quả/orphan và bản sao backup cần quyết định vận hành trước bật cleanup. TTL URL không phải TTL dữ liệu.
- Config secrets/provider endpoint/model thuộc môi trường triển khai; Platform Admin quản lý quota gói/công tắc nhận mới như scope đã chốt, không thành màn sửa mọi secret.
- Thiếu key/private bucket/validated model thì admission trả 503 trước giữ lượt; không giả tạo output thành công.

## 10. Các chặng triển khai

| Chặng | Công việc | Điều kiện xong |
|---|---|---|
| R01 — Contract | DTO, ACL nguồn riêng, status/quota, lỗi, giới hạn, adapter contract | Tài liệu/OpenAPI và testcase có expected outcome |
| R02 — Schema + private upload | Migration hai lineage, entity/repo, ticket/seal/validate/source | Upload private chạy được; file giả/sai scope/đổi file sau PUT bị chặn |
| R03 — Request + quota | Admission, idempotency, usage, cancel/history, snapshot kỳ | Hai request tranh lượt cuối chỉ một thắng; không provider call khi hết quota |
| R04 — Worker + Gemini | Durable claim, adapter/config snapshot, bounded HTTP/output, store/settle | Mock E2E đầy đủ; restart không mất PENDING, không resubmit PROCESSING |
| R05 — Kết quả + admin | List/detail/private download, usage lịch sử, admin metadata, recovery từ output đã lưu | ACL hiện tại đúng; không lộ ảnh trong admin/list; audit atomic |
| R06 — Nghiệm thu | H2/full build, native PG16 hai lineage/races/restore, storage và Gemini smoke opt-in, docs | Báo riêng kết quả mock/native/real, runbook cấu hình và UNKNOWN |

Sau mỗi chặng thay đổi code: focused tests rồi `mvn clean install` theo AGENTS.md, ghi số pass/fail/error/skip thật trước chặng sau. Không ghi toàn module hoàn thành chỉ vì compile hoặc mock chạy.

## 11. Ma trận kiểm thử bắt buộc

1. Owner/non-owner/member/admin, clan khác, user inactive/unverified; mất quyền sau enqueue, trước dispatch và trước download.
2. Input fake MIME, bad image, quá bytes/pixel, malformed JSON, duplicate field, forged key/ticket/media/URL.
3. Finalize retry, expired PUT, object thay đổi trong lúc seal, source immutability, private access.
4. FREE/paid0/paidN; exact-last-slot, concurrent admission nhiều connection, counted RESERVED và CONSUMED.
5. Cùng key cùng payload, key khác payload, replay sau kỳ hết/gate đóng/model đổi; không thêm audit hoặc provider call.
6. Gia hạn tương lai, boundary startsAt/endsAt, job cũ hoàn thành trong kỳ mới, catalog sửa không đổi kỳ cũ.
7. Hai worker claim cùng job, cancel-vs-dispatch, duplicate completion, stale claim token.
8. Provider success/no-image/reject/rate-limit/auth failure/5xx/timeout; phân biệt lỗi xác nhận với UNKNOWN.
9. Storage fail trước/sau provider, crash sau dispatch/sau save/trước DB commit, audit failure rollback.
10. Đổi provider/model chỉ request mới; job cũ dùng snapshot; không tự fallback submit.
11. Backup/restore có PENDING/PROCESSING/UNKNOWN: đối chiếu ngoài DB để tránh stale restore gọi lại job đã gửi. Giữ worker/admission đóng trong rehearsal tới khi fencing/reconciliation được xác nhận.
12. Migrate legacy/fresh, CHECK/FK/unique/history immutable, legacy không dispatch; H2 không thay native lock-race proof.
13. Real smoke dùng ảnh thử được phép gửi và credential môi trường, explicit opt-in; test bình thường không gọi Gemini/cloud hay tốn phí.

## 12. Tiêu chí bàn giao và phần chưa chốt

MVP hoàn tất khi owner upload → nhận job → worker xử lý → tải ảnh private chạy xuyên suốt; quota đúng ở success/failure/retry/race/đổi kỳ; adapter có thể thay mà không sửa luật gói; docs đủ để frontend tích hợp.

Các lựa chọn đề xuất có thể bắt đầu từ kế hoạch này: upload riêng, owner-only, hai chế độ, 1 ảnh/1 lượt, FREE0, không carryover, các giới hạn kỹ thuật ở mục4/6. Không coi việc người dùng chọn Gemini là đã chốt model, chất lượng ảnh hoặc chính sách giữ dữ liệu.

Trước bật thật cần cấu hình Gemini API key/model, private bucket; xác nhận retention và cách xử lý UNKNOWN khi provider không có lookup. Những việc này không ngăn triển khai và kiểm thử bằng adapter giả, nhưng mock không chứng minh đã nghiệm thu dịch vụ thật.
