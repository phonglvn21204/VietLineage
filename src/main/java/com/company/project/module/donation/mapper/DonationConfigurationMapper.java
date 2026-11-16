package com.company.project.module.donation.mapper;

import com.company.project.module.donation.dto.response.DonationCampaignResponse;
import com.company.project.module.donation.dto.response.FundAccountResponse;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountVersion;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DonationConfigurationMapper {
    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "eventId", source = "event.id")
    @Mapping(target = "fundAccountVersionId", source = "fundAccountVersion.id")
    @Mapping(target = "fundAccountVersion", source = "fundAccountVersion.configVersion")
    DonationCampaignResponse campaign(DonationCampaign entity);

    default DonationCampaignResponse stopped(DonationCampaign entity) {
        // A stop acknowledgement is not a privacy override for campaign content.
        return new DonationCampaignResponse(entity.getId(), entity.getClan().getId(), entity.getVersion(), entity.getStatus(),
                null, null, null, null, null, null, null, null, null, null, null, null,
                entity.getClosedAt(), entity.getCancelledAt(), null, null, null);
    }

    @Mapping(target = "id", source = "account.id")
    @Mapping(target = "clanId", source = "account.clan.id")
    @Mapping(target = "version", source = "account.version")
    @Mapping(target = "enabled", source = "account.enabled")
    @Mapping(target = "snapshotId", source = "snapshot.id")
    @Mapping(target = "bankSource", source = "account.identity.bankSource")
    @Mapping(target = "accountNumber", source = "account.identity.accountNumber")
    @Mapping(target = "holderName", source = "snapshot.holderName")
    @Mapping(target = "verificationBasis", constant = "OWNER_DECLARED_NOT_BANK_VERIFIED")
    @Mapping(target = "createdAt", source = "account.createdAt")
    FundAccountResponse account(FundAccount account, FundAccountVersion snapshot);
}
