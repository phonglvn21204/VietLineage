# EVENT-01C - API, ACL và lifecycle sự kiện

Ngày: 10/10/2026. Branch: `feat/clan-member-onboarding`.
Contract: [EVENT-01A](event-01a-business-api-contract.md).
Nền model/schema: [EVENT-01B](event-01b-schema-plan.md).

## Phần đã triển khai

Slice dưới `module/event`: EventController -> EventService -> EventServiceImpl -> EventRepository và fragment Criteria EventReadRepositoryImpl. Tái sử dụng DTO strict JsonNode, EventCandidateFactory và MapStruct của 01B, không tạo model Event song song hoặc package layer toàn cục.

Base `/api/v1/clans/{clanId}/events`:

| Method | Route | Kết quả hợp lệ |
|---|---|---|
| POST | collection | 201, DRAFT, organizer lấy từ principal |
| GET | collection | 200, PageResponse summary đã lọc quyền |
| GET | /{eventId} | 200, scalar detail |
| PATCH | /{eventId} | 200, candidate hợp lệ, version tăng |
| POST | /{eventId}/publish | 200, DRAFT -> PUBLISHED |
| POST | /{eventId}/cancel | 200, PUBLISHED -> CANCELLED |
| DELETE | /{eventId}?expectedVersion=n | 204, chỉ draft không phụ thuộc |

- Owner lấy từ persisted `clan.owner_id`. Role label, organizer và membership không cấp quyền ghi. Owner không cần có membership; null-owner fail closed.
- ACTIVE clan member chỉ đọc PUBLISHED/CANCELLED có references được phép chia sẻ. Draft, outsider và membership không ACTIVE không lộ nội dung hoặc count. Kiểm lại quyền mỗi request.
- Cùng một predicate Criteria áp dụng cho detail/content/count; ACL trước sort/paging. LEFT JOIN giữ Event không có references. Reference khác clan và privacy hold/removed identifiers ẩn toàn Event kể cả với owner.
- Query allowlist page/size/type/status/from/to, không coercion enum/date, không parameter lạ/trùng; offset không vượt phạm vi JPA. SQL range và NULLS LAST/id tie-break theo contract đã có; kiểm chứng đầy đủ các biên thuộc 01D.
- Tạo/gắn mới member phải cùng clan, không archived/merged/hold/erased. Draft dùng được reference kín; publish/PATCH published kiểm điều kiện chia sẻ. Hold chặn normal mutation, kể cả detach và delete.
- Mutation kiểm version trước lifecycle, validate merged candidate/reference trước entity mutation. PATCH lặp giá trị vẫn tăng version. Publish thiếu ngày trả 400; không có restore/unpublish hoặc sửa CANCELLED.
- Các transaction ghi lấy scalar IDs trước, khóa tree theo ID tăng dần trước Event, và khóa Location lần đầu khi resolve reference. Không dùng synchronized/JVM lock. Đây là nền implementation, chưa phải bằng chứng toàn bộ race đã PASS.
- Xóa có count guard Donation/NotificationRule/event_media, kể cả failed donation và disabled rule. Native conditional DELETE theo id/clan/version/status giữ nguyên inbound/join rows, không để JPA tự dọn media. DB FK là hàng rào cuối.
- Chỉ FK inbound đã xác định trong V1 với SQLSTATE 23503 được đổi thành EVENT_IN_USE trong thao tác delete. PostgreSQL dùng metadata tên constraint; H2 dùng identifier đầu được Hibernate trả cho đúng vendor, không tìm từ khóa trong SQL message bất kỳ. Lỗi DB khác trả 500 sanitize. Actual PostgreSQL FK/race chưa chạy trong 01C.
- Response chỉ scalar allowlist; không embed User/Member/Location, URL media hoặc ledger. no-store, kể cả 204 qua header mặc định của Security. Body/parameter sai trả 400 sanitize; Content-Type không hỗ trợ trả 415, không echo body. Không log SQL/body/PII trong scoped handler.

## Kiểm thử thực tế

Test không có outer transaction bao trùm HTTP suite: fixture và service commit trong database H2 riêng của tiến trình Maven. JWT được tạo cho tài khoản synthetic để đi qua filter thật; không gọi login HTTP standalone. TwilioVerifyClient, MailService, GoongMapsService, StorageService và EvidenceFileStorage đều mock; mỗi test Event assert không tương tác provider.

| Suite focused | Tests | Fail/Error/Skip |
|---|---:|---|
| EventApiIntegrationTest | 104 | 0/0/0 |
| EventRequestTest | 77 | 0/0/0 |
| EventResponseTest | 5 | 0/0/0 |
| EventExceptionHandlerTest | 3 | 0/0/0 |
| EventMapperTest | 4 | 0/0/0 |
| EventModelTest | 12 | 0/0/0 |
| EventCandidateFactoryTest | 8 | 0/0/0 |
| EventConstraintViolationTest | 8 | 0/0/0 |
| AuthSecurityIntegrationTest | 15 | 0/0/0 |
| Auth01UserPrivacyIntegrationTest | 9 | 0/0/0 |
| LocationSecurityIntegrationTest | 16 | 0/0/0 |
| MemberLifecycleIntegrationTest | 13 | 0/0/0 |
| MemberPrivacyIntegrationTest | 8 | 0/0/0 |
| Tổng focused | **282** | **0/0/0** |

Focused Maven exit 0, **BUILD SUCCESS**, 01:00 min. Event subset **221/221**; **115 test mới** so với 01B. EventApiIntegrationTest gồm 101 HTTP cases và ba DB constraint cases, không gọi cả 104 là standalone HTTP tests.

Ba DB cases bypass service pre-check và thực hiện conditional DELETE trực tiếp trong transaction riêng. Cả Donation, NotificationRule và event_media đều bị SQLSTATE 23503/đúng tên FK chặn; rollback giữ Event và dependent rows. Không giả lập exception để thay cho ba DB assertions này. Unit tests riêng kiểm named constraint/SQLSTATE sai không bị nhận diện nhầm; scoped handler không log marker SQL nhạy cảm.

Full source cuối: `mvn clean install "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"` với process-only profile default/H2, Flyway false và ddl-auto update theo môi trường H2. Không đổi file cấu hình/profile postgres. Surefire XML: **979 tests, 81 suites, 0 failures, 0 errors, 0 skipped**; Maven exit 0, **BUILD SUCCESS**, 02:10 min, 0 DDL/schema error marker. Event subset **221/221**, toàn bộ các lớp regression trong focused cũng PASS trong full run.

Static checks 35 Java Event files: package-path/import/inline type/whitespace/conflict marker PASS; `git diff --check` sạch. V1/config/pom không có diff mới, không có file research/ tracked. Log chỉ ở TEMP, không lưu JWT/password/PII vào tài liệu hoặc memory.

Các lượt trung gian: focused đầu 105/105 PASS; regression kế tiếp 277/278 vì assertion yêu cầu header 204 bằng duy nhất `no-store`, trong khi Security trả `no-cache, no-store, max-age=0, must-revalidate`. Sửa assertion theo directive, không nới bảo vệ cache. Full H2 trước bốn case bổ sung đạt 975/975 PASS. Bốn case bổ sung phát hiện ba failure nhận diện tên FK H2; root cause là metadata có dạng quoted identifier + `: table ...`, đã sửa theo vendor và verified trong focused cuối 282/282. Không sửa schema hoặc chuyển lỗi DB không liên quan thành conflict.

## Phạm vi còn lại

- 01D: kiểm đầy đủ range boundaries/stable pagination, merge/erasure/location integration và races độc lập giữa transaction/connection; kiểm native FK trên PostgreSQL thật và lock ordering dưới tải. Các test tuần tự hiện có không thay thế những race này.
- 01E: nghiệm thu full suite PostgreSQL dedicated và curl standalone; **NOT TESTED trong phiên 01C**, không lấy kết quả PG18 của 01B hoặc MockMvc làm bằng chứng cho API Event PostgreSQL/standalone.
- V1/config/pom/history không sửa. V1 cũ chưa có metadata Event; PostgreSQL vận hành phải được nâng schema theo kế hoạch được duyệt. Không dùng ddl-auto update/repair checksum/automatic baseline để che thiếu cột trên postgres profile. Script docs/event-schema chỉ là rehearsal có guard, không phải rollout migration.
- Lịch âm/reminder/RSVP/media upload/donation API/FE ngoài phạm vi. Không sửa business source các module khác, ERD, database người dùng, restart/kill IntelliJ hoặc gọi provider thật.
- Không commit/push/stage; research/ giữ nguyên untracked. Thay đổi 01A/01B có sẵn được giữ nguyên.
