# VietLineage — Back-end Package Diagrams

English, editable UML-style package diagrams, generated from the Java package declarations and internal import statements on 2026-10-30.

Open `vietlineage-backend-packages.drawio` in draw.io using **File → Open From → Device**. It contains two pages:

1. **Back-end Package Overview** — `common` and all 18 domain modules.
2. **Family Tree Package Detail** — actual internal packages, including `service.impl`, `dto.request`, `dto.response`, and `support.kinship`.

The individual `.drawio` files contain one page each. PNG and SVG files provide previews. All folders, labels, and dependency connectors in the `.drawio` files are native, editable diagram elements.

## Interpretation

- Folder nesting represents package containment. Names are relative to the enclosing package; `service.mail` abbreviates the nested path under `common`.
- Dashed arrows point from the importing package to the imported package. `«import»` labels summarize observed Java type imports, following the visual convention in the reference image.
- Dependencies are selective, not an exhaustive dependency graph. A link involving a parent package aggregates imports from or to its descendants.
- The backend is a modular monolith. These diagrams preserve its `common/*` and `module/<domain>/*` structure instead of introducing global Web/Application/Domain layers.
- Imports are compile-time relationships, not request execution order. Containment does not imply dependency inversion or an acyclic architecture.
- The bootstrap class, third-party libraries, generated sources, test packages, and deeper internals of modules other than `familytree` are outside these views.

## Source evidence for every displayed dependency

### 01 - Back-end Package Overview

| From | To | Example source import |
|---|---|---|
| `module` | `common` | [`AdminAuditController.java:3`](../../../src/main/java/com/company/project/module/audit/controller/AdminAuditController.java#L3) imports `com.company.project.common.response.ApiResponse` |
| `common.config` | `common.security` | [`SecurityConfig.java:3`](../../../src/main/java/com/company/project/common/config/SecurityConfig.java#L3) imports `com.company.project.common.security.CustomAccessDeniedHandler` |
| `common.exception` | `common.response` | [`GlobalExceptionHandler.java:3`](../../../src/main/java/com/company/project/common/exception/GlobalExceptionHandler.java#L3) imports `com.company.project.common.response.ApiResponse` |
| `common.security` | `module.user` | [`PlatformAdminAccess.java:3`](../../../src/main/java/com/company/project/common/security/PlatformAdminAccess.java#L3) imports `com.company.project.module.user.entity.User` |
| `module.auth` | `module.user` | [`AuthController.java:9`](../../../src/main/java/com/company/project/module/auth/controller/AuthController.java#L9) imports `com.company.project.module.user.dto.request.CreateUserRequest` |
| `module.invitation` | `module.clan` | [`Invitation.java:4`](../../../src/main/java/com/company/project/module/invitation/entity/Invitation.java#L4) imports `com.company.project.module.clan.entity.Clan` |
| `module.familytree` | `module.subscription` | [`FamilyMemberServiceImpl.java:27`](../../../src/main/java/com/company/project/module/familytree/service/impl/FamilyMemberServiceImpl.java#L27) imports `com.company.project.module.subscription.service.SubscriptionEntitlementService` |
| `module.familytree` | `module.clan` | [`FamilyTree.java:4`](../../../src/main/java/com/company/project/module/familytree/entity/FamilyTree.java#L4) imports `com.company.project.module.clan.entity.Clan` |
| `module.familytree` | `module.user` | [`ChangeProposal.java:6`](../../../src/main/java/com/company/project/module/familytree/entity/ChangeProposal.java#L6) imports `com.company.project.module.user.entity.User` |
| `module.event` | `module.location` | [`Event.java:9`](../../../src/main/java/com/company/project/module/event/entity/Event.java#L9) imports `com.company.project.module.location.entity.Location` |
| `module.media` | `module.restoration` | [`MediaAsset.java:7`](../../../src/main/java/com/company/project/module/media/entity/MediaAsset.java#L7) imports `com.company.project.module.restoration.entity.RestorationRequest` |
| `module.restoration` | `module.storage` | [`RestorationController.java:11`](../../../src/main/java/com/company/project/module/restoration/controller/RestorationController.java#L11) imports `com.company.project.module.storage.dto.response.PrivateMediaFileResponse` |
| `module.donation` | `module.notification` | [`DonationNoticeResponse.java:3`](../../../src/main/java/com/company/project/module/donation/dto/response/DonationNoticeResponse.java#L3) imports `com.company.project.module.notification.enums.NotificationStatus` |
| `module.moderation` | `module.audit` | [`ReportHistory.java:4`](../../../src/main/java/com/company/project/module/moderation/entity/ReportHistory.java#L4) imports `com.company.project.module.audit.entity.AuditLog` |
| `module.website` | `module.audit` | [`PostServiceImpl.java:4`](../../../src/main/java/com/company/project/module/website/service/impl/PostServiceImpl.java#L4) imports `com.company.project.module.audit.entity.AuditLog` |

### 02 - Family Tree Package Detail

| From | To | Example source import |
|---|---|---|
| `module.familytree.controller` | `module.familytree.service` | [`ChangeProposalController.java:9`](../../../src/main/java/com/company/project/module/familytree/controller/ChangeProposalController.java#L9) imports `com.company.project.module.familytree.service.ChangeProposalService` |
| `module.familytree.controller` | `module.familytree.dto.request` | [`ChangeProposalController.java:5`](../../../src/main/java/com/company/project/module/familytree/controller/ChangeProposalController.java#L5) imports `com.company.project.module.familytree.dto.request.ProposalRequest` |
| `module.familytree.service` | `module.familytree.dto` | [`ChangeProposalService.java:4`](../../../src/main/java/com/company/project/module/familytree/service/ChangeProposalService.java#L4) imports `com.company.project.module.familytree.dto.request.ProposalRequest` |
| `module.familytree.service.impl` | `module.familytree.model` | [`DuplicateReviewServiceImpl.java:17`](../../../src/main/java/com/company/project/module/familytree/service/impl/DuplicateReviewServiceImpl.java#L17) imports `com.company.project.module.familytree.model.DuplicateDetectionSnapshot` |
| `module.familytree.service.impl` | `module.familytree.repository` | [`ChangeProposalServiceImpl.java:21`](../../../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java#L21) imports `com.company.project.module.familytree.repository.ChangeProposalRepository` |
| `module.familytree.service.impl` | `module.familytree.validator` | [`ChangeProposalServiceImpl.java:33`](../../../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java#L33) imports `com.company.project.module.familytree.validator.ProposalPayloadValidator` |
| `module.familytree.service.impl` | `module.familytree.mapper` | [`ChangeProposalServiceImpl.java:20`](../../../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java#L20) imports `com.company.project.module.familytree.mapper.ChangeProposalMapper` |
| `module.familytree.service.impl` | `module.familytree.support` | [`ChangeProposalServiceImpl.java:30`](../../../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java#L30) imports `com.company.project.module.familytree.support.FamilyTreeAuthorization` |
| `module.familytree.service.impl` | `module.familytree.exception` | [`ChangeProposalServiceImpl.java:19`](../../../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java#L19) imports `com.company.project.module.familytree.exception.GenealogyException` |
| `module.familytree.validator` | `module.familytree.dto.request` | [`EvidenceRequestValidator.java:4`](../../../src/main/java/com/company/project/module/familytree/validator/EvidenceRequestValidator.java#L4) imports `com.company.project.module.familytree.dto.request.EvidenceRequest` |
| `module.familytree.mapper` | `module.familytree.dto.response` | [`AccountLinkMapper.java:3`](../../../src/main/java/com/company/project/module/familytree/mapper/AccountLinkMapper.java#L3) imports `com.company.project.module.familytree.dto.response.AccountLinkResponse` |
| `module.familytree.mapper` | `module.familytree.entity` | [`AccountLinkMapper.java:4`](../../../src/main/java/com/company/project/module/familytree/mapper/AccountLinkMapper.java#L4) imports `com.company.project.module.familytree.entity.MemberAccountLink` |
| `module.familytree.support` | `module.familytree.repository` | [`DuplicateDetectionReader.java:12`](../../../src/main/java/com/company/project/module/familytree/support/DuplicateDetectionReader.java#L12) imports `com.company.project.module.familytree.repository.FamilyMemberRepository` |
| `module.familytree.support.kinship` | `module.familytree.model` | [`AffinalPath.java:7`](../../../src/main/java/com/company/project/module/familytree/support/kinship/AffinalPath.java#L7) imports `com.company.project.module.familytree.model.FamilyGraphSnapshot.Edge` |
| `module.familytree.model` | `module.familytree.enums` | [`FamilyGraphSnapshot.java:7`](../../../src/main/java/com/company/project/module/familytree/model/FamilyGraphSnapshot.java#L7) imports `com.company.project.module.familytree.enums.DatePrecision` |
| `module.familytree.repository` | `module.familytree.entity` | [`ChangeProposalRepository.java:3`](../../../src/main/java/com/company/project/module/familytree/repository/ChangeProposalRepository.java#L3) imports `com.company.project.module.familytree.entity.ChangeProposal` |
| `module.familytree.entity` | `module.familytree.enums` | [`ChangeProposal.java:4`](../../../src/main/java/com/company/project/module/familytree/entity/ChangeProposal.java#L4) imports `com.company.project.module.familytree.enums.ChangeProposalStatus` |
| `module.familytree.exception` | `module.familytree.support` | [`GenealogyExceptionHandler.java:4`](../../../src/main/java/com/company/project/module/familytree/exception/GenealogyExceptionHandler.java#L4) imports `com.company.project.module.familytree.support.DuplicateReviewConstraints` |

## Verification

- Scanned 785 Java source files; every displayed dependency is backed by an existing internal Java import.
- Every folder and connector is stored as native mxGraph cells in uncompressed draw.io XML.
- Diagram rendering and editability are checked using the draw.io viewer library. Application code is unchanged; no application build is required for these documentation artifacts.
