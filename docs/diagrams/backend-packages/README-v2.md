# Revised Back-end Package Diagram

Updated: 2026-10-31.

## Files

- **`backend-layered-view.drawio`**: the single-page diagram styled after the reference image.
- **`vietlineage-backend-packages-v2.drawio`**: the revised logical diagram first, followed by the previous physical package inventory and family-tree detail.
- **`backend-layered-view.png` / `.svg`**: previews of the revised diagram.

Open or import the `.drawio` file in draw.io. Every package and dependency is a native editable element.

## What changed

The first version emphasized a physical module inventory. The reference emphasizes architectural responsibilities, nested package groups, and dependencies across those groups. The revised first page follows that presentation using Web, Infrastructure, Application, and Domain.

**These four groups are logical views, not Java namespaces.** The project remains a domain-oriented modular monolith under `com.company.project.common` and `com.company.project.module.<domain>`. The nested Application/Common group is also a logical group; it is not the physical `com.company.project.common` package.

Dashed open arrows use UML Usage (`«use»`) rather than claiming namespace-wide UML PackageImport relationships. Each arrow is supported by an actual Java type import. The direction is client to supplier, not execution order. The selected arrows do not imply strict layer isolation or a complete acyclic dependency graph.

The Helpers group collects validation, mapping and domain support responsibilities to keep the overview comparable in scale to the reference. The family-tree detail page retains their actual individual packages. No Hub or Redis package has been invented to reproduce the reference.

## Logical-to-code mapping

| Diagram group | Existing code | Source files |
|---|---|---:|
| Controllers | `common.controller`, `module.<domain>.controller` | 49 |
| DTOs | `module.<domain>.dto.*` | 179 |
| Responses | `common.response` | 3 |
| Configuration | `common.config`, `module.<domain>.config` | 9 |
| Security | `common.security` | 6 |
| Repositories | `module.<domain>.repository` | 74 |
| Storage | `module.storage.service.impl`, `module.storage.support` | 3 |
| Mail | `common.service.mail.impl` | 1 |
| Geocoding | `module.geocoding.service.impl` | 1 |
| Payments | `module.subscription.support.VnpayGateway` | 1 |
| Exceptions | `common.exception`, `module.<domain>.exception` (including their handlers) | 32 |
| Feature Services | Domain `service.impl` packages, excluding the infrastructure adapters above | 53 |
| Interfaces | Service interfaces in `module.<domain>.service` and `common.service.mail` | 56 |
| Helpers | Remaining `support`, `validator`, `mapper` packages and helper types declared directly in service packages | 147 |
| Entities | `module.<domain>.entity` | 74 |
| Enums | `module.<domain>.enums` | 73 |
| Models | `module.<domain>.model` | 22 |
| Base Entity | `common.entity` | 1 |

## Evidence for displayed dependencies

| Client | Supplier | Example source |
|---|---|---|
| Controllers | DTOs | [`AdminAuditController.java:5`](../../../src/main/java/com/company/project/module/audit/controller/AdminAuditController.java#L5) imports `com.company.project.module.audit.dto.response.AdminAuditLogResponse` |
| Controllers | Responses | [`AdminAuditController.java:3`](../../../src/main/java/com/company/project/module/audit/controller/AdminAuditController.java#L3) imports `com.company.project.common.response.ApiResponse` |
| Controllers | Interfaces | [`AdminAuditController.java:6`](../../../src/main/java/com/company/project/module/audit/controller/AdminAuditController.java#L6) imports `com.company.project.module.audit.service.AdminAuditService` |
| Configuration | Security | [`SecurityConfig.java:3`](../../../src/main/java/com/company/project/common/config/SecurityConfig.java#L3) imports `com.company.project.common.security.CustomAccessDeniedHandler` |
| Repositories | Entities | [`AuditLogRepository.java:3`](../../../src/main/java/com/company/project/module/audit/repository/AuditLogRepository.java#L3) imports `com.company.project.module.audit.entity.AuditLog` |
| Storage | Interfaces | [`S3StorageServiceImpl.java:8`](../../../src/main/java/com/company/project/module/storage/service/impl/S3StorageServiceImpl.java#L8) imports `com.company.project.module.storage.service.StorageService` |
| Mail | Interfaces | [`MailServiceImpl.java:3`](../../../src/main/java/com/company/project/common/service/mail/impl/MailServiceImpl.java#L3) imports `com.company.project.common.service.mail.MailService` |
| Geocoding | Interfaces | [`GoongMapsServiceImpl.java:7`](../../../src/main/java/com/company/project/module/geocoding/service/impl/GoongMapsServiceImpl.java#L7) imports `com.company.project.module.geocoding.service.GoongMapsService` |
| Feature Services | Interfaces | [`AdminAuditServiceImpl.java:8`](../../../src/main/java/com/company/project/module/audit/service/impl/AdminAuditServiceImpl.java#L8) imports `com.company.project.module.audit.service.AdminAuditService` |
| Feature Services | Repositories | [`AdminAuditServiceImpl.java:7`](../../../src/main/java/com/company/project/module/audit/service/impl/AdminAuditServiceImpl.java#L7) imports `com.company.project.module.audit.repository.AuditLogRepository` |
| Feature Services | Payments | [`SubscriptionServiceImpl.java:33`](../../../src/main/java/com/company/project/module/subscription/service/impl/SubscriptionServiceImpl.java#L33) imports `com.company.project.module.subscription.support.VnpayGateway` |
| Feature Services | Entities | [`AdminAuditServiceImpl.java:6`](../../../src/main/java/com/company/project/module/audit/service/impl/AdminAuditServiceImpl.java#L6) imports `com.company.project.module.audit.entity.AuditLog` |
| Feature Services | Helpers | [`AdminAuditServiceImpl.java:9`](../../../src/main/java/com/company/project/module/audit/service/impl/AdminAuditServiceImpl.java#L9) imports `com.company.project.module.audit.validator.AdminAuditInput` |
| Feature Services | Exceptions | [`GoogleAccountProvisioningService.java:3`](../../../src/main/java/com/company/project/module/auth/service/impl/GoogleAccountProvisioningService.java#L3) imports `com.company.project.common.exception.DuplicateResourceException` |
| Helpers | DTOs | [`ClanMapper.java:3`](../../../src/main/java/com/company/project/module/clan/mapper/ClanMapper.java#L3) imports `com.company.project.module.clan.dto.request.CreateClanRequest` |
| Helpers | Models | [`AuditEntryValidator.java:3`](../../../src/main/java/com/company/project/module/audit/validator/AuditEntryValidator.java#L3) imports `com.company.project.module.audit.model.AuditEntry` |
| Entities | Enums | [`PhoneVerificationRequest.java:4`](../../../src/main/java/com/company/project/module/auth/entity/PhoneVerificationRequest.java#L4) imports `com.company.project.module.auth.enums.PhoneVerificationStatus` |
| Entities | Base Entity | [`AuditLog.java:3`](../../../src/main/java/com/company/project/module/audit/entity/AuditLog.java#L3) imports `com.company.project.common.entity.BaseEntity` |
| Models | Entities | [`CampaignValues.java:4`](../../../src/main/java/com/company/project/module/donation/model/CampaignValues.java#L4) imports `com.company.project.module.donation.entity.DonationCampaign` |
| Models | Enums | [`DonationAmounts.java:3`](../../../src/main/java/com/company/project/module/donation/model/DonationAmounts.java#L3) imports `com.company.project.module.donation.enums.DonationRefundState` |

## Validation

- Scanned 785 Java source files; all 20 dependencies on the revised page have source evidence.
- Verified rendering, native editable cells, connected arrow endpoints, and an edit/serialize round trip with the draw.io viewer library.
- No application code was changed.
