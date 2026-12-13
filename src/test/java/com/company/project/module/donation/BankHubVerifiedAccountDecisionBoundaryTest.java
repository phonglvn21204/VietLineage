package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayVirtualAccount;
import com.company.project.module.donation.support.BankHubVerifiedAccount;
import java.util.List;
import org.junit.jupiter.api.Test;

class BankHubVerifiedAccountDecisionBoundaryTest {
    @Test
    void rejectsMissingOrMalformedProviderIdentityFields() {
        assertThatThrownBy(() -> BankHubVerifiedAccount.from(null)).isInstanceOf(BankHubException.class);
        assertInvalid(account(null, "company", "MB", "123456", "Holder", List.of()));
        assertInvalid(account("xid", "", "MB", "123456", "Holder", List.of()));
        assertInvalid(account("xid", "company", " ", "123456", "Holder", List.of()));
        assertInvalid(account("xid", "company", "MB", " ", "Holder", List.of()));
        assertInvalid(account("xid", "company", "MB", "123456", "H\nolder", List.of()));
        assertInvalid(account("x".repeat(129), "company", "MB", "123456", "Holder", List.of()));
    }

    @Test
    void ordinaryBankKeepsBaseRouteEvenWhenVirtualAccountsExist() {
        var account = account("xid", "company", "MB", "123456", "Holder",
                List.of(new SePayVirtualAccount("v1", "VA1", "Sub", true)));

        var verified = BankHubVerifiedAccount.from(account);

        assertThat(verified.qrAccountNumber()).isEqualTo("123456");
        assertThat(verified.qrHolderName()).isEqualTo("Holder");
        assertThat(verified.active()).isTrue();
    }

    @Test
    void virtualBankRequiresExactlyOneActiveProviderSubaccount() {
        var none = BankHubVerifiedAccount.from(account("xid", "company", "OCB", "123456", "Holder",
                List.of(new SePayVirtualAccount("v1", "VA1", "Sub", false))));
        assertThat(none.qrAccountNumber()).isNull();

        var many = BankHubVerifiedAccount.from(account("xid", "company", "OCB", "123456", "Holder",
                List.of(new SePayVirtualAccount("v1", "VA1", "Sub", true),
                        new SePayVirtualAccount("v2", "VA2", "Sub2", true))));
        assertThat(many.qrAccountNumber()).isNull();
    }

    @Test
    void virtualBankCanBeDetectedByBrandAndUsesSubHolderWhenPresent() {
        SePayBankAccount branded = new SePayBankAccount("xid", "company", "Kien Long Bank", "970452",
                "OTHER", "Holder", "123456", true, true,
                List.of(new SePayVirtualAccount("v1", "VA123", "Sub Holder", true)));

        var verified = BankHubVerifiedAccount.from(branded);

        assertThat(verified.qrAccountNumber()).isEqualTo("VA123");
        assertThat(verified.qrHolderName()).isEqualTo("Sub Holder");
    }

    @Test
    void blankSubHolderFallsBackToBaseHolder() {
        var verified = BankHubVerifiedAccount.from(account("xid", "company", "MSB", "123456", "Holder",
                List.of(new SePayVirtualAccount("v1", "VA123", " ", true))));

        assertThat(verified.qrAccountNumber()).isEqualTo("VA123");
        assertThat(verified.qrHolderName()).isEqualTo("Holder");
    }

    @Test
    void providerAccountIsActiveOnlyWhenBothAccountAndBankApiAreActive() {
        SePayBankAccount apiDown = new SePayBankAccount("xid", "company", "", "9704", "MB",
                "Holder", "123456", false, true, List.of());
        SePayBankAccount accountDown = new SePayBankAccount("xid", "company", "", "9704", "MB",
                "Holder", "123456", true, false, List.of());

        assertThat(BankHubVerifiedAccount.from(apiDown).active()).isFalse();
        assertThat(BankHubVerifiedAccount.from(accountDown).active()).isFalse();
    }

    private SePayBankAccount account(String xid, String company, String bank, String number,
            String holder, List<SePayVirtualAccount> virtual) {
        return new SePayBankAccount(xid, company, "", "9704", bank, holder, number, true, true, virtual);
    }

    private void assertInvalid(SePayBankAccount account) {
        assertThatThrownBy(() -> BankHubVerifiedAccount.from(account)).isInstanceOf(BankHubException.class);
    }
}
