package com.company.project.module.donation.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SePayBankAccountAccessDecisionTest {
    @Test
    void requiresActiveTransactionAndLinkedSnapshot() {
        Fixture f = fixture();
        assertThatThrownBy(() -> f.access.requireEligible((FundAccountVersion) null))
                .isInstanceOf(BankHubException.class);
        assertThatThrownBy(() -> f.access.requireEligible((com.company.project.module.donation.entity.DonationCampaign) null))
                .isInstanceOf(BankHubException.class);
        assertThatThrownBy(() -> f.access.requireEligible(f.snapshot))
                .isInstanceOf(BankHubException.class);
        f.properties.setEnabled(false);
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> f.access.requireEligible(f.snapshot)).isInstanceOf(BankHubException.class);
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void eligibleAccountUsesVerifiedBankIdentityAndQrFallback() {
        Fixture f = fixture();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            var eligible = f.access.requireEligible(f.snapshot);
            assertThat(eligible.bankAccountXid()).isEqualTo("provider-account");
            assertThat(eligible.holderName()).isEqualTo("Snapshot Holder");
            when(f.account.getQrHolderName()).thenReturn("QR Holder");
            assertThat(f.access.requireEligible(f.snapshot).holderName()).isEqualTo("QR Holder");
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void everyBrokenBankLinkIsRejectedUnderTheLock() {
        String[] cases = {"connection-environment", "account-environment", "connection-id", "missing-owner",
                "inactive-owner", "missing-connection-actor", "missing-account-actor", "wrong-connection-actor",
                "wrong-account-actor", "inactive-account", "unverified-account", "disabled-fund", "bank-code",
                "account-number", "holder", "missing-qr", "blank-qr"};
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            for (String scenario : cases) {
                Fixture f = fixture();
                switch (scenario) {
                    case "connection-environment" -> when(f.connection.getEnvironment()).thenReturn("LIVE");
                    case "account-environment" -> when(f.account.getEnvironment()).thenReturn("LIVE");
                    case "connection-id" -> {
                        BankHubConnection other = mock(BankHubConnection.class);
                        when(other.getId()).thenReturn(99L);
                        when(f.account.getConnection()).thenReturn(other);
                    }
                    case "missing-owner" -> when(f.clan.getOwner()).thenReturn(null);
                    case "inactive-owner" -> when(f.owner.getStatus()).thenReturn(UserStatus.INACTIVE);
                    case "missing-connection-actor" -> when(f.connection.getAuthorizedBy()).thenReturn(null);
                    case "missing-account-actor" -> when(f.account.getAuthorizedBy()).thenReturn(null);
                    case "wrong-connection-actor" -> {
                        User other = mock(User.class);
                        when(other.getId()).thenReturn(99L);
                        when(f.connection.getAuthorizedBy()).thenReturn(other);
                    }
                    case "wrong-account-actor" -> {
                        User other = mock(User.class);
                        when(other.getId()).thenReturn(99L);
                        when(f.account.getAuthorizedBy()).thenReturn(other);
                    }
                    case "inactive-account" -> when(f.account.getState()).thenReturn("INACTIVE");
                    case "unverified-account" -> when(f.account.getVerifiedAt()).thenReturn(null);
                    case "disabled-fund" -> when(f.fund.isEnabled()).thenReturn(false);
                    case "bank-code" -> when(f.account.getBankCode()).thenReturn("OTHER");
                    case "account-number" -> when(f.account.getAccountNumber()).thenReturn("OTHER");
                    case "holder" -> when(f.account.getHolderName()).thenReturn("Other Holder");
                    case "missing-qr" -> when(f.account.getQrAccountNumber()).thenReturn(null);
                    case "blank-qr" -> when(f.account.getQrAccountNumber()).thenReturn(" ");
                    default -> throw new AssertionError(scenario);
                }
                try {
                    f.access.requireEligible(f.snapshot);
                    throw new AssertionError("Accepted broken bank link: " + scenario);
                } catch (BankHubException expected) {
                    // An ineligible account must fail while the row locks are held.
                }
            }
        } finally {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void reconciliationListsOnlyConnectionsWithCompanyIdentity() {
        Fixture f = fixture();
        f.properties.setEnabled(false);
        assertThat(f.access.reconciliationAccounts()).isEmpty();
        f.properties.setEnabled(true);
        BankHubAccount incomplete = mock(BankHubAccount.class);
        BankHubConnection noCompany = mock(BankHubConnection.class);
        when(incomplete.getConnection()).thenReturn(noCompany);
        when(f.connection.getCompanyId()).thenReturn("company-1");
        when(f.account.getClan()).thenReturn(f.clan);
        when(f.accounts.findByEnvironment("SANDBOX")).thenReturn(List.of(incomplete, f.account));
        assertThat(f.access.reconciliationAccounts()).singleElement()
                .satisfies(account -> assertThat(account.companyId()).isEqualTo("company-1"));
    }

    @SuppressWarnings("unchecked")
    private Fixture fixture() {
        SePayBankHubProperties properties = new SePayBankHubProperties();
        properties.setEnabled(true);
        BankHubAccountRepository accounts = mock(BankHubAccountRepository.class);
        EntityManager em = mock(EntityManager.class);
        TypedQuery<BankHubConnection> connections = mock(TypedQuery.class);
        TypedQuery<BankHubAccount> bankAccounts = mock(TypedQuery.class);
        Clan clan = mock(Clan.class);
        User owner = mock(User.class);
        FundAccount fund = mock(FundAccount.class);
        FundAccountIdentity identity = mock(FundAccountIdentity.class);
        FundAccountVersion snapshot = mock(FundAccountVersion.class);
        BankHubConnection connection = mock(BankHubConnection.class);
        BankHubAccount account = mock(BankHubAccount.class);
        when(snapshot.getClan()).thenReturn(clan);
        when(snapshot.getFundAccount()).thenReturn(fund);
        when(snapshot.getHolderName()).thenReturn("Snapshot Holder");
        when(clan.getId()).thenReturn(7L);
        when(clan.getOwner()).thenReturn(owner);
        when(owner.getId()).thenReturn(8L);
        when(owner.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(fund.getId()).thenReturn(9L);
        when(fund.isEnabled()).thenReturn(true);
        when(fund.getIdentity()).thenReturn(identity);
        when(identity.getBankSource()).thenReturn("BANK");
        when(identity.getAccountNumber()).thenReturn("12345");
        when(connection.getId()).thenReturn(10L);
        when(connection.getClan()).thenReturn(clan);
        when(connection.getEnvironment()).thenReturn("SANDBOX");
        when(connection.getAuthorizedBy()).thenReturn(owner);
        when(account.getConnection()).thenReturn(connection);
        when(account.getEnvironment()).thenReturn("SANDBOX");
        when(account.getAuthorizedBy()).thenReturn(owner);
        when(account.getState()).thenReturn("ACTIVE");
        when(account.getVerifiedAt()).thenReturn(Instant.EPOCH);
        when(account.getBankCode()).thenReturn("BANK");
        when(account.getAccountNumber()).thenReturn("12345");
        when(account.getHolderName()).thenReturn("Snapshot Holder");
        when(account.getQrAccountNumber()).thenReturn("12345");
        when(account.getProviderAccountId()).thenReturn("provider-account");
        when(em.createQuery(anyString(), eq(BankHubConnection.class))).thenReturn(connections);
        when(em.createQuery(anyString(), eq(BankHubAccount.class))).thenReturn(bankAccounts);
        when(connections.setParameter(anyString(), eq(7L))).thenReturn(connections);
        when(connections.setLockMode(LockModeType.PESSIMISTIC_READ)).thenReturn(connections);
        when(connections.getResultStream()).thenAnswer(call -> Stream.of(connection));
        when(bankAccounts.setParameter(anyString(), eq(7L))).thenReturn(bankAccounts);
        when(bankAccounts.setParameter(anyString(), eq(9L))).thenReturn(bankAccounts);
        when(bankAccounts.setLockMode(LockModeType.PESSIMISTIC_READ)).thenReturn(bankAccounts);
        when(bankAccounts.getResultStream()).thenAnswer(call -> Stream.of(account));
        return new Fixture(properties, accounts, new SePayBankAccountAccess(properties, accounts, em),
                clan, owner, fund, snapshot, connection, account);
    }

    private record Fixture(SePayBankHubProperties properties, BankHubAccountRepository accounts,
            SePayBankAccountAccess access, Clan clan, User owner, FundAccount fund,
            FundAccountVersion snapshot, BankHubConnection connection, BankHubAccount account) {
    }
}
