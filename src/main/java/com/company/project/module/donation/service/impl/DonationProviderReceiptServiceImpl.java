package com.company.project.module.donation.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationBankTransaction;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class DonationProviderReceiptServiceImpl implements DonationProviderReceiptService {
    private final DonationRepository donations;
    private final DonationPaymentIntentRepository intents;
    private final DonationCampaignRepository campaigns;
    private final DonationBankTransactionRepository bankTransactions;
    private final DonationFinancialEntryRepository entries;
    private final SePayBankEventRepository bankEvents;
    private final DonationNoticeWriter noticeWriter;
    private final EntityManager em;
    private final EventFinanceGate finance;

    @Override
    @Transactional
    public ProviderReceiptResult confirm(Long donationId, Long providerEventId, String environment,
            String bankAccountXid, String transactionId, BigDecimal amount, LocalDateTime bankOccurredAt) {
        // The inbox caller already holds this lock; direct use follows the same event -> clan -> campaign -> donation order.
        if (providerEventId == null || providerEventId <= 0 || bankEvents.lockId(providerEventId).isEmpty()) {
            return ProviderReceiptResult.DUPLICATE_TRANSACTION;
        }
        SePayBankEvent event = bankEvents.findById(providerEventId).orElseThrow();
        // Do not refresh: the inbox caller may have updated attempt/review metadata in this transaction.
        List<Object[]> scope = em.createQuery("select d.clan.id, d.campaign.id from Donation d where d.id=:id", Object[].class)
                .setParameter("id", donationId).getResultList();
        if (scope.isEmpty() || scope.get(0)[1] == null) {
            return ProviderReceiptResult.DONATION_NOT_FOUND;
        }
        Long clanId = (Long) scope.get(0)[0];
        Long campaignId = (Long) scope.get(0)[1];
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_WRITE);
        if (clan == null || campaigns.lockId(campaignId, clanId).isEmpty()) {
            return ProviderReceiptResult.DONATION_NOT_FOUND;
        }
        if (em.createNativeQuery("select id from donations where id=:id for update")
                .setParameter("id", donationId).getResultList().isEmpty()) {
            return ProviderReceiptResult.DONATION_NOT_FOUND;
        }
        Donation d = donations.findById(donationId).orElseThrow();
        em.refresh(d);
        DonationPaymentIntent intent = intents.findByDonationId(donationId).orElse(null);
        if (intent == null || d.getRecordOrigin() != DonationRecordOrigin.MVP_RECORDED
                || !intent.getFundAccountVersion().getId().equals(d.getFundAccountVersion().getId())) {
            return ProviderReceiptResult.DONATION_NOT_FOUND;
        }
        em.refresh(intent);
        if (!Objects.equals(environment, intent.getEnvironment())
                || !Objects.equals(bankAccountXid, intent.getBankAccountXid())
                || !Objects.equals(event.getEnvironment(), environment)
                || !Objects.equals(event.getBankAccountXid(), bankAccountXid)
                || !(intent.getAccountNumber().equals(event.getAccountNumber())
                        || intent.getAccountNumber().equals(event.getVirtualAccount()))) {
            return ProviderReceiptResult.ACCOUNT_MISMATCH;
        }
        if (amount == null || amount.compareTo(intent.getAmount()) != 0 || event.getAmount().compareTo(amount) != 0) {
            return ProviderReceiptResult.AMOUNT_MISMATCH;
        }
        if (transactionId == null || transactionId.isBlank() || transactionId.length() > 128
                || !transactionId.equals(event.getTransactionId()) || !"credit".equals(event.getTransferType())) {
            return ProviderReceiptResult.DUPLICATE_TRANSACTION;
        }
        if (!Objects.equals(event.getBankOccurredAt(), bankOccurredAt)) {
            return ProviderReceiptResult.INVALID_BANK_TIME;
        }
        var previous = entries.findFirstByProviderEventId(providerEventId);
        if (previous.isPresent()) {
            return previous.get().getDonation().getId().equals(donationId)
                    ? ProviderReceiptResult.ALREADY_CONFIRMED : ProviderReceiptResult.DUPLICATE_TRANSACTION;
        }
        if (d.getStatus() != DonationStatus.PENDING || !"PENDING".equals(intent.getStatus())
                || !("RECEIVED".equals(event.getStatus()) || "REVIEW_REQUIRED".equals(event.getStatus()))) {
            return ProviderReceiptResult.NOT_PENDING;
        }
        LocalDateTime now = LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE);
        if (bankOccurredAt == null || bankOccurredAt.isAfter(now)
                || bankOccurredAt.isBefore(intent.getIssuedAt())) {
            return ProviderReceiptResult.INVALID_BANK_TIME;
        }
        if (!bankOccurredAt.isBefore(intent.getExpiresAt())) {
            return ProviderReceiptResult.EXPIRED;
        }
        DonationCampaign campaign = campaigns.findById(campaignId).orElseThrow();
        em.refresh(campaign);
        if (finance.settled(campaign)) {
            return ProviderReceiptResult.CAMPAIGN_CLOSED;
        }
        if (campaign.getStatus() == DonationCampaignStatus.CANCELLED) {
            return ProviderReceiptResult.CAMPAIGN_CANCELLED;
        }
        boolean autoClosed = campaign.getStatus() == DonationCampaignStatus.CLOSED
                && campaign.getAutoClosedCutoff() != null;
        if ((campaign.getStatus() != DonationCampaignStatus.OPEN && !autoClosed)
                || !new DonationWindow(campaign.getOpensAt(), campaign.getClosesAt()).contains(bankOccurredAt)
                || EventCollectionWindow.due(finance.receiptCutoff(campaign), bankOccurredAt)) {
            return ProviderReceiptResult.CAMPAIGN_CLOSED;
        }
        String namespace = "SEPAY_" + environment;
        Long identityId = intent.getFundAccountVersion().getFundAccount().getIdentity().getId();
        if (bankTransactions.existsByAccountIdentityIdAndDirectionAndReferenceNamespaceAndReferenceScopeAndReferenceValue(
                identityId, "IN", namespace, bankAccountXid, transactionId)) {
            return ProviderReceiptResult.DUPLICATE_TRANSACTION;
        }
        // Link only after the donation lock: an earlier autoflush would acquire an FK KEY SHARE lock in reverse order.
        event.setDonationId(donationId);
        bankEvents.flush();
        DonationBankTransaction bank = bankTransactions.saveAndFlush(DonationBankTransaction.builder()
                .donation(d).accountIdentity(intent.getFundAccountVersion().getFundAccount().getIdentity())
                .source("SEPAY").providerEventId(providerEventId).direction("IN")
                .referenceNamespace(namespace).referenceScope(bankAccountXid).referenceValue(transactionId)
                .amount(amount).bankOccurredAt(bankOccurredAt).build());
        d.setConfirmedAmount(amount);
        d.setStatus(DonationStatus.SUCCESS);
        d.setDonatedAt(bankOccurredAt);
        LocalDateTime touch = LocalDateTime.now(ZoneOffset.UTC);
        d.setUpdatedAt(Objects.equals(touch, d.getUpdatedAt()) ? touch.plusNanos(1000) : touch);
        donations.flush();
        intent.setStatus("PAID");
        intents.flush();
        DonationFinancialEntry entry = entries.saveAndFlush(DonationFinancialEntry.builder().donation(d)
                .source("SEPAY").providerEventId(providerEventId).kind("SEPAY_RECEIPT")
                .bankTransaction(bank).bankDirection("IN").amount(amount).resultVersion(d.getVersion()).build());
        noticeWriter.financial(entry);
        return ProviderReceiptResult.CONFIRMED;
    }
}
