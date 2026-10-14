package com.company.project.module.donation.support;

import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.exception.DonationException;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;

@Component
public class UnapprovedDonationBankPolicy implements DonationBankPolicy {
    @Override
    public void requireSource(FundAccountIdentity account) {
        throw DonationException.bankPolicyUnavailable();
    }

    @Override
    public BankKey identify(FundAccountIdentity account, String direction, String reference, LocalDateTime occurredAt) {
        throw DonationException.bankPolicyUnavailable();
    }
}
