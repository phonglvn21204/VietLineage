package com.company.project.module.donation.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Local, locked eligibility only. No HTTP request is allowed while financial locks are held. */
@Component
@RequiredArgsConstructor
public class SePayBankAccountAccess implements DonationPaymentEligibility {
    private final SePayBankHubProperties properties;
    private final BankHubAccountRepository accounts;
    private final EntityManager em;

    @Override
    public boolean enabled() {
        return properties.isEnabled();
    }

    @Override
    public EligibleAccount requireEligible(DonationCampaign campaign) {
        if (campaign == null || campaign.getFundAccountVersion() == null) {
            throw BankHubException.linkRequired();
        }
        return requireEligible(campaign.getFundAccountVersion());
    }

    public EligibleAccount requireEligible(FundAccountVersion snapshot) {
        if (!enabled() || snapshot == null || !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw BankHubException.linkRequired();
        }
        Long clanId = snapshot.getClan().getId();
        BankHubConnection connection = em.createQuery(
                        "select c from BankHubConnection c where c.clan.id=:clan", BankHubConnection.class)
                .setParameter("clan", clanId).setLockMode(LockModeType.PESSIMISTIC_READ)
                .getResultStream().findFirst().orElseThrow(BankHubException::linkRequired);
        em.refresh(connection);
        BankHubAccount account = em.createQuery("select a from BankHubAccount a where a.fundAccount.id=:fund "
                        + "and a.clan.id=:clan", BankHubAccount.class)
                .setParameter("fund", snapshot.getFundAccount().getId()).setParameter("clan", clanId)
                .setLockMode(LockModeType.PESSIMISTIC_READ).getResultStream().findFirst()
                .orElseThrow(BankHubException::linkRequired);
        em.refresh(account);
        Clan clan = connection.getClan();
        Long ownerId = clan.getOwner() == null ? null : clan.getOwner().getId();
        if (!properties.getEnvironment().equals(connection.getEnvironment())
                || !connection.getEnvironment().equals(account.getEnvironment())
                || !account.getConnection().getId().equals(connection.getId())
                || ownerId == null || clan.getOwner().getStatus() != UserStatus.ACTIVE
                || connection.getAuthorizedBy() == null || account.getAuthorizedBy() == null
                || !ownerId.equals(connection.getAuthorizedBy().getId())
                || !ownerId.equals(account.getAuthorizedBy().getId())
                || !"ACTIVE".equals(account.getState()) || account.getVerifiedAt() == null
                || !snapshot.getFundAccount().isEnabled()
                || !account.getBankCode().equals(snapshot.getFundAccount().getIdentity().getBankSource())
                || !account.getAccountNumber().equals(snapshot.getFundAccount().getIdentity().getAccountNumber())
                || !account.getHolderName().equals(snapshot.getHolderName())
                || account.getQrAccountNumber() == null || account.getQrAccountNumber().isBlank()) {
            throw BankHubException.linkRequired();
        }
        return new EligibleAccount(account.getEnvironment(), account.getProviderAccountId(), account.getBankCode(),
                account.getQrAccountNumber(), Objects.requireNonNullElse(account.getQrHolderName(), account.getHolderName()));
    }

    @Transactional(readOnly = true)
    public List<ReconciliationAccount> reconciliationAccounts() {
        if (!enabled()) {
            return List.of();
        }
        return accounts.findByEnvironment(properties.getEnvironment()).stream()
                .filter(a -> a.getConnection().getCompanyId() != null)
                .map(a -> new ReconciliationAccount(a.getEnvironment(), a.getConnection().getCompanyId(),
                        a.getProviderAccountId(), a.getClan().getId())).toList();
    }

    public record ReconciliationAccount(String environment, String companyId, String bankAccountXid, Long clanId) {
    }
}
