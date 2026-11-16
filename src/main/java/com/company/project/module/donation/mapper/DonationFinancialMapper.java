package com.company.project.module.donation.mapper;

import com.company.project.module.donation.dto.response.DonationResponse;
import com.company.project.module.donation.dto.response.DonationEntryResponse;
import com.company.project.module.donation.dto.response.DonationRefundResponse;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.model.DonationAmounts;
import org.springframework.stereotype.Component;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import java.math.BigDecimal;

@Component
public class DonationFinancialMapper {
    public DonationResponse donation(Donation d) {
        String refundState = d.getConfirmedAmount() == null ? null : new DonationAmounts(d.getAmount(),
                d.getConfirmedAmount(), d.getRefundedAmount(), d.getReservedRefundAmount(), d.getAllocatedAmount()).refundState().name();
        boolean refundDue = d.getCampaign() != null && d.getCampaign().getStatus() == DonationCampaignStatus.CANCELLED
                && d.getConfirmedAmount().subtract(d.getRefundedAmount()).subtract(d.getAllocatedAmount()).signum() > 0;
        return new DonationResponse(d.getId(), d.getClan().getId(), d.getCampaign() == null ? null : d.getCampaign().getId(),
                d.getVersion(), d.getRecordOrigin().name(), d.getStatus() == null ? null : d.getStatus().name(),
                d.getRecordOrigin() == DonationRecordOrigin.MVP_RECORDED ? whole(d.getAmount()) : d.getAmount(),
                whole(d.getConfirmedAmount()), whole(d.getRefundedAmount()), whole(d.getReservedRefundAmount()), whole(d.getAllocatedAmount()),
                refundState, refundDue, d.getCreatedAt(), d.getDonor().getId(), d.getDonor().getFullName(),
                d.getRecordOrigin() == DonationRecordOrigin.MVP_RECORDED ? "BANK_TRANSFER" : "UNKNOWN");
    }

    public DonationEntryResponse entry(DonationFinancialEntry e) {
        return entry(e, e.getIssueState());
    }

    public DonationEntryResponse entry(DonationFinancialEntry e, String issueState) {
        return new DonationEntryResponse(e.getId(), e.getKind(), e.getResultVersion(), e.isSelfReviewed(),
                whole(e.getAmount()), whole(e.getPreviousAmount()), e.getRefundRequest() == null ? null : e.getRefundRequest().getId(),
                e.getTargetCampaign() == null ? null : e.getTargetCampaign().getId(), issueState, e.getParentEntryId(),
                e.getReason(), e.getCreatedAt(), e.getActor() == null ? null : e.getActor().getId(),
                e.getActor() == null ? null : e.getActor().getFullName(), e.getSource());
    }

    public DonationRefundResponse refund(DonationRefundRequest r) {
        return new DonationRefundResponse(r.getId(), r.getVersion(), r.getStatus().name(), whole(r.getRequestedAmount()),
                whole(r.getApprovedAmount()), whole(r.getCompletedAmount()), whole(r.getReleasedAmount()),
                whole(r.getApprovedAmount().subtract(r.getCompletedAmount()).subtract(r.getReleasedAmount())),
                r.getDestinationBankCode(), r.getDestinationAccountNumber(), r.getDestinationHolderName(),
                r.getRequestReason(), r.getDecisionReason());
    }

    private BigDecimal whole(BigDecimal value) {
        return value == null ? null : value.setScale(0);
    }
}
