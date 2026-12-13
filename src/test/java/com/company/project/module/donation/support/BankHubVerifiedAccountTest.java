package com.company.project.module.donation.support;

import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayVirtualAccount;
import com.company.project.module.donation.exception.BankHubException;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

    @Test
    void providerIdentityFieldsMustBeBoundedAndFreeOfControls() {
        assertThatThrownBy(() -> BankHubVerifiedAccount.from(null)).isInstanceOf(BankHubException.class);
        for (String invalid : new String[]{null, " ", "A".repeat(129), "ACCT\n1"}) {
            var account = new SePayBankAccount(invalid, "company", "ICB", "970000", "ICB",
                    "Synthetic receiver", "00123456789", true, true, List.of());
            assertThatThrownBy(() -> BankHubVerifiedAccount.from(account)).isInstanceOf(BankHubException.class);
        }
        var invalidHolder = new SePayBankAccount("account", "company", "ICB", "970000", "ICB",
                "H".repeat(256), "00123456789", true, true, List.of());
        assertThatThrownBy(() -> BankHubVerifiedAccount.from(invalidHolder)).isInstanceOf(BankHubException.class);
    }

    @Test
    void virtualBrandRoutesOnlyToOneActiveSubaccount() {
        var branded = new SePayBankAccount("account", "company", "MSB", "970000", "ICB",
                "Physical", "00123456789", true, true, List.of(
                new SePayVirtualAccount("inactive", "WRONG", "Wrong", false),
                new SePayVirtualAccount("active", "VIRTUAL001", " ", true)));
        var verified = BankHubVerifiedAccount.from(branded);
        assertThat(verified.qrAccountNumber()).isEqualTo("VIRTUAL001");
        assertThat(verified.qrHolderName()).isEqualTo("Physical");
        var withoutVirtualHolder = new SePayBankAccount("account", "company", "OCB", "970000", "ICB",
                "Physical", "00123456789", true, true, List.of(
                new SePayVirtualAccount("active", "VIRTUAL002", null, true)));
        assertThat(BankHubVerifiedAccount.from(withoutVirtualHolder).qrHolderName()).isEqualTo("Physical");
    }

    @Test
    void bankApiAndAccountActivationAreBothRequired() {
        var disconnected = new SePayBankAccount("account", "company", null, "970000", "ICB",
                "Physical", "00123456789", false, true, List.of());
        var inactive = new SePayBankAccount("account", "company", null, "970000", "ICB",
                "Physical", "00123456789", true, false, List.of());
        assertThat(BankHubVerifiedAccount.from(disconnected).active()).isFalse();
        assertThat(BankHubVerifiedAccount.from(inactive).active()).isFalse();
    }

    private SePayBankAccount account(String code, List<SePayVirtualAccount> virtual) {
        return new SePayBankAccount("account", "company", code, "970000", code, "Synthetic receiver",
                "00123456789", true, true, virtual);
    }
}
