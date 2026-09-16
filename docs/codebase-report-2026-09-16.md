# Báo cáo hiện trạng codebase VietLineage — 2026-09-16

> Báo cáo chỉ đọc và tổng hợp, không sửa code. Nguồn dữ liệu: `pom.xml`, `src/main/java/com/company/project/**`, `src/main/resources/application*.yml`, `src/test/**`, kết quả surefire mới nhất, và `Untitled Diagram.drawio.xml` (kèm `.bak`). Mọi con số trong báo cáo đã được đếm/đọc trực tiếp từ source tại thời điểm 2026-09-16.

## 1. Tổng quan dự án & công nghệ

### 1.1. Thông tin `pom.xml` (đầy đủ)
- Parent: `org.springframework.boot:spring-boot-starter-parent:3.2.5`.
- Tọa độ: `com.company:project:0.0.1-SNAPSHOT`, name `VietLineage`, description "VietLineage - Nen tang gia pha so va quan ly ho toc Viet Nam".
- Java: 17 (`<java.version>17`).
- Dependencies (10, đúng thứ tự trong file):
  1. `spring-boot-starter-web`
  2. `spring-boot-starter-data-jpa`
  3. `spring-boot-starter-validation`
  4. `spring-boot-starter-cache`
  5. `spring-boot-starter-actuator`
  6. `org.postgresql:postgresql` (runtime)
  7. `com.h2database:h2` (runtime — chú thích trong file: chạy 1-click trên IntelliJ không cần Postgres)
  8. `org.projectlombok:lombok` (optional)
  9. `org.mapstruct:mapstruct:1.5.5.Final`
  10. `spring-boot-starter-test` (test)
- Build: `maven-compiler-plugin` với `annotationProcessorPaths` = lombok (`${lombok.version}` kế thừa) + `mapstruct-processor:1.5.5.Final` + `lombok-mapstruct-binding:0.2.0`; `spring-boot-maven-plugin` exclude lombok.
- **Không có**: Flyway, Liquibase, Spring Security, JWT (jjwt), springdoc-openapi/swagger, testcontainers.

### 1.2. Cấu trúc package & số lượng file (đếm thực tế)
| Package | File | Nội dung |
|---|---|---|
| root | 1 | `VietLineageApplication` (`@SpringBootApplication @EnableCaching @EnableJpaAuditing`) |
| `config/` | 3 | AsyncConfig, CacheConfig, WebConfig |
| `controller/` | 6 | Clan, FamilyMember, FamilyTree, Health, Invitation, User |
| `dto/request/` | 9 | AssignRole, CreateClan, CreateClanRole, CreateFamilyMember, CreateFamilyTree, CreateInvitation, CreateUser, UpdateClan, UpdateUser |
| `dto/response/` | 10 | ApiResponse, Clan, ClanRole, ErrorResponse, FamilyMember, FamilyTree, Invitation, Membership, PageResponse, User |
| `entity/` | 54 | 36 @Entity + BaseEntity (MappedSuperclass) + 17 enum |
| `exception/` | 7 | AccessDenied, BadRequest, Business, DuplicateResource, GlobalExceptionHandler, ResourceNotFound, Validation |
| `mapper/` | 5 | Clan, FamilyMember, FamilyTree, Invitation, User (MapStruct) |
| `repository/` | 8 | ClanCommitteeMembership, ClanMembership, Clan, ClanRole, FamilyMember, FamilyTree, Invitation, User |
| `service/` | 5 | interface Clan, FamilyMember, FamilyTree, Invitation, User |
| `service/impl/` | 5 | 5 impl tương ứng |
| `resources/` | 2 | `application.yml` (H2), `application-postgres.yml` |
| `src/test/.../service/impl/` | 5 | 5 test class service (Mockito) |

Tổng file `.java` main: **115** (1+3+6+9+10+54+7+5+8+5+5+... tính từ bảng trên: 1+3+6+9+10+54+7+5+8+5+5 = 113 ở `src/main` + 2 file cấu hình không phải java). Test: 5 file.

### 1.3. Cấu hình runtime
- `application.yml` (mặc định, H2 in-memory `MODE=PostgreSQL`): `ddl-auto: update`, `show-sql: false`, H2 console bật tại `/h2-console`, cache `type: simple`, task execution pool core 5 / max 10, actuator expose `health,info`, logging root INFO + `com.company.project` DEBUG, port 8080. Hikari max 10 / min idle 5.
- `application-postgres.yml` (profile `postgres`): `DB_URL/DB_USER/DB_PASS` qua env (default `jdbc:postgresql://localhost:5432/vietlineage`, postgres/password), **`ddl-auto: validate`**, dialect PostgreSQL tường minh.
- **Không có migration tool nào**; schema hiện do Hibernate sinh (`update`) ở H2, còn Postgres yêu cầu schema có sẵn (validate) — hiện chưa có script DDL nào trong repo.

## 2. Entity layer (54 file: 36 @Entity + BaseEntity + 17 enum)
## 2. Entity layer (54 file: 36 @Entity + BaseEntity + 17 enum)

Quy ước chung mọi entity: Lombok `@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor`; mọi quan hệ `FetchType.LAZY`; ID `GenerationType.IDENTITY`. **36/36 @Entity `extends BaseEntity`** → có `created_at` (NOT NULL, updatable=false) + `updated_at` (NOT NULL) từ JPA Auditing. Số lượng `@Index = 0` (chỉ có unique constraint/column).

### 2.1. Nhóm lõi (12 @Entity)
| Entity / bảng | Quan hệ (FK) | Ràng buộc & điểm chú ý |
|---|---|---|
| `User` / `users` | OneToMany (mappedBy) tới 17 collection: memberships, sentInvitations(inviter), familyMembers, reports, proposals, reviews, modificationHistories, posts, notificationPreferences, notifications, orders, donations, securityLogs, accessLogs, auditLogs, committeeMemberships, receivedInvitations(invitee) | `email` NOT NULL UNIQUE; `passwordHash` NOT NULL; `status UserStatus` nullable |
| `Clan` / `clans` | 1-N memberships, invitations, familyTrees, mediaAlbums, events, locations, committeeTerms; 1-1 website (mappedBy) | `name` NOT NULL; `code` NOT NULL UNIQUE (cột) |
| `ClanMembership` / `clan_memberships` | M-1 user (NOT NULL), clan (NOT NULL), role (nullable) | Unique bảng `uk_clan_memberships_user_clan (user_id, clan_id)`; `status MembershipStatus`, `joinedAt` nullable |
| `ClanRole` / `clan_roles` | M-1 clan (NOT NULL); 1-N memberships | Unique bảng `uk_clan_roles_clan_code (clan_id, code)`; `name` NOT NULL; `code` là enum `ClanRoleType` NOT NULL |
| `ClanCommitteeTerm` / `clan_committee_terms` | M-1 clan (NOT NULL); 1-N memberships (ClanCommitteeMembership) | `termName` NOT NULL; `termStartDate/termEndDate` LocalDate nullable |
| `ClanCommitteeMembership` / `clan_committee_memberships` | M-1 term (NOT NULL), member→User (NOT NULL) | Unique bảng `uk_clan_committee_memberships_term_member (term_id, member_id)`; position/startDate/endDate nullable |
| `FamilyTree` / `family_trees` | M-1 clan (NOT NULL); 1-N members, proposals, histories | `name` NOT NULL |
| `FamilyMember` / `family_members` | M-1 familyTree (NOT NULL), user (nullable); 1-N evidences, outgoing/incomingRelationships, source/duplicateSuggestions, relatedEvents; M-N mediaAssets (bảng join `family_member_media`) | `fullName` NOT NULL; gender/dateOfBirth/dateOfDeath (LocalDate)/biography/hometown/generationLevel nullable |
| `FamilyRelationship` / `family_relationships` | M-1 fromMember, toMember (đều NOT NULL) | `relationshipType` enum NOT NULL |
| `Invitation` / `invitations` | M-1 clan (NOT NULL), inviter (NOT NULL), invitee (nullable) | `inviteeEmail` NOT NULL; `inviteCode` NOT NULL UNIQUE (cột); status/expiredAt nullable |
| `Event` / `events` | M-1 clan (NOT NULL), organizer (nullable), relatedMember (nullable), location (nullable); 1-N notificationRules, donations; M-N mediaAssets (join `event_media`) | `name` NOT NULL |
| `Location` / `locations` | M-1 clan (NOT NULL); 1-N events | `name` NOT NULL; address/commune/district/province/latitude/longitude nullable |

### 2.2. Website / Media (8 @Entity)
| Entity / bảng | Quan hệ | Ràng buộc |
|---|---|---|
| `ClanWebsite` / `clan_websites` | 1-1 clan (NOT NULL, cột clan_id UNIQUE); 1-N posts, accessCodes | `slug` UNIQUE (nullable); theme/isPublished nullable |
| `Post` / `posts` | M-1 website (NOT NULL), author (NOT NULL); 1-N properties | `title` NOT NULL; `slug` nullable (chưa có unique); `status PostStatus` nullable |
| `PostProperty` / `post_properties` | M-1 post (NOT NULL) | `propertyKey` NOT NULL; propertyValue TEXT |
| `MediaAlbum` / `media_albums` | M-1 clan (NOT NULL); 1-N assets | `name` NOT NULL |
| `MediaAsset` / `media_assets` | M-1 album (nullable), uploader (nullable); 1-N restorationRequests; 1-1 restorationResult (mappedBy); M-N ngược familyMembers + events | mediaType `MediaType` nullable; fileUrl/thumbnailUrl/fileSize/mimeType/caption nullable |
| `AccessCode` / `access_codes` | M-1 website (NOT NULL); 1-N accessLogs | `code` NOT NULL UNIQUE; maxUses/usedCount/expiresAt/isActive nullable |
| `AccessLog` / `access_logs` | M-1 accessCode (NOT NULL), user (nullable) | ipAddress/userAgent/accessedAt nullable |
| `RestorationRequest` / `restoration_requests` | M-1 originalMedia (NOT NULL); 1-1 restoredMedia (cột unique, nullable); M-1 requester (nullable) | status `RestorationStatus` nullable; note/resultNote TEXT |

### 2.3. Kiểm duyệt / chất lượng dữ liệu (6 @Entity)
| Entity / bảng | Quan hệ | Ràng buộc |
|---|---|---|
| `ChangeProposal` / `change_proposals` | M-1 proposer (NOT NULL), familyTree (NOT NULL); 1-N reviews | `title` NOT NULL; description/payloadJson TEXT; status `ChangeProposalStatus` nullable |
| `ChangeReview` / `change_reviews` | M-1 proposal (NOT NULL), reviewer (NOT NULL) | `decision ReviewDecision` nullable; comment TEXT |
| `DuplicateSuggestion` / `duplicate_suggestions` | M-1 sourceMember (NOT NULL), duplicateMember (NOT NULL), reviewer (nullable) | `confidenceScore Double` nullable; status `DuplicateStatus` nullable; note nullable |
| `SourceEvidence` / `source_evidences` | M-1 familyMember (NOT NULL) | `title` NOT NULL; description TEXT; sourceType/sourceUrl/fileUrl nullable |
| `Report` / `reports` | M-1 reporter (NOT NULL) | `targetType/targetId/reason` NOT NULL (target là polymorphic string+id, không FK); description TEXT; status `ReportStatus` nullable |
| `ModificationHistory` / `modification_histories` | M-1 familyTree (NOT NULL), actor (NOT NULL) | actionType/entityType/entityId nullable; oldValue/newValue TEXT |

### 2.4. Thông báo (4 @Entity)
| Entity / bảng | Quan hệ | Ràng buộc |
|---|---|---|
| `Notification` / `notifications` | M-1 user (NOT NULL); 1-N deliveries | `title` NOT NULL; content TEXT; type (string, chưa enum) nullable; status `NotificationStatus` nullable |
| `NotificationDelivery` / `notification_deliveries` | M-1 notification (NOT NULL) | `channel NotificationChannel` + `status NotificationStatus` nullable; sentAt/failureReason nullable |
| `NotificationPreference` / `notification_preferences` | M-1 user (NOT NULL) | eventType nullable; `channel NotificationChannel` nullable; enabled Boolean nullable |
| `NotificationRule` / `notification_rules` | M-1 event (NOT NULL) | name nullable; `triggerBeforeMinutes Integer` nullable; channel nullable; template TEXT; enabled nullable |

### 2.5. Thanh toán (4 @Entity)
| Entity / bảng | Quan hệ | Ràng buộc |
|---|---|---|
| `Subscription` / `subscriptions` | 1-N orders, properties | `name` NOT NULL; `code` NOT NULL UNIQUE; price BigDecimal/currency/durationDays nullable |
| `SubscriptionOrder` / `subscription_order` | M-1 buyer (NOT NULL), subscription (NOT NULL) | `orderCode` NOT NULL UNIQUE; amount/currency nullable; status `SubscriptionStatus` nullable; startedAt/expiredAt nullable. ⚠️ Tên bảng **số ít** (`subscription_order`) lệch chuẩn so với các bảng khác đều số nhiều |
| `SubscriptionProperty` / `subscription_properties` | M-1 subscription (NOT NULL) | `propertyKey` NOT NULL; propertyValue TEXT; description nullable |
| `Donation` / `donations` | M-1 donor (NOT NULL), clan (NOT NULL), event (nullable) | `amount BigDecimal` NOT NULL; currency/message nullable; status `DonationStatus` nullable; donatedAt nullable |

### 2.6. Audit (2 @Entity)
| Entity / bảng | Quan hệ | Ràng buộc |
|---|---|---|
| `AuditLog` / `audit_logs` | M-1 actor (nullable) | action/entityType/entityId nullable; details TEXT |
| `SecurityLog` / `security_logs` | M-1 user (NOT NULL) | eventType/ipAddress/userAgent nullable; details TEXT |

### 2.7. Enum (17 file, đang nằm chung package `entity/`)
| Enum | Giá trị (đúng thứ tự khai báo) |
|---|---|
| `ChangeProposalStatus` | DRAFT, PENDING, APPROVED, REJECTED, CANCELLED |
| `ClanRoleType` | LEADER, CO_LEADER, ELDER, MEMBER, GUEST |
| `DonationStatus` | PENDING, SUCCESS, FAILED, REFUNDED |
| `DuplicateStatus` | PENDING, CONFIRMED, REJECTED, MERGED |
| `Gender` | MALE, FEMALE, OTHER, UNKNOWN |
| `InvitationStatus` | PENDING, ACCEPTED, DECLINED, EXPIRED, CANCELLED |
| `MediaType` | IMAGE, VIDEO, AUDIO, DOCUMENT, OTHER |
| `MembershipStatus` | ACTIVE, PENDING, INACTIVE, REMOVED, BANNED |
| `NotificationChannel` | IN_APP, EMAIL, PUSH, SMS |
| `NotificationStatus` | PENDING, SENT, FAILED, READ |
| `PostStatus` | DRAFT, PUBLISHED, HIDDEN, DELETED |
| `RelationshipType` | PARENT_CHILD, SPOUSE, ADOPTIVE_PARENT, ADOPTIVE_CHILD, SIBLING, GRANDPARENT_GRANDCHILD, OTHER |
| `ReportStatus` | PENDING, REVIEWING, RESOLVED, REJECTED |
| `RestorationStatus` | PENDING, PROCESSING, DONE, REJECTED |
| `ReviewDecision` | APPROVED, REJECTED, REQUEST_CHANGES |
| `SubscriptionStatus` | TRIAL, ACTIVE, EXPIRED, CANCELLED, PENDING |
| `UserStatus` | ACTIVE, INACTIVE, PENDING, BANNED |

Tất cả enum lưu DB bằng `@Enumerated(EnumType.STRING)` (không có ORDINAL). Chưa có bảng catalog riêng cho enum nào trong DB (trừ vai trò: `ClanRoleType` chỉ là mã gốc, role thực tế là dòng `clan_roles` per-clan).

## 3. Vertical slice đã hoàn thiện (5 module)

Mẫu kiến trúc chung: Controller (chỉ DTO + `ApiResponse`) → Service interface → Impl (`@Transactional(readOnly=true)` ở class, `@Transactional` + `@CacheEvict` cho ghi, `@Cacheable` cho get-by-id) → Repository (Spring Data) → Entity; MapStruct mapper chuyển đổi. **Không dùng `@Query` custom ở bất kỳ repository nào** (100% derived query). Chưa có `@Async` nào được dùng trong service.

### 3.1. User
- Repository `UserRepository`: `findByEmail(String)`, `existsByEmail(String)`, `findByStatus(UserStatus, Pageable)`.
- Service `UserService`: `createUser`, `getUserById`, `getAllUsers(Pageable)`, `getUsersByStatus(UserStatus, Pageable)`, `updateUser`, `deactivateUser`.
- Controller `/api/v1/users`: `POST /` → 201; `GET /{id}` → 200; `GET /` (page mặc định 20, sort id desc) → 200; `PUT /{id}` → 200; `DELETE /{id}` → 204.
- DTO: `CreateUserRequest{email @NotBlank @Email @Size(255), password @NotBlank @Size(8..100) @Pattern(uppercase+lowercase+digit), fullName @NotBlank @Size(2..100), phone? @Size(20)}`; `UpdateUserRequest{fullName?, phone?, avatarUrl?}`; `UserResponse{id, email, fullName, phone, avatarUrl, status}`.
- Nghiệp vụ impl: email trùng → `DuplicateResourceException`; không thấy → `ResourceNotFoundException("User", id)`; create mặc định `status=ACTIVE`; password map vào `passwordHash` trong mapper (cơ chế hashing **chưa xác định**, không có BCrypt dependency); deactivate → `status=INACTIVE`; cache `users`.

### 3.2. Clan (+ Membership + Role per-clan)
- Repository:
  - `ClanRepository`: `findByCode(String)`, `existsByCode(String)`.
  - `ClanMembershipRepository`: `findByUserIdAndClanId`, `existsByUserIdAndClanId`, `findByClanId(clanId, Pageable)`, `findByClanIdAndStatus(clanId, status, Pageable)`, `findByUserId(userId)`.
  - `ClanRoleRepository`: `findByClanIdAndCode(Long, ClanRoleType)`, `findByClanId(Long)`, `existsByClanIdAndCode(Long, ClanRoleType)`.
  - `ClanCommitteeMembershipRepository`: `findByTermId(Long)`, `findByMemberId(Long)` — **đã tạo nhưng chưa có service/controller nào dùng**.
- Service `ClanService`: `createClan`, `getClanById`, `getAllClans(Pageable)`, `updateClan`, `deleteClan`, `addMember(clanId, userId)`, `assignRole(clanId, userId, AssignRoleRequest)`, `getMembers(clanId, status?, Pageable)`, `getRoles(clanId)`, `createRole(CreateClanRoleRequest)`.
- Controller `/api/v1/clans`: `POST /` → 201; `GET /{id}`; `GET /` (page 20, id desc); `PUT /{id}`; `DELETE /{id}` → 204; `POST /{id}/members/{userId}` → 201; `PUT /{id}/members/{userId}/role` → 200; `GET /{id}/members?status?&page&size`; `GET /{id}/roles` → 200 (trả List); `POST /{id}/roles` → 201 (controller tự `request.setClanId(id)` từ path variable — client không thể tạo role cho clan khác).
- DTO: `CreateClanRequest{name @NotBlank @Size(2..255), code? @Size(50), description? @Size(2000), avatarUrl?/coverUrl? @Size(512)}`; `UpdateClanRequest{name?, description?, avatarUrl?, coverUrl?}`; `AssignRoleRequest{roleId @NotNull}`; `CreateClanRoleRequest{clanId @NotNull, code @NotNull (enum ClanRoleType), name? @Size(2..255), description? @Size(2000)}`; `ClanResponse{id, name, code, description, avatarUrl, coverUrl}`; `ClanRoleResponse{id, clanId, name, code, description}`; `MembershipResponse{id, userId, clanId, roleId?, roleName?, status, joinedAt}`.
- Nghiệp vụ impl (`ClanServiceImpl`):
  - `createClan`: chỉ check trùng `code` khi client truyền code → `DuplicateResourceException("Clan code already exists: X")`.
  - `addMember`: clan + user phải tồn tại (404); `existsByUserIdAndClanId` → `DuplicateResourceException`; tạo membership `status=ACTIVE`, `joinedAt=now`, role chưa gán.
  - `assignRole`: membership phải tồn tại (404), role phải tồn tại (404), **check `role.clan.id == clanId` — lệch clan → `ValidationException("Role X does not belong to clan Y")`**.
  - `getMembers`/`getRoles`: check clan tồn tại trước (404).
  - `createRole`: clan phải tồn tại; `existsByClanIdAndCode` → `DuplicateResourceException`; service set clan + default `name = code.name()` nếu client bỏ trống.
  - Cache: mọi thao tác ghi evict `clans` (allEntries); `getClanById` `@Cacheable(clans, #id)`.

### 3.3. FamilyTree
- Repository `FamilyTreeRepository`: `findByClanId(Long, Pageable)`.
- Service: `createFamilyTree`, `getFamilyTreeById`, `getTreesByClan(clanId, Pageable)`, `deleteFamilyTree`.
- Controller `/api/v1/family-trees`: `POST /` → 201; `GET /{id}`; `GET /?clanId&page&size`; `DELETE /{id}` → 204.
- DTO: `CreateFamilyTreeRequest{clanId @NotNull, name @NotBlank @Size(2..255), description? @Size(2000), avatarUrl? @Size(512)}`; `FamilyTreeResponse{id, clanId, name, description, avatarUrl}`.
- Nghiệp vụ impl: clan không tồn tại → 404; cache `familyTrees`.

### 3.4. FamilyMember
- Repository `FamilyMemberRepository`: `findByFamilyTreeId(Long, Pageable)`.
- Service: `createMember`, `getMemberById`, `getMembersByTree(familyTreeId, Pageable)`, `deleteMember`.
- Controller `/api/v1/family-members`: `POST /` → 201; `GET /{id}`; `GET /?familyTreeId&page&size`; `DELETE /{id}` → 204.
- DTO: `CreateFamilyMemberRequest{familyTreeId @NotNull, fullName @NotBlank @Size(2..255), gender? (enum), dateOfBirth?/dateOfDeath? (LocalDate), biography? @Size(5000), hometown? @Size(255), avatarUrl? @Size(512), generationLevel?, userId?}`; `FamilyMemberResponse{id, familyTreeId, userId?, fullName, gender, dateOfBirth, dateOfDeath, biography, hometown, avatarUrl, generationLevel}`.
- Nghiệp vụ impl: tree/user không tồn tại → 404; **validate `dateOfDeath < dateOfBirth` → `ValidationException`**; có `userId` thì link User; cache `familyMembers`.

### 3.5. Invitation (hỗ trợ invitee đã đăng ký)
- Repository `InvitationRepository`: `findByInviteCode`, `existsByInviteCode`, `findByClanId(clanId, Pageable)`, `findByClanIdAndStatus(clanId, status, Pageable)`, `findByInviteeEmail(String)`, `findByInviteeId(Long)`.
- Service: `createInvitation`, `getInvitationById`, `getByInviteCode(String)`, `getInvitationsByClan(clanId, status?, Pageable)`, `acceptInvitation(code)`, `declineInvitation(code)`.
- Controller `/api/v1/invitations`: `POST /` → 201; `GET /{id}`; `GET /code/{code}`; `GET /?clanId&status?&page&size` (clanId bắt buộc); `POST /code/{code}/accept` → 200; `POST /code/{code}/decline` → 200.
- DTO: `CreateInvitationRequest{clanId @NotNull, inviterId @NotNull, inviteeEmail @NotBlank @Email @Size(255), inviteeId? Long (tùy chọn — tính năng mới)}`; `InvitationResponse{id, clanId, inviterId, inviteeEmail, inviteeId?, inviteCode, status, expiredAt}`.
- Nghiệp vụ impl (`InvitationServiceImpl`):
  - `createInvitation`: clan (404) + inviter (404) phải tồn tại; **nếu `inviteeId != null` mà user không tồn tại → `ResourceNotFoundException("Invitee user not found: {id}")` (404)**; `inviteeEmail` vẫn lưu làm fallback khi invitee null.
  - Invite code: 12 ký tự từ UUID (uppercase); nếu trùng (`existsByInviteCode`) throw `DuplicateResourceException("Failed to generate unique invite code, please retry")` — **không tự retry**.
  - Mặc định khi tạo: `status=PENDING`, `expiredAt = now + 7 ngày`.
  - `accept`/`decline`: tìm theo code (404); `assertPending`: status ≠ PENDING → `ValidationException("Invitation is no longer pending: X")`; quá `expiredAt` → set `EXPIRED`, save, throw `ValidationException("Invitation has expired: X")`.
  - Cache: ghi → evict `invitations`; `getInvitationById` `@Cacheable`.
  - **Chưa có**: tự tạo ClanMembership khi accept (accept chỉ đổi status), gửi email/thông báo, resend/cancel invitation.

### 3.6. MapStruct mappers (5 file, tất cả `componentModel = "spring"`)
| Mapper | Phương thức | Điểm chú ý |
|---|---|---|
| `UserMapper` | `toResponse(User)`, `toEntity(CreateUserRequest)` | `toEntity`: `passwordHash ← source password` (**copy thẳng, KHÔNG hash — plaintext vào DB**), ignore id + status + 17 collection |
| `ClanMapper` | `toResponse(Clan)`, `toEntity(CreateClanRequest)`, `toMembershipResponse(ClanMembership)` (map `user.id/clan.id/role.id/role.name`), `toRoleResponse(ClanRole)` (`clan.id`), `toRoleEntity(CreateClanRoleRequest)` (ignore id, clan, memberships) | |
| `FamilyTreeMapper` | `toResponse` (`clan.id`), `toEntity` (ignore id, clan, 3 collection) | |
| `FamilyMemberMapper` | `toResponse` (`familyTree.id`, `user.id`), `toEntity` (ignore id, familyTree, user, 7 collection) | |
| `InvitationMapper` | `toResponse` (`clan.id`, `inviter.id`, `invitee.id`), `toEntity` (ignore id, clan, inviter, invitee, inviteCode, status, expiredAt) | |


## 4. Hạ tầng dùng chung (exception, response, config)

### 4.1. Exception (7 file)
| Class | errorCode | HTTP | Ghi chú |
|---|---|---|---|
| `BusinessException` | `BUSINESS_ERROR` | 400 | Base; ctor 1 tham số (message) hoặc 3 tham số (errorCode, message, HttpStatus) |
| `ResourceNotFoundException` | `RESOURCE_NOT_FOUND` | 404 | 2 ctor: `(message)` và `(resource, id)` → "X not found: Y" |
| `DuplicateResourceException` | `DUPLICATE_RESOURCE` | 409 | |
| `AccessDeniedException` | `ACCESS_DENIED` | 403 | Custom, không phụ thuộc Spring Security |
| `ValidationException` | `VALIDATION_ERROR` | 400 | Cho validate thủ công trong service |
| `BadRequestException` | `BAD_REQUEST` | 400 | |
| `GlobalExceptionHandler` | — | — | `@RestControllerAdvice @Slf4j`: bắt `BusinessException` (trả status theo exception), `MethodArgumentNotValidException` (400 "Validation failed" + map field→message), `ConstraintViolationException` (400 tương tự), `Exception` fallback (500 "Internal server error"); luôn trả `ApiResponse` |

### 4.2. Response wrapper & phân trang
- `ApiResponse<T>{status:int, message, data:T, timestamp}` + `@JsonInclude(NON_NULL)`; factory: `success(data)`, `success(message, data)`, `error(status, message)`, `error(status, message, data)`.
- `PageResponse<T>{content, pageNumber, pageSize, totalElements, totalPages, last}`; factory `from(Page<T>)`, `from(Page<?>, List<T>)`.
- `ErrorResponse{errorCode, message, timestamp, path}` — đã định nghĩa nhưng controller hiện trả `ApiResponse` (ErrorResponse dành cho docs/logging parity).

### 4.3. Config
- `CacheConfig` (`@EnableCaching`): `ConcurrentMapCacheManager` với 5 cache: `users`, `clans`, `familyTrees`, `familyMembers`, `invitations` (in-memory, không TTL).
- `AsyncConfig` (`@EnableAsync`): bean `taskExecutor` = ThreadPoolTaskExecutor (core 5, max 10, queue 100, prefix `async-`).
- `WebConfig` CORS dev: `/**`, `allowedOriginPatterns("*")`, methods GET/POST/PUT/PATCH/DELETE/OPTIONS, headers `*`, `allowCredentials=false`, `maxAge=3600`; TODO trong code: thay bằng domain FE khi chốt.
- `VietLineageApplication`: `@SpringBootApplication @EnableCaching @EnableJpaAuditing`.
- **Security/Auth: chưa có gì** — không dependency, không SecurityConfig, không filter, không JWT, không session; mọi endpoint hiện public.

## 5. Test hiện có

5 test class (Mockito thuần, `@ExtendWith(MockitoExtension.class)`, mock Repository + Mapper), **không có** test controller, test repository, hay integration test (`@SpringBootTest`), không có Testcontainers:

| Test class | Số case | Danh sách test | Nội dung mock |
|---|---|---|---|
| `ClanServiceImplTest` | 3 | `createClan_success`, `createRole_success`, `assignRole_wrongClan_throws` | mock Clan/Role repository + mapper; case wrong-clan kiểm tra `ValidationException` khi role thuộc clan khác |
| `UserServiceImplTest` | 3 | `createUser_success`, `createUser_duplicateEmail_throws`, `getUserById_notFound_throws` | mock UserRepository + UserMapper |
| `InvitationServiceImplTest` | 3 | `acceptInvitation_success`, `createInvitation_withInviteeId_success`, `createInvitation_inviteeNotFound_throws` | case invitee-not-found khẳng định message chứa "Invitee user not found: 999" |
| `FamilyTreeServiceImplTest` | 1 | `createFamilyTree_success` | |
| `FamilyMemberServiceImplTest` | 1 | `createMember_success` | |

**Kết quả `mvn test` mới nhất (surefire-reports): 11 test, 0 failure, 0 error, 0 skipped** — Clan 3 (1.709s), FamilyMember 1, FamilyTree 1, Invitation 3, User 3.

## 6. ERD vs Code (`Untitled Diagram.drawio.xml`, có backup `.bak`)

- File ERD: `E:\SEP_490\Untitled Diagram.drawio.xml` (đã patch lần trước: sửa typo SUBSCRIPTION/SUBSCRIPTION_PROPERTY/SUBSCRIPTION_ORDER/ROLE→CLAN_ROLE, chuẩn hóa style node đỏ, thêm node CLAN_COMMITTEE_MEMBERSHIP, sửa cardinality CLAN→CLAN_MEMBERSHIP).
- Số node bảng: **36** — khớp 1-1 với 36 @Entity. Danh sách: ACCESS_CODE, ACCESS_LOG, AUDIT_LOG, CHANGE_PROPOSAL, CHANGE_REVIEW, CLAN, CLAN_COMMITTEE_MEMBERSHIP, CLAN_COMMITTEE_TERM, CLAN_MEMBERSHIP, CLAN_ROLE, CLAN_WEBSITE, DONATION, DUPLICATE_SUGGESTION, EVENT, FAMILY_MEMBER, FAMILY_RELATIONSHIP, FAMILY_TREE, INVITATION, LOCATION, MEDIA_ALBUM, MEDIA_ASSET, MODIFICATION_HISTORY, NOTIFICATION, NOTIFICATION_DELIVERY, NOTIFICATION_PREFERENCE, NOTIFICATION_RULE, POST, POST_PROPERTY, REPORT, RESTORATION_REQUEST, SECURITY_LOG, SOURCE_EVIDENCE, SUBSCRIPTION, SUBSCRIPTION_ORDER, SUBSCRIPTION_PROPERTY, USER.
- Số cạnh FK: **49** (`edge="1"`).
- **Chênh lệch code vs ERD (cần bổ sung cạnh — việc của chủ dự án, báo cáo chỉ liệt kê)**:
  1. Node `CLAN_COMMITTEE_MEMBERSHIP` **chưa có cạnh nào**; theo code cần 2 cạnh: `TERM → CCM` (term_id) và `USER → CCM` (member_id).
  2. Chưa có cạnh `CLAN → CLAN_ROLE` (code: `ClanRole.clan_id` NOT NULL per-clan).
  3. Chưa có cạnh `CLAN → DONATION` (code: `Donation.clan_id` NOT NULL).
  4. Chưa có cạnh thứ hai `USER → INVITATION` cho `invitee_id` (hiện chỉ có cạnh inviter).
  5. Vẫn còn 4 cạnh style đỏ `strokeColor=#CC0000` cần rà lại: `CLAN→TERM`, `TERM→USER`, `DONATION→EVENT`, `USER→DONATION`.
- Giới hạn: ERD không chứa thông tin cột/constraint nên không đối chiếu được unique key (`uk_*`); các cạnh hiện có không phản ánh nullability của FK.

## 7. Phạm vi đã dựng khung nhưng chưa có slice (28 entity)

8/36 entity đã được code nghiệp vụ chạm tới (User, Clan, ClanMembership, ClanRole, FamilyTree, FamilyMember, Invitation; ClanCommitteeMembership chỉ mới có repository). 28 entity còn lại mới chỉ có entity (+ một phần ERD):

**Nhóm quan hệ gia phả:** `FamilyRelationship` (quan hệ có hướng giữa 2 member + RelationshipType), `SourceEvidence` (minh chứng của member), `ChangeProposal` (đề xuất sửa tree, payloadJson), `ChangeReview` (duyệt proposal), `ModificationHistory` (log old/new value), `DuplicateSuggestion` (gợi ý trùng lặp + confidenceScore).

**Nhóm clan hoạt động:** `Event` (sự kiện clan, M-N media), `Location` (địa điểm clan), `MediaAlbum`/`MediaAsset` (thư viện media), `Donation` (ủng hộ clan/event), `ClanCommitteeTerm` (nhiệm kỳ hội đồng — chưa có service dù repo ClanCommitteeMembership đã có).

**Nhóm website clan:** `ClanWebsite` (website 1-1 clan), `Post` (bài viết), `PostProperty` (metadata KV), `AccessCode` (mã truy cập), `AccessLog` (log truy cập).

**Nhóm thông báo:** `Notification`, `NotificationDelivery`, `NotificationPreference`, `NotificationRule`.

**Nhóm thanh toán:** `Subscription`, `SubscriptionOrder`, `SubscriptionProperty`.

**Nhóm nền tảng:** `Report` (tố cáo), `AuditLog`, `SecurityLog`, `RestorationRequest` (phục chế ảnh).

## 8. Tồn đọng, rủi ro & đề xuất ưu tiên

### 8.1. Trạng thái các tồn đọng đã biết
| Mục | Trạng thái tại 2026-09-16 |
|---|---|
| Audit field (`BaseEntity` 36/36 + `@EnableJpaAuditing`; xóa `createdAt` trùng ở AuditLog/ModificationHistory/SecurityLog) | **DONE** (chưa verify runtime trên Postgres thật — chỉ compile + unit test mock) |
| Unique `ClanCommitteeMembership (term_id, member_id)` | **DONE** ở entity; chưa verify DB thật |
| Unique `ClanMembership (user_id, clan_id)` | **DONE** ở entity; chưa verify DB thật |
| `ClanRole` per-clan + unique `(clan_id, code)` + API `GET/POST /{id}/roles` + check clan khi assignRole | **DONE** (có unit test) |
| Invitation hỗ trợ `inviteeId` (invitee đã đăng ký) | **DONE** (có unit test) |
| ERD: fix typo, thêm node CCM, chuẩn hóa style, cardinality | **DONE** (đã patch, còn `.bak`) |
| ERD: bổ sung cạnh FK còn thiếu (CCM ×2, CLAN→CLAN_ROLE, CLAN→DONATION, USER-invitee→INVITATION) | **PENDING — chủ dự án tự làm** |
| Migration tool (Flyway/Liquibase) | **CHƯA LÀM** — khuyến nghị (đã trao đổi): giữ `ddl-auto=update` cho H2 dev; thêm Flyway trước khi deploy Postgres thật, baseline từ schema Hibernate sinh ra rồi chuyển `validate` |
| 17 enum còn nằm chung `entity/` | **CHƯA LÀM** — chưa tách package |
| CORS dev permissive (`allowedOriginPatterns="*"`) | **CHƯA LÀM** — chờ domain FE |
| Security/Auth (JWT/session/filter) | **CHƯA LÀM** — 0 file/dependency, mọi endpoint public; `passwordHash` đang lưu **plaintext** |
| `@Index` cho FK / cột lọc | **CHƯA LÀM** — 0 index |
| Test controller/repository/integration | **CHƯA LÀM** — chỉ 11 unit test service-mock |

### 8.2. Rủi ro nổi bật (đọc trực tiếp từ code)
1. **Password plaintext** — `UserMapper.toEntity` copy thẳng `password → passwordHash`; cần hash (BCrypt/Argon2) trước khi có login/JWT.
2. **Postgres profile `ddl-auto=validate` nhưng chưa có schema/script nào** — chạy profile `postgres` sẽ fail nếu không tự tạo schema bằng tay.
3. **Cache in-memory không TTL + evict allEntries** — chấp nhận được cho dev; sẽ không đúng khi scale nhiều instance.
4. **Accept invitation chưa tự tạo ClanMembership** — luồng mời chưa khép vòng nghiệp vụ.
5. **Bảng `subscription_order` số ít** — lệch convention; nên đổi trước khi có dữ liệu thật.

### 8.3. Đề xuất thứ tự ưu tiên (đề xuất, chưa thực hiện)
1. Hash password + dựng khung Security (JWT) — tiền điều kiện của mọi API.
2. Flyway V1 baseline + giữ `validate` cho profile Postgres.
3. Bổ sung ERD edges còn thiếu (task của chủ dự án).
4. Slice kế tiếp theo giá trị nghiệp vụ: FamilyRelationship → Event/Location → ChangeProposal/ChangeReview → MediaAlbum/MediaAsset → Notification → Subscription/Donation.
5. Bổ sung `@Index` cho FK của từng slice khi vào vận hành thật.

---

*Hết báo cáo — chỉ đọc, không có thay đổi nào đối với source code trong phiên này.*








