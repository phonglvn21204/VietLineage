# 99 — Tổng hợp câu hỏi cần xác nhận

> Tổng hợp toàn bộ mục `[CẦN XÁC NHẬN]` từ các tài liệu module (đối chiếu source code ngày 2026-10-19).
> Cách dùng: tick `[x]` khi có câu trả lời từ backend/product; giữ nguyên nội dung gốc để truy vết.

## Tổng hợp

| File nguồn | Số câu hỏi |
|------------|-----------|
| `01-auth.md` | 2 |
| `02-user.md` | 2 |
| `03-clan.md` | 4 |
| `04-invitation.md` | 4 |
| `05-familytree-trees-members.md` | 4 |
| `05-familytree-relationships.md` | 3 |
| `05-familytree-privacy-proposals.md` | 5 |
| `05-familytree-duplicates-merge.md` | 3 |
| `05-familytree-evidence.md` | 3 |
| `07-location.md` | 2 |
| `08-geocoding.md` | 1 |
| `09-event.md` | 4 |
| `10-notification.md` | 3 |
| `11-donation.md` | 10 |
| `12-website.md` | 10 |
| `13-moderation.md` | 9 |
| **Tổng** | **69** |

---

## 01 — Auth (2)

- [ ] Thời hạn OTP Twilio (Twilio Verify quyết định, backend không cấu hình). — `01-auth.md:573`
- [ ] Rate limit email (`ForgotPasswordRateLimiter`, `EmailVerificationRateLimiter`) là in-memory theo JVM; giá trị cụ thể đọc trong 2 class này nếu cần hiển thị cho FE. — `01-auth.md:574`

## 02 — User (2)

- [ ] Endpoint `POST /api/v1/users` không gửi OTP và không có tài liệu nghiệp vụ đi kèm; có vẻ chỉ dùng nội bộ/legacy. FE nên dùng `POST /api/v1/auth/register`. — `02-user.md:294`
- [ ] Không có API đổi email; hiện chỉ đổi được fullName/avatarUrl/phone (qua OTP). — `02-user.md:295`

## 03 — Clan (4)

- [ ] `CreateClanRequest.code` không bắt buộc nhưng `Clan.code` là `nullable=false, unique=true`; bỏ trống `code` có thể gây 500 (DataIntegrityViolation chưa được handler bắt). FE nên luôn gửi `code`. — `03-clan.md:485`
- [ ] `GET /api/v1/clans` trả mọi clan cho mọi user đăng nhập — cần xác nhận đây là chủ đích (không có filter membership). — `03-clan.md:486`
- [ ] Không có API xem danh sách clan mà user thuộc về; cần bổ sung nếu FE cần màn hình "Clan của tôi". — `03-clan.md:487`
- [ ] Xóa clan hiện bị khóa hoàn toàn (`CLAN_DELETE_BLOCKED`). — `03-clan.md:488`

## 04 — Invitation (4)

- [ ] Khi accept lời mời hết hạn, status `EXPIRED` được save trước khi ném `ValidationException`; transaction mặc định rollback nên có thể không được lưu (`noRollbackFor` không áp dụng ở đây). Hành vi thực tế cần kiểm chứng bằng test/DB. — `04-invitation.md:209, 236`
- [ ] Không có API hủy lời mời (`CANCELLED`) dù enum có giá trị này. — `04-invitation.md:233`
- [ ] Membership sau accept có `role_id = null` (xem `InvitationServiceImpl.java:133-135`) — có phải chủ đích? — `04-invitation.md:234`
- [ ] Backend không gửi email lời mời; FE tự chia sẻ `inviteCode`. — `04-invitation.md:235`

## 05 — Familytree

### Trees & members (4)

- [ ] `ruleSetVersion` trong `KinshipResponse` lấy từ `VietnameseKinshipResolver.version(graph)` — giá trị thực tế cần đọc class; ví dụ trong tài liệu chỉ minh họa. — `05-familytree-trees-members.md:717`
- [ ] Giá trị `status`/`matchedBy` của search phụ thuộc repository query; cần đối chiếu `FamilyMemberRepository.searchMembers` nếu FE cần enum chính xác. — `05-familytree-trees-members.md:718`
- [ ] Quy tắc validate profile (ngày sinh/ngày mất so với quan hệ) nằm trong `MemberProfileValidator`/`FamilyRelationshipValidator`; thông báo lỗi cụ thể có thể khác nhau. — `05-familytree-trees-members.md:719`
- [ ] Trường `anniversarySchedulingStatus` mặc định `"NOT_SCHEDULED"`, `lunarConversionStatus` luôn `"NOT_CONVERTED"` (chưa có converter âm lịch). — `05-familytree-trees-members.md:720`

### Relationships (3)

- [ ] Các mã lỗi validate quan hệ (`CYCLE`, `DUPLICATE`...) do `FamilyRelationshipValidator` ném ra; cần đọc class này nếu FE muốn map chi tiết thay vì chỉ hiển thị `message`. — `05-familytree-relationships.md:448`
- [ ] `AccountLinkResponse` không trả `proposedByUserId` dù entity có lưu. — `05-familytree-relationships.md:449`
- [ ] Sibling order yêu cầu quan hệ `PARENT_CHILD` `ACCEPTED` nhưng không kiểm tra `parentageKind`; cần xác nhận nghiệp vụ. — `05-familytree-relationships.md:450`

### Privacy & proposals (5)

- [ ] `externalCopiesAttested` chỉ lưu cờ; backend không kiểm chứng bản sao bên ngoài. — `05-familytree-privacy-proposals.md:158`
- [ ] Khi tạo proposal, service không kiểm tra `targetId`/member thuộc cây cho `PATCH_MEMBER` ngoài `member(treeId, targetId)` (có kiểm tra); với `PATCH_RELATIONSHIP`, target phải tồn tại. — `05-familytree-privacy-proposals.md:232`
- [ ] Proposal `REQUEST_CHANGES` không có endpoint gửi lại; có thể là thiếu sót nghiệp vụ. — `05-familytree-privacy-proposals.md:335`
- [ ] `title` proposal bị chuẩn hóa hiển thị (qua `VietnameseNameNormalizer.display`) — cần xác nhận quy tắc viết hoa/space. — `05-familytree-privacy-proposals.md:336`
- [ ] Privacy process có thể trả `PROCESSING` vô thời hạn nếu FE không gọi lại; không có scheduler tự hoàn tất. — `05-familytree-privacy-proposals.md:337`

### Duplicates & merge (3)

- [ ] Không có API rollback merge tự động; cần xác nhận FE chỉ hiển thị snapshot hay có công cụ nội bộ. — `05-familytree-duplicates-merge.md:419`
- [ ] `POST /duplicate-reviews` trả body `ApiResponse<DuplicateReviewResponse>` nhưng service bọc `created` + `review`; controller chỉ trả `review`, nên FE không biết chắc đây là tạo mới hay cập nhật ngoài HTTP status 201/200. — `05-familytree-duplicates-merge.md:420`
- [ ] Candidate API ẩn các cặp bị `REJECTED` bởi **chính caller**; nếu owner đổi người, review cũ vẫn hiện. — `05-familytree-duplicates-merge.md:421`

### Evidence (3)

- [ ] `sourceType` không có danh mục enum cố định; cần backend chốt bộ giá trị để FE hiển thị filter. — `05-familytree-evidence.md:275`
- [ ] Không có endpoint xóa evidence; muốn xóa phải thông qua privacy request hoặc thao tác DB nội bộ. — `05-familytree-evidence.md:276`
- [ ] Upload URL 5 phút, download URL 60 giây là hằng số trong code; nếu deploy khác cần kiểm tra lại. — `05-familytree-evidence.md:277`

## 07 — Location (2)

- [ ] Không có `updatedBy`/`createdBy` trong response; audit ai sửa địa điểm không truy vết được qua API. — `07-location.md:175`
- [ ] Location không có endpoint public cho guest; guest website không đọc được địa điểm dù `visibility=PUBLIC`. — `07-location.md:176`

## 08 — Geocoding (1)

- [ ] Rate limit 20/100 là mặc định trong code; production có thể override bằng env — cần backend xác nhận giá trị deploy thực tế. — `08-geocoding.md:145`

## 09 — Event (4)

- [ ] Không có endpoint sửa thời gian của event `CANCELLED`; muốn khôi phục phải tạo mới. — `09-event.md:379`
- [ ] Anniversary generate yêu cầu `expectedTreeVersion` nhưng response event không trả tree version; FE lấy từ API tree. — `09-event.md:380`
- [ ] `EventMediaUpload` dùng `event_media_uploads`, không có endpoint dọn ticket hết hạn; file pending có thể tồn tại tới khi privacy purge. — `09-event.md:381`
- [ ] Non-owner thấy được event `CANCELLED` (có thể gây nhầm lẫn UI); xác nhận nghiệp vụ. — `09-event.md:382`

## 10 — Notification (3)

- [ ] `Notification` (bảng `notifications`) và `EventReminderJob` là 2 khái niệm; inbox trả `notification.id`, còn endpoint read nhận `notificationId` và map qua job. FE chỉ cần dùng id từ inbox. — `10-notification.md:248`
- [ ] Không có API danh sách notification đã đọc/chưa đọc riêng; `status` chỉ `SENT`/`READ` trong inbox. — `10-notification.md:249`
- [ ] Gửi email/push/sms chưa hỗ trợ; nếu UI có toggle các kênh này cần ẩn hoặc disable. — `10-notification.md:250`

## 11 — Donation (10)

- [ ] **Chính sách ngân hàng chưa được triển khai**: chỉ có `UnapprovedDonationBankPolicy`, nên tạo donation, transfer instructions, review xác nhận, ghi nhận hoàn tiền, amount consent và disposition đổi mục đích đều trả 409 `DONATION_BANK_POLICY_UNAPPROVED`. Cần bean production hoặc xác nhận tính năng tạm đóng. — `11-donation.md:1016`
- [ ] **Kho chứng từ chưa được triển khai**: chỉ có `UnavailableDonationProofStore`, nên cả 6 endpoint chứng từ trả 503; kéo theo review/refund transfer/adjust không thể hoàn tất vì thiếu `proofId`. — `11-donation.md:1017`
- [ ] Response `close`/`cancel` campaign bị **redacted toàn bộ nội dung** (`name`, `purpose`, `supportContact`, `cancelReason`... đều `null`) và `cancelReason` không được trả; FE phải gọi lại detail. Cần xác nhận đây là contract mong muốn. — `11-donation.md:1018`
- [ ] `Idempotency-Key` có phạm vi **principal + operation + key**, không theo donation; tái dùng key cho donation khác cùng operation có thể replay nhầm hoặc 409. Cần thống nhất FE luôn sinh key mới mỗi request. — `11-donation.md:1019`
- [ ] Member `ACTIVE` được tạo donation nhưng **không xem được** donation của người khác (chỉ donor/owner xem detail/history/refund); chỉ owner xem ledger. Cần xác nhận yêu cầu sản phẩm. — `11-donation.md:1020`
- [ ] Nhiều refund request `REQUESTED` không giữ chỗ khi tạo (chỉ giữ khi approve), nên tổng request có thể vượt số dư; approve sau sẽ 409. Cần xác nhận có muốn chặn sớm theo tổng pending hay không. — `11-donation.md:1021`
- [ ] Fund account không cho đổi `bankSource`/`accountNumber`; muốn đổi phải tạo fund account mới và cập nhật campaign. Cần xác nhận UX. — `11-donation.md:1022`
- [ ] Campaign `OPEN`/`CLOSED` chỉ sửa được `supportContact` và không thể xóa về `null`; `CANCELLED` không sửa được gì. Cần xác nhận. — `11-donation.md:1023`
- [ ] Campaign có thể `open` trước `opensAt` (miễn trước `closesAt`); donation chỉ tạo được khi đã tới `opensAt`. Cần xác nhận luồng UX. — `11-donation.md:1024`
- [ ] `DonationStatus` của legacy có thể `null` và `campaignId`/các amount có thể `null`; FE cần render an toàn cho bản ghi `LEGACY_UNRECONCILED`. — `11-donation.md:1025`

## 12 — Website (10)

- [ ] **Chính sách chia sẻ website chưa được triển khai** (`UnapprovedWebsiteSharingPolicy`): 4 endpoint khách, tạo access code, đổi visibility non-private và publish website/bài trên website non-private đều 503. Cần bean production hoặc xác nhận tạm đóng luồng công khai. — `12-website.md:435`
- [ ] Rate limit khách là **30 request/phút theo IP shard + 500 request/phút toàn hệ thống**, vượt → 429; limiter cần `limiterSecret` từ policy nên cũng phụ thuộc bean production. — `12-website.md:436`
- [ ] `POST /access` chỉ hoạt động khi website `PROTECTED` đang published hợp lệ; website `PUBLIC` không có mã truy cập. Cần xác nhận luồng sản phẩm. — `12-website.md:437`
- [ ] Mã truy cập (secret) chỉ trả **một lần** khi tạo; sau đó không thể xem lại, chỉ revoke. Cần xác nhận UX/flow lưu mã. — `12-website.md:438`
- [ ] Đổi `visibility` website **ẩn toàn bộ bài `PUBLISHED`** và tăng epoch (vô hiệu token/mã cũ). Cần xác nhận đây là hành vi mong muốn. — `12-website.md:439`
- [ ] Sửa bài viết (kể cả bài `HIDDEN`) luôn đưa bài về `DRAFT`; bài `PUBLISHED` không sửa được. Cần xác nhận. — `12-website.md:440`
- [ ] `publish` website và `publish` bài đều bắt buộc `acknowledgeAudienceDisclosure=true` — FE cần có checkbox xác nhận công khai nội dung. — `12-website.md:441`
- [ ] `GET .../website/content` và `.../content/posts` cho member `ACTIVE` xem khi website đã publish; nhưng page quản lý `.../website/posts` chỉ owner. Cần xác nhận phân quyền. — `12-website.md:442`
- [ ] `theme` hiện chỉ hỗ trợ giá trị `"DEFAULT"`; mọi giá trị khác bị 400/409. Cần xác nhận có kế hoạch thêm theme không. — `12-website.md:443`
- [ ] `description` website là trường bắt buộc khi tạo (1–5000), dù UI có thể muốn để trống. — `12-website.md:444`

## 13 — Moderation (9)

- [ ] **`ReportPolicy` chưa được duyệt** (`UnapprovedReportPolicy`): gửi report luôn 503, review không bao giờ `AVAILABLE` (start/conclusion 403, history 404), action `RESOLVED` không thể xác minh. Cần bean production hoặc xác nhận tạm dừng luồng này. — `13-moderation.md:347`
- [ ] **Quota/rate limit chưa kích hoạt** (`UnapprovedReportQuotaPolicy`): các ngưỡng trong mục "Quota & rate limit" chỉ là latent contract; cần xác nhận có bật không để FE xử lý 429. — `13-moderation.md:348`
- [ ] `decision` ở `conclusion` parse theo `ReportStatus` nhưng service không chặn `PENDING`/`REVIEWING`; cần xác nhận chỉ cho `RESOLVED`/`REJECTED` (nên siết ở parse). — `13-moderation.md:349`
- [ ] Owner chỉ thấy `submittedContent`/`review`/history khi `reviewAvailability=AVAILABLE`; khi `INDEPENDENT_REVIEW_REQUIRED` owner **không xem được mô tả** và history trả 404 — cần xác nhận đây là chủ đích. — `13-moderation.md:350`
- [ ] Mỗi reporter chỉ có **một report đang mở cho mỗi target**; gửi lại khi đang mở → 409 `REPORT_ALREADY_OPEN`; sau khi kết luận mới gửi lại được. — `13-moderation.md:351`
- [ ] `concernsOwner=true` thêm owner vào context actor của report; vì owner cũng là người review (reviewer phải là owner clan), report như vậy **luôn không thể kết luận** (403) — cần xác nhận mục đích field. — `13-moderation.md:352`
- [ ] `reasonCode` bị giới hạn theo bộ cố định của từng target type (xem bảng); cần xác nhận danh sách này đủ cho sản phẩm. — `13-moderation.md:353`
- [ ] Non-owner chỉ có thể báo cáo `FAMILY_MEMBER`/`FAMILY_RELATIONSHIP` khi visibility `MEMBERS_ONLY` (member `PUBLIC`/quan hệ `PUBLIC` không báo cáo được) — cần xác nhận có chủ đích. — `13-moderation.md:354`
- [ ] `requestId` chấp nhận UUID viết hoa (so khớp case-insensitive) và không có header `Idempotency-Key`; FE cần tự sinh UUID mới cho mỗi report. — `13-moderation.md:355`
