package com.company.project.module.donation.support;

import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayVirtualAccount;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BankHubVerifiedAccountTest {
    @Test
    void physicalIdentityAndVirtualQrReceiverAreKeptSeparate() {
        var value = BankHubVerifiedAccount.from(account("OCB", List.of(
                new SePayVirtualAccount("virtual", "VIRTUAL001", "Virtual receiver", true))));
        assertThat(value.accountNumber()).isEqualTo("00123456789");
        assertThat(value.qrAccountNumber()).isEqualTo("VIRTUAL001");
        assertThat(value.qrHolderName()).isEqualTo("Virtual receiver");
    }

    @Test
    void missingOrAmbiguousVirtualReceiverDoesNotFallBackToPhysicalAccount() {
        assertThat(BankHubVerifiedAccount.from(account("BIDV", List.of())).qrAccountNumber()).isNull();
        assertThat(BankHubVerifiedAccount.from(account("MSB", List.of(
                new SePayVirtualAccount("a", "A", "Synthetic", true),
                new SePayVirtualAccount("b", "B", "Synthetic", true)))).qrAccountNumber()).isNull();
    }

    @Test
    void vietinbankQrKeepsPhysicalAccountNumberBecausePrefixBelongsToTransferDescription() {
        var value = BankHubVerifiedAccount.from(account("ICB", List.of()));
        assertThat(value.accountNumber()).isEqualTo("00123456789");
        assertThat(value.qrAccountNumber()).isEqualTo("00123456789");
    }

    private SePayBankAccount account(String code, List<SePayVirtualAccount> virtual) {
        return new SePayBankAccount("account", "company", code, "970000", code, "Synthetic receiver",
                "00123456789", true, true, virtual);
    }
}
