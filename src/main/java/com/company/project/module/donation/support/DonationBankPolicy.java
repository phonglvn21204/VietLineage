package com.company.project.module.donation.support;

import com.company.project.module.donation.entity.FundAccountIdentity;
import java.time.LocalDateTime;

public interface DonationBankPolicy {
    void requireSource(FundAccountIdentity account);
    // A policy must derive the namespace/scope from an approved statement source, never arbitrary client scope.
    BankKey identify(FundAccountIdentity account, String direction, String reference, LocalDateTime occurredAt);

    record BankKey(String namespace, String scope) {
    }
}
