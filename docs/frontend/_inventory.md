# VietLineage — Kiểm kê API (Inventory)

> Ngày tạo: 2026-10-19. Cập nhật Donation/SePay và kiểm kê độ phủ ngày 2026-11-11.
> Nguồn sự thật duy nhất: `src/main/java/com/company/project/**`.
> Cập nhật 2026-12-05: các dòng API `genealogy-link-requests` và tham số `linkedClanId` bên dưới là lịch sử; BE đã gỡ cơ chế `ClanSharingGrant`. Dùng `tree-navigation-links` cho điều hướng cây.
> Cập nhật 2026-11-14: gỡ 7 endpoint mã mời GLK (mục 226–232); dùng luồng `tree-navigation-links` cho điều hướng cây.
> Cập nhật16/11 sau hợp nhất Git và Sandbox payment: bảng dưới có 259 dòng endpoint (đã gỡ 7 GLK); source có 307 annotation HTTP mapping, Donation51 và Event Finance22. Bảng chưa bao phủ đầy đủ các API mới của Git; không dùng số thứ tự dòng làm tổng endpoint.

## Bảng tổng hợp endpoint

| # | Module | Controller | HTTP | Path đầy đủ | Cần đăng nhập? | Quyền / vai trò | Request DTO | Response DTO |
|---|--------|-----------|------|-------------|----------------|-----------------|-------------|-------------|
| 1 | common | HealthController | GET | `/api/v1/health` | Không | permitAll (SecurityConfig:62) | — | `Map<String,Object>` |
| 2 | auth | AuthController | POST | `/api/v1/auth/register` | Không | permitAll (SecurityConfig:52) | `CreateUserRequest` | `ApiResponse<UserResponse>` |
| 3 | auth | AuthController | POST | `/api/v1/auth/login` | Không | permitAll (SecurityConfig:53) | `LoginRequest` | `ApiResponse<LoginResponse>` |
| 4 | auth | AuthController | POST | `/api/v1/auth/google` | Không | permitAll (SecurityConfig:54) | `GoogleLoginRequest` | `ApiResponse<LoginResponse>` |
| 5 | auth | AuthController | POST | `/api/v1/auth/refresh` | Không | permitAll (SecurityConfig:55) | `RefreshRequest` | `ApiResponse<RefreshResponse>` |
| 6 | auth | AuthController | POST | `/api/v1/auth/logout` | Không | permitAll (SecurityConfig:56) | `RefreshRequest` | `ApiResponse<Void>` |
| 7 | auth | AuthController | POST | `/api/v1/auth/forgot-password` | Không | permitAll (SecurityConfig:57) | `ForgotPasswordRequest` | `ApiResponse<Void>` |
| 8 | auth | AuthController | POST | `/api/v1/auth/verify-reset-otp` | Không | permitAll (SecurityConfig:58) | `VerifyResetOtpRequest` | `ApiResponse<VerifyResetOtpResponse>` |
| 9 | auth | AuthController | POST | `/api/v1/auth/reset-password` | Không | permitAll (SecurityConfig:59) | `ResetPasswordRequest` | `ApiResponse<Void>` |
| 10 | auth | AuthController | POST | `/api/v1/auth/verify-email` | Không | permitAll (SecurityConfig:60) | `VerifyEmailRequest` | `ApiResponse<Void>` |
| 11 | auth | AuthController | POST | `/api/v1/auth/resend-verification-otp` | Không | permitAll (SecurityConfig:61) | `ResendVerificationOtpRequest` | `ApiResponse<Void>` |
| 12 | auth | PhoneVerificationController | POST | `/api/v1/users/me/phone/otp` | Có | JWT (anyRequest().authenticated()) | `SendPhoneOtpRequest` | `ApiResponse<Void>` |
| 13 | auth | PhoneVerificationController | POST | `/api/v1/users/me/phone/verify` | Có | JWT | `VerifyPhoneOtpRequest` | `ApiResponse<Void>` |
| 14 | user | UserController | POST | `/api/v1/users` | Có | JWT | `CreateUserRequest` | `ApiResponse<UserResponse>` |
| 15 | user | UserController | GET | `/api/v1/users/me` | Có | JWT | — | `ApiResponse<UserResponse>` |
| 16 | user | UserController | PATCH | `/api/v1/users/me` | Có | JWT | `JsonNode` → `UpdateMyProfileRequest` | `ApiResponse<UserResponse>` |
| 17 | user | UserController | PUT | `/api/v1/users/me/password` | Có | JWT | `ChangePasswordRequest` | `ApiResponse<Void>` |
| 18 | user | UserController | GET | `/api/v1/users/{id}` | Có | JWT (chỉ chính mình) | — | `ApiResponse<UserResponse>` |
| 19 | user | UserController | GET | `/api/v1/users` | Có | Luôn 403 | — | 403 |
| 20 | user | UserController | PUT | `/api/v1/users/{id}` | Có | JWT (chỉ chính mình) | `UpdateUserRequest` | `ApiResponse<UserResponse>` |
| 21 | user | UserController | DELETE | `/api/v1/users/{id}` | Có | JWT (chỉ chính mình) | — | 204 No Content |
| 22 | clan | ClanController | POST | `/api/v1/clans` | Có | JWT | `CreateClanRequest` | `ApiResponse<ClanResponse>` |
| 23 | clan | ClanController | GET | `/api/v1/clans/{id}` | Có | JWT | — | `ApiResponse<ClanResponse>` |
| 24 | clan | ClanController | GET | `/api/v1/clans` | Có | JWT | — | `ApiResponse<PageResponse<ClanResponse>>` |
| 25 | clan | ClanController | PUT | `/api/v1/clans/{id}` | Có | JWT | `UpdateClanRequest` | `ApiResponse<ClanResponse>` |
| 26 | clan | ClanController | DELETE | `/api/v1/clans/{id}` | Có | JWT | — | 204 No Content |
| 27 | clan | ClanController | POST | `/api/v1/clans/{id}/members` | Có | JWT | `AddClanMemberRequest` | `ApiResponse<MembershipResponse>` |
| 28 | clan | ClanController | GET | `/api/v1/clans/{id}/member-candidates` | Có | JWT | query: email | `ApiResponse<ClanMemberCandidateResponse>` |
| 29 | clan | ClanController | PUT | `/api/v1/clans/{id}/members/{userId}/role` | Có | JWT | `AssignRoleRequest` | `ApiResponse<MembershipResponse>` |
| 30 | clan | ClanController | GET | `/api/v1/clans/{id}/members` | Có | JWT | query: status, page, size | `ApiResponse<PageResponse<MembershipResponse>>` |
| 31 | clan | ClanController | GET | `/api/v1/clans/{id}/roles` | Có | JWT | — | `ApiResponse<List<ClanRoleResponse>>` |
| 32 | clan | ClanController | POST | `/api/v1/clans/{id}/roles` | Có | JWT | `CreateClanRoleRequest` | `ApiResponse<ClanRoleResponse>` |
| 33 | invitation | InvitationController | POST | `/api/v1/invitations` | Có | JWT | `CreateInvitationRequest` | `ApiResponse<InvitationResponse>` |
| 34 | invitation | InvitationController | GET | `/api/v1/invitations/{id}` | Có | JWT | — | `ApiResponse<InvitationResponse>` |
| 35 | invitation | InvitationController | GET | `/api/v1/invitations/code/{code}` | Có | JWT | — | `ApiResponse<InvitationResponse>` |
| 36 | invitation | InvitationController | GET | `/api/v1/invitations` | Có | JWT | query: clanId, status, page, size | `ApiResponse<PageResponse<InvitationResponse>>` |
| 37 | invitation | InvitationController | POST | `/api/v1/invitations/code/{code}/accept` | Có | JWT | — | `ApiResponse<InvitationResponse>` |
| 38 | invitation | InvitationController | POST | `/api/v1/invitations/code/{code}/decline` | Có | JWT | — | `ApiResponse<InvitationResponse>` |
| 38a | invitation | InvitationController | GET | `/api/v1/invitations/me` | Có | Tài khoản nhận lời mời | query: status, page, size | `ApiResponse<PageResponse<InvitationResponse>>` |
| 39 | storage | StorageController | POST | `/api/v1/storage/presigned-upload-url` | Có | JWT | `PresignedUploadRequest` | `ApiResponse<PresignedUploadResponse>` |
| 40 | location | LocationController | GET | `/api/v1/clans/{clanId}/locations` | Có | JWT (member/owner) | query: page, size, type | `ApiResponse<PageResponse<LocationResponse>>` |
| 41 | location | LocationController | GET | `/api/v1/clans/{clanId}/locations/{locationId}` | Có | JWT (member/owner) | — | `ApiResponse<LocationResponse>` |
| 42 | location | LocationController | POST | `/api/v1/clans/{clanId}/locations` | Có | JWT (owner) | `JsonNode` → `CreateLocationRequest` | `ApiResponse<LocationResponse>` |
| 43 | location | LocationController | PATCH | `/api/v1/clans/{clanId}/locations/{locationId}` | Có | JWT (owner) | `JsonNode` → `UpdateLocationRequest` | `ApiResponse<LocationResponse>` |
| 44 | location | LocationController | DELETE | `/api/v1/clans/{clanId}/locations/{locationId}` | Có | JWT (owner) | — | 204 No Content |
| 45 | geocoding | GoongMapsController | GET | `/api/v1/maps/places/autocomplete` | Có | JWT | query: input, latitude, longitude, limit | `ApiResponse<List<GoongSuggestionResponse>>` |
| 46 | geocoding | GoongMapsController | GET | `/api/v1/maps/places/detail` | Có | JWT | query: placeId | `ApiResponse<GoongPlaceResponse>` |
| 47 | geocoding | GoongMapsController | GET | `/api/v1/maps/geocode` | Có | JWT | query: address | `ApiResponse<List<GoongPlaceResponse>>` |
| 48 | geocoding | GoongMapsController | GET | `/api/v1/maps/reverse-geocode` | Có | JWT | query: latitude, longitude | `ApiResponse<List<GoongPlaceResponse>>` |
| 49 | familytree | FamilyTreeController | POST | `/api/v1/family-trees` | Có | JWT | `CreateFamilyTreeRequest` | `ApiResponse<FamilyTreeResponse>` |
| 50 | familytree | FamilyTreeController | GET | `/api/v1/family-trees/{id}` | Có | JWT | — | `ApiResponse<FamilyTreeResponse>` |
| 51 | familytree | FamilyTreeController | GET | `/api/v1/family-trees` | Có | JWT | query: clanId, page, size | `ApiResponse<PageResponse<FamilyTreeResponse>>` |
| 52 | familytree | FamilyTreeController | DELETE | `/api/v1/family-trees/{id}` | Có | JWT | — | 204 No Content |
| 53 | familytree | FamilyTreeController | PATCH | `/api/v1/family-trees/{id}/settings` | Có | JWT | `TreeSettingsRequest` | `ApiResponse<FamilyTreeResponse>` |
| 54 | familytree | FamilyMemberController | POST | `/api/v1/family-members` | Có | JWT | `CreateFamilyMemberRequest` | `ApiResponse<FamilyMemberResponse>` |
| 55 | familytree | FamilyMemberController | GET | `/api/v1/family-members/{id}` | Có | JWT | — | `ApiResponse<FamilyMemberResponse>` |
| 56 | familytree | FamilyMemberController | GET | `/api/v1/family-members` | Có | JWT | query: familyTreeId, page, size | `ApiResponse<PageResponse<FamilyMemberResponse>>` |
| 57 | familytree | FamilyMemberController | PATCH | `/api/v1/family-members/{id}` | Có | JWT | `JsonNode` → `UpdateFamilyMemberRequest` | `ApiResponse<FamilyMemberResponse>` |
| 58 | familytree | FamilyMemberController | DELETE | `/api/v1/family-members/{id}` | Có | JWT | — | 204 No Content |
| 59 | familytree | FamilyRelationshipController | POST | `/api/v1/family-trees/{treeId}/relationships` | Có | JWT | `CreateFamilyRelationshipRequest` | `ApiResponse<FamilyRelationshipResponse>` |
| 60 | familytree | FamilyRelationshipController | PATCH | `/api/v1/family-trees/{treeId}/relationships/{id}` | Có | JWT | `JsonNode` | `ApiResponse<FamilyRelationshipResponse>` |
| 61 | familytree | FamilyRelationshipController | GET | `/api/v1/family-trees/{treeId}/relationships/{id}` | Có | JWT | — | `ApiResponse<FamilyRelationshipResponse>` |
| 62 | familytree | FamilyRelationshipController | GET | `/api/v1/family-trees/{treeId}/relationships` | Có | JWT | query: page, size | `ApiResponse<PageResponse<FamilyRelationshipResponse>>` |
| 63 | familytree | FamilyMemberSearchController | GET | `/api/v1/family-trees/{treeId}/members/search` | Có | JWT | query: q, page, size, gender, lifeStatus… | `ApiResponse<MemberSearchPage>` |
| 64 | familytree | FamilyMemberSearchController | GET | `/api/v1/family-trees/{treeId}/members/suggestions` | Có | JWT | query: q, limit | `ApiResponse<List<MemberSearchResponse>>` |
| 65 | familytree | KinshipController | GET | `/api/v1/family-trees/{treeId}/kinship` | Có | JWT | query: fromMemberId, toMemberId, maxDepth… | `ApiResponse<KinshipResponse>` |
| 66 | familytree | FamilyGraphController | GET | `/api/v1/family-trees/{treeId}/graph` | Có | JWT | query: focusMemberId, direction, depth… | `ApiResponse<FamilyGraphResponse>` |
| 67 | familytree | MemberAccountLinkController | GET | `/api/v1/family-trees/{treeId}/account-links` | Có | JWT | query: page, size | `ApiResponse<PageResponse<AccountLinkResponse>>` |
| 68 | familytree | MemberAccountLinkController | POST | `/api/v1/family-trees/{treeId}/account-links` | Có | JWT | `AccountLinkRequest` | `ApiResponse<AccountLinkResponse>` |
| 69 | familytree | MemberAccountLinkController | GET | `/api/v1/family-trees/{treeId}/account-links/{id}` | Có | JWT | — | `ApiResponse<AccountLinkResponse>` |
| 70 | familytree | MemberAccountLinkController | POST | `/api/v1/family-trees/{treeId}/account-links/{id}/confirm` | Có | JWT | `ExpectedVersionRequest` | `ApiResponse<AccountLinkResponse>` |
| 71 | familytree | MemberAccountLinkController | POST | `/api/v1/family-trees/{treeId}/account-links/{id}/revoke` | Có | JWT | `ExpectedVersionRequest` | `ApiResponse<AccountLinkResponse>` |
| 72 | familytree | MemberDuplicateController | GET | `/api/v1/family-trees/{treeId}/members/{memberId}/duplicate-candidates` | Có | JWT | query: limit | `ApiResponse<MemberDuplicateCandidatesResponse>` |
| 73 | familytree | DuplicateReviewController | GET | `/api/v1/family-trees/{treeId}/duplicate-reviews/preview` | Có | JWT | query: memberAId, memberBId | `ApiResponse<DuplicateReviewPreviewResponse>` |
| 74 | familytree | DuplicateReviewController | POST | `/api/v1/family-trees/{treeId}/duplicate-reviews` | Có | JWT | raw JSON body | `ResponseEntity<ApiResponse<DuplicateReviewResponse>>` |
| 75 | familytree | DuplicateReviewController | GET | `/api/v1/family-trees/{treeId}/duplicate-reviews` | Có | JWT | query: status, page, size | `ApiResponse<PageResponse<DuplicateReviewResponse>>` |
| 76 | familytree | MemberLifecycleController | POST | `/api/v1/family-trees/{treeId}/members/{id}/archive` | Có | JWT | `ExpectedVersionRequest` | `ApiResponse<FamilyMemberResponse>` |
| 77 | familytree | MemberLifecycleController | POST | `/api/v1/family-trees/{treeId}/members/{id}/restore` | Có | JWT | `ExpectedVersionRequest` | `ApiResponse<FamilyMemberResponse>` |
| 78 | familytree | MemberLifecycleController | GET | `/api/v1/family-trees/{treeId}/merge-preview` | Có | JWT | query: sourceMemberId, targetMemberId, preferSourceFields | `ApiResponse<MemberMergePreviewResponse>` |
| 79 | familytree | MemberLifecycleController | POST | `/api/v1/family-trees/{treeId}/merge` | Có | JWT | `MemberMergeRequest` | `ApiResponse<MemberMergeResponse>` |
| 80 | familytree | MemberLifecycleController | GET | `/api/v1/family-trees/{treeId}/merge-records/{id}` | Có | JWT | — | `ApiResponse<JsonNode>` |
| 81 | familytree | MemberPrivacyController | POST | `/api/v1/family-trees/{treeId}/privacy-requests` | Có | JWT | `MemberPrivacyRequestBody` | `ApiResponse<PrivacyRequestResponse>` |
| 82 | familytree | MemberPrivacyController | GET | `/api/v1/family-trees/{treeId}/privacy-requests/{id}` | Có | JWT | — | `ApiResponse<PrivacyRequestResponse>` |
| 83 | familytree | MemberPrivacyController | GET | `/api/v1/family-trees/{treeId}/privacy-requests` | Có | JWT | query: page, size | `ApiResponse<PageResponse<PrivacyRequestResponse>>` |
| 84 | familytree | MemberPrivacyController | POST | `/api/v1/family-trees/{treeId}/privacy-requests/{id}/process` | Có | JWT | `PrivacyProcessRequest` | `ApiResponse<PrivacyRequestResponse>` |
| 85 | familytree | SiblingOrderController | POST | `/api/v1/family-trees/{treeId}/sibling-orders` | Có | JWT | `SiblingOrderRequest` | `ApiResponse<SiblingOrderResponse>` |
| 86 | familytree | SiblingOrderController | GET | `/api/v1/family-trees/{treeId}/sibling-orders` | Có | JWT | query: page, size | `ApiResponse<PageResponse<SiblingOrderResponse>>` |
| 87 | familytree | SiblingOrderController | DELETE | `/api/v1/family-trees/{treeId}/sibling-orders/{id}` | Có | JWT | query: expectedVersion | 204 No Content |
| 88 | familytree | SourceEvidenceController | POST | `/api/v1/family-trees/{treeId}/evidence` | Có | JWT | `EvidenceRequest` | `ApiResponse<EvidenceResponse>` |
| 89 | familytree | SourceEvidenceController | PUT | `/api/v1/family-trees/{treeId}/evidence/{id}` | Có | JWT | `EvidenceRequest` | `ApiResponse<EvidenceResponse>` |
| 90 | familytree | SourceEvidenceController | GET | `/api/v1/family-trees/{treeId}/evidence/{id}` | Có | JWT | — | `ApiResponse<EvidenceResponse>` |
| 91 | familytree | SourceEvidenceController | GET | `/api/v1/family-trees/{treeId}/evidence` | Có | JWT | query: memberId, page, size | `ApiResponse<PageResponse<EvidenceResponse>>` |
| 92 | familytree | SourceEvidenceController | POST | `/api/v1/family-trees/{treeId}/evidence/{id}/upload-url` | Có | JWT | `EvidenceUploadRequest` | `ApiResponse<EvidenceFileResponse>` |
| 93 | familytree | SourceEvidenceController | POST | `/api/v1/family-trees/{treeId}/evidence/{id}/verify-file` | Có | JWT | `ExpectedVersionRequest` | `ApiResponse<EvidenceResponse>` |
| 94 | familytree | SourceEvidenceController | GET | `/api/v1/family-trees/{treeId}/evidence/{id}/download-url` | Có | JWT | — | `ApiResponse<EvidenceFileResponse>` |
| 95 | familytree | ChangeProposalController | POST | `/api/v1/family-trees/{treeId}/proposals` | Có | JWT | `ProposalRequest` | `ApiResponse<ProposalResponse>` |
| 96 | familytree | ChangeProposalController | GET | `/api/v1/family-trees/{treeId}/proposals/{id}` | Có | JWT | — | `ApiResponse<ProposalResponse>` |
| 97 | familytree | ChangeProposalController | GET | `/api/v1/family-trees/{treeId}/proposals` | Có | JWT | query: page, size | `ApiResponse<PageResponse<ProposalResponse>>` |
| 98 | familytree | ChangeProposalController | POST | `/api/v1/family-trees/{treeId}/proposals/{id}/review` | Có | JWT | `ProposalReviewRequest` | `ApiResponse<ProposalResponse>` |
| 99 | familytree | ChangeProposalController | GET | `/api/v1/family-trees/{treeId}/history` | Có | JWT | query: page, size | `ApiResponse<PageResponse<GenealogyHistoryResponse>>` |
| 100 | event | EventController | POST | `/api/v1/clans/{clanId}/events` | Có | JWT | `JsonNode` → `CreateEventRequest` | `ApiResponse<EventResponse>` |
| 101 | event | EventController | GET | `/api/v1/clans/{clanId}/events` | Có | JWT | query (via EventListRequest) | `ApiResponse<PageResponse<EventSummaryResponse>>` |
| 102 | event | EventController | GET | `/api/v1/clans/{clanId}/events/{eventId}` | Có | JWT | — | `ApiResponse<EventResponse>` |
| 103 | event | EventController | PATCH | `/api/v1/clans/{clanId}/events/{eventId}` | Có | JWT | `JsonNode` → `UpdateEventRequest` | `ApiResponse<EventResponse>` |
| 104 | event | EventController | POST | `/api/v1/clans/{clanId}/events/{eventId}/publish` | Có | JWT | `JsonNode` → `EventVersionRequest` | `ApiResponse<EventResponse>` |
| 105 | event | EventController | POST | `/api/v1/clans/{clanId}/events/{eventId}/cancel` | Có | JWT | `JsonNode` → `EventVersionRequest` | `ApiResponse<EventResponse>` |
| 106 | event | EventController | DELETE | `/api/v1/clans/{clanId}/events/{eventId}` | Có | JWT | query: expectedVersion | 204 No Content |
| 107 | event | AnniversaryController | GET | `/api/v1/clans/{clanId}/members/{memberId}/anniversaries` | Có | JWT | query: year | `ApiResponse<AnniversaryPreviewResponse>` |
| 108 | event | AnniversaryController | POST | `/api/v1/clans/{clanId}/members/{memberId}/anniversaries` | Có | JWT | `JsonNode` → `GenerateAnniversaryRequest` | `ApiResponse<List<EventResponse>>` |
| 109 | event | EventMediaController | POST | `/api/v1/clans/{clanId}/events/{eventId}/media/uploads` | Có | JWT | `JsonNode` → `EventMediaUploadRequest` | `ApiResponse<EventMediaUploadResponse>` |
| 110 | event | EventMediaController | POST | `/api/v1/clans/{clanId}/events/{eventId}/media/uploads/{uploadId}/finalize` | Có | JWT | `JsonNode` → `EventVersionRequest` | `ApiResponse<EventMediaChangeResponse>` |
| 111 | event | EventMediaController | GET | `/api/v1/clans/{clanId}/events/{eventId}/media` | Có | JWT | query: page, size | `ApiResponse<PageResponse<EventMediaResponse>>` |
| 112 | event | EventMediaController | POST | `/api/v1/clans/{clanId}/events/{eventId}/media/{assetId}` | Có | JWT | `JsonNode` → `EventVersionRequest` | `ApiResponse<EventMediaChangeResponse>` |
| 113 | event | EventMediaController | DELETE | `/api/v1/clans/{clanId}/events/{eventId}/media/{assetId}` | Có | JWT | query: expectedVersion | 204 No Content |
| 114 | event | EventMediaController | GET | `/api/v1/clans/{clanId}/events/{eventId}/media/{assetId}/download` | Có | JWT | — | `ApiResponse<PrivateMediaFileResponse>` |
| 115 | notification | EventNotificationController | GET | `/api/v1/notifications/preferences` | Có | JWT | — | `ApiResponse<List<NotificationPreferenceResponse>>` |
| 116 | notification | EventNotificationController | PUT | `/api/v1/notifications/preferences/{eventType}` | Có | JWT | `JsonNode` → `NotificationPreferenceRequest` | `ApiResponse<NotificationPreferenceResponse>` |
| 117 | notification | EventNotificationController | GET | `/api/v1/notifications` | Có | JWT | query: page, size | `ApiResponse<PageResponse<EventNotificationResponse>>` |
| 118 | notification | EventNotificationController | POST | `/api/v1/notifications/{notificationId}/read` | Có | JWT | — | 204 No Content |
| 119 | notification | ReminderRuleController | GET | `/api/v1/clans/{clanId}/events/{eventId}/notification-rules` | Có | JWT | — | `ApiResponse<List<ReminderRuleResponse>>` |
| 120 | notification | ReminderRuleController | POST | `/api/v1/clans/{clanId}/events/{eventId}/notification-rules` | Có | JWT | `JsonNode` → `ReminderRuleRequest` | `ApiResponse<ReminderRuleResponse>` |
| 121 | notification | ReminderRuleController | PUT | `/api/v1/clans/{clanId}/events/{eventId}/notification-rules/{ruleId}` | Có | JWT | `JsonNode` → `ReminderRuleRequest` | `ApiResponse<ReminderRuleResponse>` |
| 122 | moderation | ReportController | POST | `/api/v1/clans/{clanId}/reports` | Có | JWT | raw JSON → `CreateReportRequest` | `ResponseEntity<ApiResponse<ReportReceiptResponse>>` |
| 123 | moderation | ReportController | GET | `/api/v1/reports/me` | Có | JWT | query: page, size, status | `ApiResponse<PageResponse<ReportReceiptResponse>>` |
| 124 | moderation | ReportController | GET | `/api/v1/reports/me/{reportId}` | Có | JWT | — | `ApiResponse<ReportDetailResponse>` |
| 125 | moderation | ReportController | GET | `/api/v1/clans/{clanId}/reports` | Có | JWT (owner) | query: page, size, status | `ApiResponse<PageResponse<ReportQueueResponse>>` |
| 126 | moderation | ReportController | GET | `/api/v1/clans/{clanId}/reports/{reportId}` | Có | JWT (owner) | — | `ApiResponse<ReportDetailResponse>` |
| 127 | moderation | ReportController | GET | `/api/v1/clans/{clanId}/reports/{reportId}/history` | Có | JWT (owner) | — | `ApiResponse<List<ReportHistoryResponse>>` |
| 128 | moderation | ReportController | POST | `/api/v1/clans/{clanId}/reports/{reportId}/start-review` | Có | JWT (owner) | raw JSON → `StartReportReviewRequest` | `ApiResponse<ReportReceiptResponse>` |
| 129 | moderation | ReportController | POST | `/api/v1/clans/{clanId}/reports/{reportId}/conclusion` | Có | JWT (owner) | raw JSON → `ConcludeReportRequest` | `ApiResponse<ReportReceiptResponse>` |
| 130 | donation | DonationConfigurationController | POST | `/api/v1/clans/{clanId}/fund-accounts` | Có | JWT | raw JSON → `FundAccountRequest` | `ApiResponse<FundAccountResponse>` |
| 131 | donation | DonationConfigurationController | PATCH | `/api/v1/clans/{clanId}/fund-accounts/{id}` | Có | JWT | raw JSON → `FundAccountRequest` | `ApiResponse<FundAccountResponse>` |
| 132 | donation | DonationConfigurationController | GET | `/api/v1/clans/{clanId}/fund-accounts` | Có | JWT | query: page, size | `ApiResponse<PageResponse<FundAccountResponse>>` |
| 133 | donation | DonationConfigurationController | POST | `/api/v1/clans/{clanId}/donation-campaigns` | Có | JWT | raw JSON → `CampaignRequest` | `ApiResponse<DonationCampaignResponse>` |
| 134 | donation | DonationConfigurationController | PATCH | `/api/v1/clans/{clanId}/donation-campaigns/{id}` | Có | JWT | raw JSON → `CampaignRequest` | `ApiResponse<DonationCampaignResponse>` |
| 135 | donation | DonationConfigurationController | GET | `/api/v1/clans/{clanId}/donation-campaigns` | Có | JWT | query: page, size, status | `ApiResponse<PageResponse<DonationCampaignResponse>>` |
| 136 | donation | DonationConfigurationController | GET | `/api/v1/clans/{clanId}/donation-campaigns/{id}` | Có | JWT | — | `ApiResponse<DonationCampaignResponse>` |
| 137 | donation | DonationConfigurationController | POST | `/api/v1/clans/{clanId}/donation-campaigns/{id}/open` | Có | JWT | raw JSON → `CampaignCommandRequest` | `ApiResponse<DonationCampaignResponse>` |
| 138 | donation | DonationConfigurationController | POST | `/api/v1/clans/{clanId}/donation-campaigns/{id}/close` | Có | JWT | raw JSON → `CampaignCommandRequest` | `ApiResponse<DonationCampaignResponse>` |
| 139 | donation | DonationConfigurationController | POST | `/api/v1/clans/{clanId}/donation-campaigns/{id}/cancel` | Có | JWT | raw JSON → `CampaignCommandRequest` | `ApiResponse<DonationCampaignResponse>` |
| 140 | donation | DonationFinancialController | POST | `/api/v1/clans/{clanId}/donation-campaigns/{campaignId}/donations` | Có | JWT | raw JSON → `DonationFinancialRequest` | `ApiResponse<DonationCommandResponse>` |
| 141 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/reviews` | Có | JWT | raw JSON → `DonationFinancialRequest` | `ApiResponse<DonationCommandResponse>` |
| 142 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/refund-requests` | Có | JWT | raw JSON → `DonationFinancialRequest` | `ApiResponse<DonationCommandResponse>` |
| 143 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/refund-requests/{child}/review` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 144 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/refund-requests/{child}/withdraw` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 145 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/refund-requests/{child}/release` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 146 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/refund-requests/{child}/transfers` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 147 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/issues` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 148 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/issues/{child}/review` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 149 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/amount-consents` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 150 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/adjustments` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 151 | donation | DonationFinancialController | POST | `/api/v1/donations/{id}/disposition-consents` | Có | JWT | raw JSON | `ApiResponse<DonationCommandResponse>` |
| 152 | donation | DonationFinancialController | GET | `/api/v1/donations/me` | Có | JWT | query: page, size | `ApiResponse<PageResponse<DonationResponse>>` |
| 153 | donation | DonationFinancialController | GET | `/api/v1/clans/{clanId}/donations` | Có | JWT | query: page, size | `ApiResponse<PageResponse<DonationResponse>>` |
| 154 | donation | DonationFinancialController | GET | `/api/v1/donations/{id}` | Có | JWT | — | `ApiResponse<DonationResponse>` |
| 155 | donation | DonationFinancialController | GET | `/api/v1/donations/{id}/transfer-instructions` | Có | JWT | — | `ApiResponse<DonationInstructionsResponse>` |
| 156 | donation | DonationFinancialController | GET | `/api/v1/donations/{id}/history` | Có | JWT | query: page, size | `ApiResponse<PageResponse<DonationEntryResponse>>` |
| 157 | donation | DonationFinancialController | GET | `/api/v1/donations/{id}/issues` | Có | JWT | query: page, size | `ApiResponse<PageResponse<DonationEntryResponse>>` |
| 158 | donation | DonationFinancialController | GET | `/api/v1/donations/{id}/refund-requests` | Có | JWT | query: page, size | `ApiResponse<PageResponse<DonationRefundResponse>>` |
| 159 | donation | DonationFinancialController | GET | `/api/v1/clans/{clanId}/donation-campaigns/{id}/summary` | Có | JWT | — | `ApiResponse<DonationSummaryResponse>` |
| 160 | donation | DonationNotificationController | GET | `/api/v1/donations/notifications` | Có | JWT | query: page, size | `ApiResponse<PageResponse<DonationNoticeResponse>>` |
| 161 | donation | DonationNotificationController | GET | `/api/v1/donations/notifications/unread-count` | Có | JWT | — | `ApiResponse<Long>` |
| 162 | donation | DonationNotificationController | POST | `/api/v1/donations/notifications/{id}/read` | Có | JWT | — | 204 No Content |
| 163 | donation | DonationProofController | POST | `/api/v1/donations/{id}/receipt-uploads` | Có | JWT | raw JSON → `DonationProofRequest` | `ApiResponse<DonationProofTicketResponse>` |
| 164 | donation | DonationProofController | POST | `/api/v1/donations/{id}/receipt-uploads/{ticket}/finalize` | Có | JWT | raw JSON | `ApiResponse<DonationProofResponse>` |
| 165 | donation | DonationProofController | GET | `/api/v1/donations/{id}/receipts/{proof}/download` | Có | JWT | — | `ApiResponse<DonationProofTicketResponse>` |
| 166 | donation | DonationProofController | POST | `/api/v1/donations/{id}/proof-uploads` | Có | JWT | raw JSON → `DonationProofRequest` | `ApiResponse<DonationProofTicketResponse>` |
| 167 | donation | DonationProofController | POST | `/api/v1/donations/{id}/proof-uploads/{ticket}/finalize` | Có | JWT | raw JSON | `ApiResponse<DonationProofResponse>` |
| 168 | donation | DonationProofController | GET | `/api/v1/donations/{id}/proofs/{proof}/download` | Có | JWT | — | `ApiResponse<DonationProofTicketResponse>` |
| 169 | website | WebsiteController | POST | `/api/v1/clans/{clanId}/website` | Có | JWT | raw JSON → `CreateWebsiteRequest` | `ApiResponse<WebsiteManagementResponse>` |
| 170 | website | WebsiteController | GET | `/api/v1/clans/{clanId}/website` | Có | JWT | — | `ApiResponse<WebsiteManagementResponse>` |
| 171 | website | WebsiteController | PATCH | `/api/v1/clans/{clanId}/website` | Có | JWT | raw JSON → `UpdateWebsiteRequest` | `ApiResponse<WebsiteManagementResponse>` |
| 172 | website | WebsiteController | POST | `/api/v1/clans/{clanId}/website/publish` | Có | JWT | raw JSON → `WebsiteCommandRequest` | `ApiResponse<WebsiteManagementResponse>` |
| 173 | website | WebsiteController | POST | `/api/v1/clans/{clanId}/website/unpublish` | Có | JWT | raw JSON → `WebsiteCommandRequest` | `ApiResponse<WebsiteManagementResponse>` |
| 174 | website | WebsiteController | GET | `/api/v1/clans/{clanId}/website/content` | Có | JWT | — | `ApiResponse<WebsiteContentResponse>` |
| 175 | website | PostController | POST | `/api/v1/clans/{clanId}/website/posts` | Có | JWT | raw JSON → `CreatePostRequest` | `ApiResponse<PostManagementResponse>` |
| 176 | website | PostController | GET | `/api/v1/clans/{clanId}/website/posts` | Có | JWT | query: page, size, status | `ApiResponse<PageResponse<PostManagementSummaryResponse>>` |
| 177 | website | PostController | GET | `/api/v1/clans/{clanId}/website/posts/{postId}` | Có | JWT | — | `ApiResponse<PostManagementResponse>` |
| 178 | website | PostController | PATCH | `/api/v1/clans/{clanId}/website/posts/{postId}` | Có | JWT | raw JSON → `UpdatePostRequest` | `ApiResponse<PostManagementResponse>` |
| 179 | website | PostController | POST | `/api/v1/clans/{clanId}/website/posts/{postId}/publish` | Có | JWT | raw JSON → `WebsiteCommandRequest` | `ApiResponse<PostManagementResponse>` |
| 180 | website | PostController | POST | `/api/v1/clans/{clanId}/website/posts/{postId}/hide` | Có | JWT | raw JSON → `WebsiteCommandRequest` | `ApiResponse<PostManagementResponse>` |
| 181 | website | PostController | DELETE | `/api/v1/clans/{clanId}/website/posts/{postId}` | Có | JWT | query: version | 204 No Content |
| 182 | website | PostController | GET | `/api/v1/clans/{clanId}/website/content/posts` | Có | JWT | query: page, size | `ApiResponse<PageResponse<PostSummaryResponse>>` |
| 183 | website | PostController | GET | `/api/v1/clans/{clanId}/website/content/posts/{postSlug}` | Có | JWT | — | `ApiResponse<PostContentResponse>` |
| 184 | website | GuestWebsiteController | GET | `/api/v1/public/clan-websites/{websiteSlug}` | Không | permitAll (SecurityConfig:63) | header: X-Website-Access-Token | `ApiResponse<WebsiteContentResponse>` |
| 185 | website | GuestWebsiteController | GET | `/api/v1/public/clan-websites/{websiteSlug}/posts` | Không | permitAll (SecurityConfig:64) | query: page, size + header: X-Website-Access-Token | `ApiResponse<PageResponse<PostSummaryResponse>>` |
| 186 | website | GuestWebsiteController | GET | `/api/v1/public/clan-websites/{websiteSlug}/posts/{postSlug}` | Không | permitAll (SecurityConfig:64) | header: X-Website-Access-Token | `ApiResponse<PostContentResponse>` |
| 187 | website | GuestWebsiteController | POST | `/api/v1/public/clan-websites/{websiteSlug}/access` | Không | permitAll (SecurityConfig:65) | JSON body: `{ "code": "..." }` | `ApiResponse<WebsiteGrantResponse>` |
| 188 | website | AccessCodeController | POST | `/api/v1/clans/{clanId}/website/access-codes` | Có | JWT | raw JSON → `CreateAccessCodeRequest` | `ApiResponse<AccessCodeCreatedResponse>` |
| 189 | website | AccessCodeController | GET | `/api/v1/clans/{clanId}/website/access-codes` | Có | JWT | query: page, size | `ApiResponse<PageResponse<AccessCodeResponse>>` |
| 190 | website | AccessCodeController | POST | `/api/v1/clans/{clanId}/website/access-codes/{codeId}/revoke` | Có | JWT | raw JSON → `WebsiteCommandRequest` | `ApiResponse<AccessCodeResponse>` |
| 191 | media | ClanMediaAlbumController | POST | `/api/v1/clans/{clanId}/media-albums` | Có | JWT (Owner, CLAN_ADMINISTRATOR, CLAN_MANAGER) | `CreateMediaAlbumRequest` | `ApiResponse<MediaAlbumResponse>` |
| 192 | media | ClanMediaAlbumController | GET | `/api/v1/clans/{clanId}/media-albums` | Có | JWT (Owner, Member ACTIVE) | query: keyword, page, size | `ApiResponse<PageResponse<MediaAlbumResponse>>` |
| 193 | media | ClanMediaAlbumController | GET | `/api/v1/clans/{clanId}/media-albums/{albumId}` | Có | JWT (Owner, Member ACTIVE) | query: page, size | `ApiResponse<MediaAlbumDetailResponse>` |
| 194 | media | ClanMediaAlbumController | PUT | `/api/v1/clans/{clanId}/media-albums/{albumId}` | Có | JWT (Owner, CLAN_ADMINISTRATOR, CLAN_MANAGER) | `UpdateMediaAlbumRequest` | `ApiResponse<MediaAlbumResponse>` |
| 195 | media | ClanMediaAlbumController | DELETE | `/api/v1/clans/{clanId}/media-albums/{albumId}` | Có | JWT (Owner, CLAN_ADMINISTRATOR, CLAN_MANAGER) | query: cascade | 204 No Content |
| 196 | media | ClanMediaAssetController | POST | `/api/v1/clans/{clanId}/media-assets` | Có | JWT (Owner, Member ACTIVE) | `CreateMediaAssetRequest` | `ApiResponse<MediaAssetResponse>` |
| 197 | media | ClanMediaAssetController | GET | `/api/v1/clans/{clanId}/media-assets` | Có | JWT (Owner, Member ACTIVE) | query: albumId, mediaType, page, size | `ApiResponse<PageResponse<MediaAssetResponse>>` |
| 198 | media | ClanMediaAssetController | GET | `/api/v1/clans/{clanId}/media-assets/{assetId}` | Có | JWT (Owner, Member ACTIVE) | — | `ApiResponse<MediaAssetResponse>` |
| 199 | media | ClanMediaAssetController | PATCH | `/api/v1/clans/{clanId}/media-assets/{assetId}` | Có | JWT (Uploader hoặc Admin/Owner) | `UpdateMediaAssetRequest` | `ApiResponse<MediaAssetResponse>` |
| 200 | media | ClanMediaAssetController | DELETE | `/api/v1/clans/{clanId}/media-assets/{assetId}` | Có | JWT (Uploader hoặc Admin/Owner) | — | 204 No Content |
| 201 | media | ClanMediaAssetController | POST | `/api/v1/clans/{clanId}/media-assets/{assetId}/members/{memberId}` | Có | JWT (Owner, CLAN_ADMINISTRATOR, CLAN_MANAGER) | — | 204 No Content |
| 202 | media | ClanMediaAssetController | DELETE | `/api/v1/clans/{clanId}/media-assets/{assetId}/members/{memberId}` | Có | JWT (Owner, CLAN_ADMINISTRATOR, CLAN_MANAGER) | — | 204 No Content |
| 203 | media | ClanMediaAssetController | GET | `/api/v1/clans/{clanId}/members/{memberId}/media` | Có | JWT (Owner, Member ACTIVE) | query: page, size | `ApiResponse<PageResponse<MediaAssetResponse>>` |

| 204 | clan | ClanController | POST | `/api/v1/clans/{id}/transfer-ownership` | Có | JWT (Owner) | `TransferClanOwnershipRequest` | `ApiResponse<ClanResponse>` |
| 205 | subscription | SubscriptionController | GET | `/api/v1/subscriptions` | Không | permitAll | — | `ApiResponse<List<SubscriptionPlanResponse>>` |
| 206 | subscription | SubscriptionController | GET | `/api/v1/subscriptions/{code}` | Không | permitAll | — | `ApiResponse<SubscriptionPlanResponse>` |
| 207 | subscription | SubscriptionController | POST | `/api/v1/clans/{clanId}/subscription-orders` | Có | JWT (Owner, CLAN_ADMINISTRATOR) | `String` (JSON) | `ApiResponse<SubscriptionOrderResponse>` |
| 208 | subscription | SubscriptionController | GET | `/api/v1/clans/{clanId}/subscription-orders` | Có | JWT (Owner, CLAN_ADMINISTRATOR, CLAN_MANAGER) | query: page, size | `ApiResponse<PageResponse<SubscriptionOrderResponse>>` |
| 209 | subscription | SubscriptionController | GET | `/api/v1/me/subscription-orders` | Có | JWT (Buyer) | query: page, size | `ApiResponse<PageResponse<SubscriptionOrderResponse>>` |
| 210 | subscription | SubscriptionController | GET | `/api/v1/me/subscription-orders/{orderId}` | Có | JWT (Buyer) | — | `ApiResponse<SubscriptionOrderResponse>` |
| 211 | subscription | SubscriptionController | POST | `/api/v1/me/subscription-orders/{orderId}/cancel` | Có | JWT (Buyer) | `String` (JSON) | `ApiResponse<SubscriptionOrderResponse>` |
| 212 | subscription | SubscriptionController | GET | `/api/v1/clans/{clanId}/subscription` | Có | JWT (Owner, Member ACTIVE) | — | `ApiResponse<ClanSubscriptionResponse>` |
| 213 | subscription | SubscriptionController | GET | `/api/v1/clans/{clanId}/subscription/usage` | Có | JWT (Owner, Member ACTIVE) | — | `ApiResponse<SubscriptionUsageResponse>` |
| 214 | familytree | ClanRelationshipController | POST | `/api/v1/clans/{clanId}/relationships` | Có | JWT (Owner) | `CreateFamilyRelationshipRequest` | `ApiResponse<FamilyRelationshipResponse>` |
| 215 | familytree | ClanRelationshipController | GET | `/api/v1/clans/{clanId}/relationships` | Có | JWT (Owner, Member ACTIVE) | query: page, size | `ApiResponse<PageResponse<FamilyRelationshipResponse>>` |
| 216 | familytree | ClanRelationshipController | GET | `/api/v1/clans/{clanId}/relationships/{id}` | Có | JWT (Owner, Member ACTIVE) | — | `ApiResponse<FamilyRelationshipResponse>` |
| 217 | familytree | ClanRelationshipController | PATCH | `/api/v1/clans/{clanId}/relationships/{id}` | Có | JWT (Owner) | `JsonNode` | `ApiResponse<FamilyRelationshipResponse>` |
| 218 | familytree | ClanMemberSearchController | GET | `/api/v1/clans/{clanId}/family-members` | Có | JWT (Owner, Member ACTIVE) | query: treeId, q, page, size | `ApiResponse<PageResponse<ClanMemberSearchResponse>>` |
| 219 | familytree | ClanKinshipController | GET | `/api/v1/clans/{clanId}/kinship` | Có | JWT (Owner, Member ACTIVE) | query: settingsTreeId, fromMemberId, toMemberId, linkedClanId, mode, maxDepth, maxPaths | `ApiResponse<ClanKinshipResponse>` |
| 220 | familytree | GenealogyLinkController | POST | `/api/v1/clans/{clanId}/genealogy-link-requests` | Có | JWT (Owner Clan nguồn) | `CreateGenealogyLinkRequest` | `ApiResponse<GenealogyLinkResponse>` |
| 221 | familytree | GenealogyLinkController | GET | `/api/v1/clans/{clanId}/genealogy-link-requests` | Có | JWT (Owner, Admin Clan) | query: type, status, page, size | `ApiResponse<PageResponse<GenealogyLinkResponse>>` |
| 222 | familytree | GenealogyLinkController | GET | `/api/v1/clans/{clanId}/genealogy-link-requests/{requestId}` | Có | JWT (Owner/Member hai bên) | — | `ApiResponse<GenealogyLinkResponse>` |
| 223 | familytree | GenealogyLinkController | POST | `/api/v1/clans/{clanId}/genealogy-link-requests/{requestId}/decision` | Có | JWT (Owner Clan đích) | `GenealogyLinkDecisionRequest` | `ApiResponse<GenealogyLinkResponse>` |
| 224 | familytree | GenealogyLinkController | POST | `/api/v1/clans/{clanId}/genealogy-link-requests/{requestId}/cancel` | Có | JWT (Owner Clan nguồn) | — | `ApiResponse<GenealogyLinkResponse>` |
| 225 | familytree | GenealogyLinkController | DELETE | `/api/v1/clans/{clanId}/genealogy-link-requests/{requestId}/sharing-grant` | Có | JWT (Owner một trong hai bên) | — | 204 No Content |
| 233 | donation | BankHubController | GET | `/api/v1/clans/{clanId}/bank-hub` | Có | JWT (Owner) | — | `ApiResponse<BankHubStatusResponse>` |
| 234 | donation | BankHubController | GET | `/api/v1/clans/{clanId}/bank-hub/accounts` | Có | JWT (Owner) | query: page, size | `ApiResponse<PageResponse<BankHubAccountResponse>>` |
| 235 | donation | BankHubController | POST | `/api/v1/clans/{clanId}/bank-hub/link-tokens` | Có | JWT (Owner) | raw JSON → `BankHubLinkRequest` | `ApiResponse<BankHubLinkResponse>` |
| 236 | donation | BankHubController | POST | `/api/v1/clans/{clanId}/bank-hub/accounts/{id}/refresh` | Có | JWT (Owner) | raw JSON: expectedVersion | `ApiResponse<BankHubAccountResponse>` |
| 237 | donation | BankHubEventController | POST | `/api/v1/integrations/sepay/bank-events` | Không JWT | Provider `X-Secret-Key` | UTF-8 JSON → `BankHubEventRequest` | `ApiResponse<Void>` |
| 238 | donation | SePayDonationController | POST | `/api/v1/integrations/sepay/ipn` | Không JWT | Provider `Authorization: Apikey …` | UTF-8 JSON → `SePayIncomingTransaction` | `Map<String,Boolean>` (`success=true`) |
| 239 | donation | SePayDonationController | GET | `/api/v1/clans/{clanId}/donation-bank-transactions` | Có | JWT (Owner) | query: page, size | `ApiResponse<PageResponse<SePayBankEventResponse>>` |
| 240 | donation | SePayDonationController | POST | `/api/v1/clans/{clanId}/donation-bank-transactions/{id}/review` | Có | JWT (Owner) | raw JSON: expectedVersion, decision, donationId, reason | `ApiResponse<SePayBankEventResponse>` |
| 241 | donation | DonationSandboxRefundController | POST | `/api/v1/donations/{donationId}/refund-requests/{requestId}/sandbox-transfers` | Có | JWT (Owner, Sandbox) | expectedVersion, expectedRequestVersion, amount, Idempotency-Key | `ApiResponse<SandboxRefundResponse>` |
| 242 | donation | DonationSandboxRefundController | GET | `/api/v1/donations/{donationId}/refund-requests/{requestId}/sandbox-transfers` | Có | JWT (Donor/Owner) | — | `ApiResponse<List<SandboxRefundResponse>>` |
| 243 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/cash-contributions/me` | Có | JWT (Donor) | page,size | `ApiResponse<PageResponse<Cash>>` |
| 244 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/expenses/{expenseId}` | Có | JWT (Owner/member ACTIVE (redacted)) | — | `ApiResponse<Expense>` |
| 245 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/history` | Có | JWT (Owner) | page,size | `ApiResponse<PageResponse<Audit>>` |
| 246 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/plan` | Có | JWT (Owner) | Plan + Idempotency-Key | `ApiResponse<Command>` |
| 247 | eventfinance | EventFinanceController | PUT | `/api/v1/clans/{clanId}/events/{eventId}/finance/plan` | Có | JWT (Owner) | Plan(expectedVersion) + Idempotency-Key | `ApiResponse<Command>` |
| 248 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/plan/actions` | Có | JWT (Owner) | Action(APPROVE/OPEN/CLOSE/SETTLE) + Idempotency-Key | `ApiResponse<Command>` |
| 249 | eventfinance | EventFinanceController | PATCH | `/api/v1/clans/{clanId}/events/{eventId}/finance/plan/items/{itemId}/progress` | Có | JWT (Owner) | Progress + Idempotency-Key | `ApiResponse<Command>` |
| 250 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/plan` | Có | JWT (Owner/member ACTIVE; draft Owner) | — | `ApiResponse<Plan>` |
| 251 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/cash-contributions` | Có | JWT (Owner) | Cash + Idempotency-Key | `ApiResponse<Command>` |
| 252 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/cash-contributions` | Có | JWT (Owner) | page,size | `ApiResponse<PageResponse<Cash>>` |
| 253 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/cash-contributions/{cashId}` | Có | JWT (Donor/Owner) | — | `ApiResponse<Cash>` |
| 254 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/cash-contributions/{cashId}/actions` | Có | JWT (Owner) | Action(CONFIRM/REJECT/REFUND) + Idempotency-Key | `ApiResponse<Command>` |
| 255 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/expenses` | Có | JWT (Owner) | Expense + Idempotency-Key | `ApiResponse<Command>` |
| 256 | eventfinance | EventFinanceController | PUT | `/api/v1/clans/{clanId}/events/{eventId}/finance/expenses/{expenseId}` | Có | JWT (Owner) | Expense + Idempotency-Key | `ApiResponse<Command>` |
| 257 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/expenses` | Có | JWT (Owner/member ACTIVE (redacted)) | page,size | `ApiResponse<PageResponse<Expense>>` |
| 258 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/expenses/{expenseId}/actions` | Có | JWT (Owner) | Action + Idempotency-Key | `ApiResponse<Command>` |
| 259 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/entries` | Có | JWT (Owner) | page,size | `ApiResponse<PageResponse<Entry>>` |
| 260 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/report` | Có | JWT (Owner/member ACTIVE) | — | `ApiResponse<Report>` |
| 261 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/contributions` | Có | JWT (Owner) | page,size | `ApiResponse<PageResponse<Contribution>>` |
| 262 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/proof-uploads` | Có | JWT (Owner) | Proof(expectedVersion,purpose,target,mime,sizeBytes) | `ApiResponse<Upload>` |
| 263 | eventfinance | EventFinanceController | POST | `/api/v1/clans/{clanId}/events/{eventId}/finance/proof-uploads/{ticketId}/finalize` | Có | JWT (Owner) | expectedVersion | `ApiResponse<Proof>` |
| 264 | eventfinance | EventFinanceController | GET | `/api/v1/clans/{clanId}/events/{eventId}/finance/proofs/{proofId}/download` | Có | JWT (Owner; donor own cash proof) | — | `ApiResponse<PrivateMediaFileResponse>` |
| 265 | donation | DonationSandboxPaymentController | GET | `/api/v1/donations/{donationId}/sandbox-payments` | Có | JWT (Donor) | — | `ApiResponse<SandboxPaymentStateResponse>` |
| 266 | donation | DonationSandboxPaymentController | POST | `/api/v1/donations/{donationId}/sandbox-payments` | Có | JWT (Donor, Sandbox) | expectedVersion, senderAccountNumber, Idempotency-Key | `ApiResponse<SandboxPaymentResponse>` |

## Tổng kết theo module

| Module | Số endpoint |
|--------|------------|
| common (health) | 1 |
| auth | 12 |
| user | 8 |
| clan | 12 |
| invitation | 6 |
| storage | 1 |
| location | 5 |
| geocoding | 4 |
| familytree | 63 |
| event | 15 |
| notification | 7 |
| moderation | 8 |
| donation | 51 |
| eventfinance | 22 |
| website | 22 |
| media | 13 |
| subscription | 9 |
| **Tổng đã liệt kê** | **259** |

## Độ phủ sau hợp nhất Git ngày 2026-11-15

Đếm annotation HTTP mapping trong controller: **307**; inventory có **259** hàng chi tiết. Donation **51/51**, Event Finance **22/22**. Còn **48** mapping chưa có hàng chi tiết, gồm khoảng trống cũ và API mới từ Git; không coi inventory là toàn bộ backend.

| Controller | Số mapping chưa liệt kê |
|---|---|
| `AdminAuditController` | 1 |
| `AdminClanController` | 2 |
| `AdminStatsController` | 1 |
| `AdminUserController` | 3 |
| `ClanMediaAssetController` | 1 |
| `MemberDuplicateCheckController` | 1 |
| `RestorationAdminController` | 2 |
| `RestorationController` | 10 |
| `SubscriptionAdminController` | 15 |
| `SubscriptionController` | 4 |
| `TreeNavigationLinkController` | 7 |
| `WebsiteController` | 1 |
| **Tổng chưa liệt kê** | **48** |

Chi tiết Donation tại [11-donation.md](11-donation.md), [SePay backend](../sepay-bank-hub-backend.md), Event Finance tại [15-event-finance.md](15-event-finance.md). Kiểm kê source không thay kết quả test hoặc provider verification.

## Bổ sung 26/11/2026 — Website themes (5 endpoints)

| Module | Controller | HTTP | Path | Quyền |
|---|---|---|---|---|
| website | WebsiteThemeAdminController | GET | `/api/v1/admin/website-themes` | PLATFORM_ADMIN |
| website | WebsiteThemeAdminController | GET | `/api/v1/admin/website-themes/{id}` | PLATFORM_ADMIN |
| website | WebsiteThemeAdminController | POST | `/api/v1/admin/website-themes` | PLATFORM_ADMIN |
| website | WebsiteThemeAdminController | PATCH | `/api/v1/admin/website-themes/{id}` | PLATFORM_ADMIN |
| website | WebsiteThemeController | GET | `/api/v1/website-themes` | Tài khoản ACTIVE |

Contract và thay đổi API website hiện có: [17-website-theme-api.md](17-website-theme-api.md). FE chưa tích hợp trong đợt BE này.

## Bổ sung 27/11/2026 — Chia sẻ hồ sơ (7 endpoints)

| Controller | HTTP | Path | Quyền |
|---|---|---|---|
| ProfileShareController | GET | `/api/v1/family-trees/{treeId}/members/{memberId}/profile-share` | Owner/confirmed self |
| ProfileShareController | POST | `/api/v1/family-trees/{treeId}/members/{memberId}/profile-share` | Owner/confirmed self |
| ProfileShareController | POST | `/api/v1/family-trees/{treeId}/members/{memberId}/profile-share/revoke` | Owner/confirmed self |
| ProfileShareController | GET | `/api/v1/users/me/profile-share` | Self |
| ProfileShareController | POST | `/api/v1/users/me/profile-share` | Self |
| ProfileShareController | POST | `/api/v1/users/me/profile-share/revoke` | Self |
| ProfileShareController | GET | `/api/v1/public/profiles/{token}` | Anonymous |

Contract: [18-profile-sharing-api.md](18-profile-sharing-api.md). Không tính lại tổng mapping các module khác trong đợt này.
