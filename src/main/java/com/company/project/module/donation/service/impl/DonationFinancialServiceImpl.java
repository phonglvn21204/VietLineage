package com.company.project.module.donation.service.impl;

import com.company.project.common.integration.sepay.SePayQr;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationCommandResponse;
import com.company.project.module.donation.dto.response.DonationEntryResponse;
import com.company.project.module.donation.dto.response.DonationInstructionsResponse;
import com.company.project.module.donation.dto.response.DonationRefundResponse;
import com.company.project.module.donation.dto.response.DonationResponse;
import com.company.project.module.donation.dto.response.DonationSummaryResponse;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationBankTransaction;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationCommand;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationFinancialEntry.DonationFinancialEntryBuilder;
import com.company.project.module.donation.entity.DonationProof;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.enums.DonationCommandOperation;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.DonationFinancialMapper;
import com.company.project.module.donation.model.DonationAmounts;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.model.RefundReservation;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.DonationCommandRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationProofRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRefundRequestRepository;
import com.company.project.module.donation.repository.DonationSandboxRefundRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.service.DonationFinancialService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.donation.support.DonationDispositionLocks;
import com.company.project.module.donation.support.DonationDispositionLocks.CampaignPair;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.donation.support.DonationPaymentEligibility;
import com.company.project.module.donation.support.DonationPaymentEligibility.EligibleAccount;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.user.entity.User;
import com.company.project.module.eventfinance.support.EventCollectionWindow;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DonationFinancialServiceImpl implements DonationFinancialService {
    private static final SecureRandom PAYMENT_RANDOM = new SecureRandom();
    private static final String PAYMENT_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private final DonationAuthorization auth;
    private final DonationFinancialAccess access;
    private final DonationConfigurationLocks locks;
    private final DonationDispositionLocks dispositionLocks;
    private final DonationBankPolicy policy;
    private final DonationRepository donations;
    private final DonationCampaignRepository campaigns;
    private final DonationCommandRepository commands;
    private final DonationFinancialEntryRepository entries;
    private final DonationBankTransactionRepository bankTransactions;
    private final DonationRefundRequestRepository requests;
    private final DonationSandboxRefundRepository sandboxRefunds;
    private final DonationProofRepository proofs;
    private final DonationPaymentIntentRepository paymentIntents;
    private final DonationPaymentEligibility paymentEligibility;
    private final SePayBankHubProperties sePayProperties;
    private final DonationFinancialMapper mapper;
    private final DonationNoticeWriter noticeWriter;
    private final EntityManager em;
    private final EventFinanceGate finance;

    @Override
    @Transactional
    public DonationCommandResponse create(Long callerId, Long clanId, Long campaignId, String key, DonationFinancialRequest r) {
        User caller = auth.caller(callerId);
        String digest = r.digest("CREATE_DONATION:" + clanId + ":" + campaignId);
        DonationCommandResponse replay = replay(caller, DonationFinancialAction.CREATE_DONATION, key, digest);
        if (replay != null) {
            return replay;
        }
        Clan clan = auth.reader(caller, clanId);
        DonationCampaign c = lockCampaign(clanId, campaignId);
        replay = replay(caller, DonationFinancialAction.CREATE_DONATION, key, digest);
        if (replay != null) {
            return replay;
        }
        var request = r.create();
        if (c.getVersion() != request.expectedCampaignVersion()
                || c.getFundAccountVersion() == null
                || c.getFundAccountVersion().getConfigVersion() != request.expectedFundAccountVersion()) {
            throw DonationException.versionConflict();
        }
        EligibleAccount paymentAccount = eligible(c, caller);
        LocalDateTime cutoff = finance.contribution(c,
                paymentAccount == null ? "LIVE" : paymentAccount.environment());
        LocalDateTime issuedAt = now().withNano(0);
        if (EventCollectionWindow.due(cutoff, issuedAt)) {
            throw EventFinanceException.collectionEnded();
        }
        Donation d = donations.saveAndFlush(Donation.builder().donor(caller).clan(clan).campaign(c)
                .event(c.getEvent()).fundAccountVersion(c.getFundAccountVersion()).recordOrigin(DonationRecordOrigin.MVP_RECORDED)
                .amount(request.amount()).currency("VND").message(request.message()).status(DonationStatus.PENDING)
                .confirmedAmount(BigDecimal.ZERO).refundedAmount(BigDecimal.ZERO).reservedRefundAmount(BigDecimal.ZERO)
                .allocatedAmount(BigDecimal.ZERO).build());
        if (paymentAccount != null) {
            sePayProperties.validate();
            LocalDateTime expiresAt = issuedAt.plusMinutes(sePayProperties.getPaymentExpiryMinutes());
            if (cutoff != null && cutoff.isBefore(expiresAt)) {
                expiresAt = cutoff;
            }
            paymentIntents.saveAndFlush(DonationPaymentIntent.builder().donation(d)
                    .fundAccountVersion(d.getFundAccountVersion()).environment(paymentAccount.environment())
                    .bankAccountXid(paymentAccount.bankAccountXid()).bankCode(paymentAccount.bankCode())
                    .accountNumber(paymentAccount.accountNumber()).holderName(paymentAccount.holderName())
                    .paymentCode(paymentCode()).amount(d.getAmount()).issuedAt(issuedAt)
                    .expiresAt(expiresAt).status("PENDING").build());
        }
        return record(caller, d, DonationFinancialAction.CREATE_DONATION, key, digest,
                DonationFinancialEntry.builder().kind("CREATE_DONATION").amount(d.getAmount()));
    }

    @Override
    @Transactional
    public DonationCommandResponse command(Long callerId, Long id, Long child, DonationFinancialAction action,
            String key, DonationFinancialRequest r) {
        User caller = auth.caller(callerId);
        String digest = r.digest(action + ":" + id + ":" + child);
        DonationCommandResponse replay = replay(caller, action, key, digest);
        if (replay != null) {
            return replay;
        }
        CampaignPair pair = null;
        if (action == DonationFinancialAction.DISPOSITION && "CHANGE_PURPOSE".equals(r.text("choice", 32, true))) {
            Donation visible = access.visible(id, caller);
            auth.reader(caller, visible.getClan().getId());
            pair = dispositionLocks.lock(id, r.requiredId("targetCampaignId"), callerId);
        }
        Donation d = access.lock(id, caller, action);
        replay = replay(caller, action, key, digest);
        if (replay != null) {
            return replay;
        }
        DonationFinancialAccess.version(d, r.version("expectedVersion"));
        if (Set.of(DonationFinancialAction.REQUEST_REFUND, DonationFinancialAction.APPROVE_REFUND,
                DonationFinancialAction.RECORD_REFUND, DonationFinancialAction.ADJUST,
                DonationFinancialAction.DISPOSITION).contains(action)) {
            finance.mutable(d);
        }
        DonationFinancialEntryBuilder entry = execute(caller, d, child, action, r, pair);
        // All native queries/provider decisions precede the first dirty entity; flush once before the journal.
        LocalDateTime touch = LocalDateTime.now(ZoneOffset.UTC);
        d.setUpdatedAt(Objects.equals(touch, d.getUpdatedAt()) ? touch.plusNanos(1000) : touch);
        donations.flush();
        return record(caller, d, action, key, digest, entry);
    }

    private DonationFinancialEntryBuilder execute(User caller, Donation d, Long child, DonationFinancialAction action,
            DonationFinancialRequest r, CampaignPair pair) {
        DonationFinancialEntryBuilder e = DonationFinancialEntry.builder().kind(action.name()).reason(r.text("reason", 2000, true));
        DonationAmounts money = amounts(d);
        switch (action) {
            case REVIEW -> {
                if (d.getStatus() != DonationStatus.PENDING) {
                    throw DonationException.stateConflict();
                }
                String decision = r.text("decision", 32, true);
                e.kind(decision).selfReviewed(caller.getId().equals(d.getDonor().getId()));
                if ("REJECT_CLAIM".equals(decision)) {
                    d.setStatus(DonationStatus.FAILED);
                } else {
                    BigDecimal amount = r.amount("amount", false);
                    DonationProof proof = proof(d, caller, r.requiredId("proofId"), DonationProofPurpose.REVIEW, null);
                    String fingerprint = fingerprint(d, r);
                    if (amount.compareTo(d.getAmount()) != 0) {
                        consent(d, r.id("mismatchConsentId"), amount, fingerprint);
                    }
                    LocalDateTime cutoff = finance.receiptCutoff(d.getCampaign());
                    if (EventCollectionWindow.due(cutoff, r.bankTime())) {
                        throw DonationException.stateConflict();
                    }
                    DonationBankTransaction bank = bank(d, caller, "IN", amount, r);
                    e.bankTransaction(bank).bankDirection("IN").proof(proof).proofPurpose(proof.getPurpose().name()).amount(amount);
                    apply(d, money.adjustConfirmed(amount));
                }
            }
            case REQUEST_REFUND -> {
                BigDecimal amount = r.amount("amount", false);
                if (amount.compareTo(money.availableUncommittedAmount()) > 0) {
                    throw DonationException.refundLimit();
                }
                String account = r.text("destinationAccountNumber", 64, false);
                if (paymentIntents.findByDonationId(d.getId()).isPresent() && account == null) {
                    throw DonationException.invalidRequest();
                }
                DonationRefundRequest request = requests.saveAndFlush(DonationRefundRequest.builder().donation(d)
                        .requestReason(r.text("reason", 2000, true))
                        .destinationBankCode(r.text("destinationBankCode", 20, false))
                        .destinationAccountNumber(account).destinationHolderName(r.text("destinationHolderName", 120, false))
                        .requestedAmount(amount).approvedAmount(BigDecimal.ZERO).completedAmount(BigDecimal.ZERO)
                        .releasedAmount(BigDecimal.ZERO).status(RefundRequestStatus.REQUESTED).build());
                e.refundRequest(request).amount(amount);
            }
            case APPROVE_REFUND, WITHDRAW_REFUND, RELEASE_REFUND, RECORD_REFUND -> {
                DonationRefundRequest request = request(d, child, r.version("expectedRequestVersion"));
                if ((action == DonationFinancialAction.RELEASE_REFUND || action == DonationFinancialAction.RECORD_REFUND)
                        && sandboxRefunds.existsByRequestIdAndStatusNot(child, "CONFIRMED")) {
                    throw DonationException.stateConflict();
                }
                RefundReservation reservation = reservation(request);
                e.refundRequest(request);
                if (action == DonationFinancialAction.APPROVE_REFUND) {
                    if (!"REJECT".equals(r.text("decision", 16, true))) {
                        finance.reserveBank(d, r.amount("amount", false));
                    }
                    request.setDecisionReason(r.text("reason", 2000, true));
                    if ("REJECT".equals(r.text("decision", 16, true))) {
                        reservation = reservation.rejectOrWithdraw(RefundRequestStatus.REJECTED);
                        e.kind("REJECT_REFUND");
                    } else {
                        BigDecimal amount = r.amount("amount", false);
                        reservation = reservation.approve(amount);
                        money = money.reserveRefund(amount);
                        e.amount(amount);
                    }
                } else if (action == DonationFinancialAction.WITHDRAW_REFUND) {
                    reservation = reservation.rejectOrWithdraw(RefundRequestStatus.WITHDRAWN);
                } else if (action == DonationFinancialAction.RELEASE_REFUND) {
                    BigDecimal released = reservation.outstanding();
                    reservation = reservation.release();
                    money = money.releaseRefund(released);
                    e.amount(released);
                } else {
                    BigDecimal amount = r.amount("amount", false);
                    reservation = reservation.transfer(amount);
                    money = money.completeRefund(amount);
                    DonationProof proof = proof(d, caller, r.requiredId("proofId"), DonationProofPurpose.REFUND_TRANSFER, child);
                    DonationBankTransaction bank = bank(d, caller, "OUT", amount, r);
                    e.kind("REFUND_TRANSFER").bankTransaction(bank).bankDirection("OUT").proof(proof)
                            .proofPurpose(proof.getPurpose().name()).amount(amount);
                }
                request.setApprovedAmount(reservation.approved());
                request.setCompletedAmount(reservation.completed());
                request.setReleasedAmount(reservation.released());
                request.setStatus(reservation.status());
                apply(d, money);
            }
            case OPEN_ISSUE -> e.issueState("OPEN");
            case REVIEW_ISSUE -> {
                DonationFinancialEntry root = entries.findByIdAndDonationId(child, d.getId()).orElseThrow(DonationAuthorization::notFound);
                if (!"OPEN_ISSUE".equals(root.getKind())) {
                    throw DonationException.invalidReference();
                }
                String current = entries.findFirstByParentEntryIdOrderByIdDesc(child).map(DonationFinancialEntry::getIssueState).orElse("OPEN");
                String next = r.text("state", 32, true);
                if ("RESOLVED".equals(current) || current.equals(next)
                        || ("OPEN".equals(current) && !"UNDER_REVIEW".equals(next))) {
                    throw DonationException.stateConflict();
                }
                e.parentEntryId(child).issueState(next);
            }
            case AMOUNT_CONSENT -> e.amount(r.amount("amount", true)).referenceDigest(fingerprint(d, r));
            case ADJUST -> {
                DonationFinancialEntry original = entries.findFirstByDonationIdAndKindInOrderByIdAsc(d.getId(),
                        Set.of("CONFIRM_RECEIPT", "SEPAY_RECEIPT"))
                        .orElseThrow(DonationException::stateConflict);
                DonationBankTransaction bank = original.getBankTransaction();
                BigDecimal amount = r.amount("correctedAmount", true);
                if (amount.compareTo(d.getConfirmedAmount()) < 0) {
                    finance.reserveBank(d, d.getConfirmedAmount().subtract(amount));
                }
                String fingerprint = bankFingerprint(bank);
                consent(d, r.requiredId("mismatchConsentId"), amount, fingerprint);
                DonationProof proof = proof(d, caller, r.requiredId("proofId"), DonationProofPurpose.ADJUSTMENT, null);
                DonationAmounts corrected = money.adjustConfirmed(amount);
                e.parentEntryId(original.getId()).bankTransaction(bank).bankDirection("IN").proof(proof)
                        .proofPurpose(proof.getPurpose().name()).previousAmount(money.confirmedAmount()).amount(amount);
                apply(d, corrected);
            }
            case DISPOSITION -> {
                if (d.getCampaign().getStatus() != DonationCampaignStatus.CANCELLED || money.confirmedAmount().signum() == 0) {
                    throw DonationException.stateConflict();
                }
                if ("CHANGE_PURPOSE".equals(r.text("choice", 32, true))) {
                    if (pair == null || !d.getCampaign().getId().equals(pair.source().getId())
                            || pair.source().getVersion() != r.version("expectedCampaignVersion")
                            || pair.target().getVersion() != r.version("expectedTargetCampaignVersion")) {
                        throw DonationException.versionConflict();
                    }
                    eligible(pair.target(), caller);
                    FundAccountIdentity source = identity(d);
                    if (!source.getId().equals(pair.target().getFundAccountVersion().getFundAccount().getIdentity().getId())) {
                        throw DonationException.invalidReference();
                    }
                    BigDecimal value = r.amount("amount", false);
                    finance.disposition(d, pair.target(), value);
                    DonationAmounts allocated = new DonationAmounts(money.declaredAmount(), money.confirmedAmount(), money.refundedAmount(),
                            money.reservedRefundAmount(), money.allocatedAmount().add(value));
                    e.targetCampaign(pair.target()).amount(value).sourceCampaignVersion(pair.source().getVersion())
                            .targetCampaignVersion(pair.target().getVersion());
                    apply(d, allocated);
                } else {
                    e.kind("REFUND_CHOICE");
                }
            }
            default -> throw DonationException.invalidRequest();
        }
        return e;
    }

    private DonationBankTransaction bank(Donation d, User caller, String direction, BigDecimal amount, DonationFinancialRequest r) {
        FundAccountIdentity identity = identity(d);
        var key = policy.identify(identity, direction, r.reference(), r.bankTime());
        if (r.bankTime().isAfter(now())) {
            throw DonationException.invalidRequest();
        }
        if (bankTransactions.existsByAccountIdentityIdAndDirectionAndReferenceNamespaceAndReferenceScopeAndReferenceValue(
                identity.getId(), direction, key.namespace(), key.scope(), r.reference())) {
            throw DonationException.commandConflict();
        }
        return bankTransactions.saveAndFlush(DonationBankTransaction.builder().donation(d).accountIdentity(identity)
                .recordedBy(caller).direction(direction).referenceNamespace(key.namespace()).referenceScope(key.scope())
                .referenceValue(r.reference()).amount(amount).bankOccurredAt(r.bankTime()).build());
    }

    private DonationProof proof(Donation d, User caller, Long id, DonationProofPurpose purpose, Long requestId) {
        DonationProof proof = proofs.findByIdAndDonationId(id, d.getId()).orElseThrow(DonationException::invalidReference);
        Long boundRequest = proof.getRefundRequest() == null ? null : proof.getRefundRequest().getId();
        if (proof.getPurpose() != purpose || !proof.getActor().getId().equals(caller.getId())
                || !Objects.equals(requestId, boundRequest) || entries.existsByProofId(id)) {
            throw DonationException.invalidReference();
        }
        return proof;
    }

    private DonationRefundRequest request(Donation d, Long child, long version) {
        DonationAuthorization.requireId(child);
        DonationRefundRequest request = requests.findByIdAndDonationId(child, d.getId()).orElseThrow(DonationAuthorization::notFound);
        em.refresh(request);
        if (request.getVersion() != version) {
            throw DonationException.versionConflict();
        }
        return request;
    }

    private RefundReservation reservation(DonationRefundRequest r) {
        return new RefundReservation(r.getRequestedAmount(), r.getApprovedAmount(), r.getCompletedAmount(), r.getReleasedAmount(), r.getStatus());
    }

    private void consent(Donation d, Long id, BigDecimal amount, String fingerprint) {
        if (id == null) {
            throw DonationException.stateConflict();
        }
        DonationFinancialEntry consent = entries.findByIdAndDonationId(id, d.getId()).orElseThrow(DonationException::stateConflict);
        if (!"AMOUNT_CONSENT".equals(consent.getKind()) || !consent.getActor().getId().equals(d.getDonor().getId())
                || consent.getAmount().compareTo(amount) != 0 || !fingerprint.equals(consent.getReferenceDigest())
                || consent.getResultVersion() != d.getVersion()) {
            throw DonationException.stateConflict();
        }
    }

    private String fingerprint(Donation d, DonationFinancialRequest r) {
        var providerReceipt = entries.findFirstByDonationIdAndKindOrderByIdAsc(d.getId(), "SEPAY_RECEIPT");
        if (providerReceipt.isPresent()) {
            DonationBankTransaction bank = providerReceipt.get().getBankTransaction();
            if (!bank.getReferenceValue().equals(r.reference()) || !bank.getBankOccurredAt().equals(r.bankTime())) {
                throw DonationException.invalidReference();
            }
            return bankFingerprint(bank);
        }
        FundAccountIdentity account = identity(d);
        var key = policy.identify(account, "IN", r.reference(), r.bankTime());
        return DonationFinancialRequest.hash(account.getId() + ":IN:" + key.namespace() + ":" + key.scope()
                + ":" + r.reference() + ":" + r.bankTime());
    }

    private String bankFingerprint(DonationBankTransaction b) {
        return DonationFinancialRequest.hash(b.getAccountIdentity().getId() + ":" + b.getDirection() + ":"
                + b.getReferenceNamespace() + ":" + b.getReferenceScope() + ":" + b.getReferenceValue() + ":" + b.getBankOccurredAt());
    }

    private DonationCampaign lockCampaign(Long clan, Long id) {
        DonationAuthorization.requireId(id);
        var versions = em.createNativeQuery("select version from donation_campaigns where id=:id and clan_id=:clan")
                .setParameter("id", id).setParameter("clan", clan).getResultList();
        if (versions.isEmpty()) {
            throw DonationAuthorization.notFound();
        }
        return locks.campaign(clan, id, ((Number) versions.get(0)).longValue(), null, null);
    }

    private EligibleAccount eligible(DonationCampaign c, User caller) {
        auth.reader(caller, c.getClan().getId());
        if (c.getStatus() != DonationCampaignStatus.OPEN || c.getFundAccountVersion() == null
                || !new DonationWindow(c.getOpensAt(), c.getClosesAt()).contains(now())) {
            throw DonationException.stateConflict();
        }
        var account = c.getFundAccountVersion().getFundAccount();
        if (!account.isEnabled() || account.getVersion() != c.getFundAccountVersion().getConfigVersion()) {
            throw DonationException.stateConflict();
        }
        locks.attachEvent(c.getClan().getId(), c.getEvent() == null ? null : c.getEvent().getId(), true);
        if (paymentEligibility.enabled()) {
            return paymentEligibility.requireEligible(c);
        }
        policy.requireSource(account.getIdentity());
        return null;
    }

    private String paymentCode() {
        StringBuilder code = new StringBuilder("VL");
        for (int i = 0; i < 16; i++) {
            code.append(PAYMENT_ALPHABET.charAt(PAYMENT_RANDOM.nextInt(PAYMENT_ALPHABET.length())));
        }
        return code.toString();
    }

    private DonationCommandResponse replay(User caller, DonationFinancialAction action, String key, String digest) {
        var found = commands.findByPrincipalIdAndOperationAndIdempotencyKey(caller.getId(), DonationCommandOperation.valueOf(action.name()), key);
        if (found.isEmpty()) {
            return null;
        }
        DonationCommand command = found.get();
        if (!command.getRequestDigest().equals(digest)) {
            throw DonationException.commandConflict();
        }
        Donation d = access.visible(command.getDonation().getId(), caller);
        if (Set.of(DonationFinancialAction.REVIEW, DonationFinancialAction.APPROVE_REFUND, DonationFinancialAction.RELEASE_REFUND,
                DonationFinancialAction.RECORD_REFUND, DonationFinancialAction.REVIEW_ISSUE, DonationFinancialAction.ADJUST).contains(action)) {
            access.requireOwner(d, caller);
        }
        DonationFinancialEntry entry = entries.findByDonationIdAndResultVersion(d.getId(), command.getResultVersion()).orElseThrow(DonationException::stateConflict);
        return new DonationCommandResponse(mapper.donation(d), mapper.entry(entry));
    }

    private DonationCommandResponse record(User caller, Donation d, DonationFinancialAction action, String key,
            String digest, DonationFinancialEntryBuilder builder) {
        DonationFinancialEntry entry = entries.saveAndFlush(builder.donation(d).actor(caller).resultVersion(d.getVersion()).build());
        commands.saveAndFlush(DonationCommand.builder().principal(caller).operation(DonationCommandOperation.valueOf(action.name()))
                .idempotencyKey(key).requestDigest(digest).donation(d).resultVersion(d.getVersion()).build());
        noticeWriter.financial(entry);
        em.refresh(d);
        entry.setCreatedAt(em.createQuery("select e.createdAt from DonationFinancialEntry e where e.id=:id", LocalDateTime.class)
                .setParameter("id", entry.getId()).getSingleResult());
        return new DonationCommandResponse(mapper.donation(d), mapper.entry(entry));
    }

    private DonationAmounts amounts(Donation d) {
        return new DonationAmounts(d.getAmount(), d.getConfirmedAmount(), d.getRefundedAmount(), d.getReservedRefundAmount(), d.getAllocatedAmount());
    }

    private void apply(Donation d, DonationAmounts money) {
        d.setConfirmedAmount(money.confirmedAmount());
        d.setRefundedAmount(money.refundedAmount());
        d.setReservedRefundAmount(money.reservedRefundAmount());
        d.setAllocatedAmount(money.allocatedAmount());
        if (money.confirmedAmount().signum() > 0) {
            d.setStatus(money.refundedAmount().compareTo(money.confirmedAmount()) == 0 ? DonationStatus.REFUNDED : DonationStatus.SUCCESS);
        } else if (d.getStatus() != DonationStatus.PENDING) {
            d.setStatus(DonationStatus.FAILED);
        }
    }

    private FundAccountIdentity identity(Donation d) {
        return d.getFundAccountVersion().getFundAccount().getIdentity();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE);
    }

    private Pageable page(DonationListRequest p) {
        return PageRequest.of(p.page(), p.size(), Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DonationResponse detail(Long caller, Long id) {
        return mapper.donation(access.visible(id, auth.caller(caller)));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<DonationResponse> mine(Long caller, DonationListRequest p) {
        auth.caller(caller);
        var page = donations.findByDonorId(caller, page(p)).map(mapper::donation);
        return PageResponse.from(page, page.getContent());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<DonationResponse> ledger(Long caller, Long clan, DonationListRequest p) {
        auth.owner(auth.caller(caller), clan);
        var page = donations.findByClanId(clan, page(p)).map(mapper::donation);
        return PageResponse.from(page, page.getContent());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<DonationEntryResponse> history(Long caller, Long id, DonationListRequest p, boolean issues) {
        access.visible(id, auth.caller(caller));
        var page = (issues ? entries.findByDonationIdAndKind(id, "OPEN_ISSUE", page(p)) : entries.findByDonationId(id, page(p)))
                .map(e -> issues ? mapper.entry(e, entries.findFirstByParentEntryIdOrderByIdDesc(e.getId())
                        .map(DonationFinancialEntry::getIssueState).orElse("OPEN")) : mapper.entry(e));
        return PageResponse.from(page, page.getContent());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<DonationRefundResponse> refunds(Long caller, Long id, DonationListRequest p) {
        access.visible(id, auth.caller(caller));
        var page = requests.findByDonationId(id, page(p)).map(mapper::refund);
        return PageResponse.from(page, page.getContent());
    }

    @Override
    @Transactional
    public DonationInstructionsResponse instructions(Long callerId, Long id) {
        User caller = auth.caller(callerId);
        Donation visible = access.visible(id, caller);
        if (!visible.getDonor().getId().equals(callerId) || visible.getCampaign() == null) {
            throw new AccessDeniedException("Donation operation is unavailable for this account");
        }
        auth.reader(caller, visible.getClan().getId());
        DonationCampaign campaign = lockCampaign(visible.getClan().getId(), visible.getCampaign().getId());
        Donation d = access.lockProof(id, caller, false);
        if (d.getStatus() != DonationStatus.PENDING) {
            throw DonationException.stateConflict();
        }
        EligibleAccount account = eligible(campaign, caller);
        if (!d.getFundAccountVersion().getId().equals(campaign.getFundAccountVersion().getId())) {
            throw DonationException.stateConflict();
        }
        var snapshot = d.getFundAccountVersion();
        var identity = snapshot.getFundAccount().getIdentity();
        if (account != null) {
            DonationPaymentIntent intent = paymentIntents.findByDonationId(id).orElseThrow(DonationException::stateConflict);
            if (!"PENDING".equals(intent.getStatus()) || !now().isBefore(intent.getExpiresAt())
                    || !intent.getFundAccountVersion().getId().equals(snapshot.getId())
                    || !intent.getEnvironment().equals(account.environment())
                    || !intent.getBankAccountXid().equals(account.bankAccountXid())) {
                throw DonationException.stateConflict();
            }
            String transferContent = SePayQr.content(intent.getBankCode(), intent.getPaymentCode());
            String qrUrl = SePayQr.url(intent.getAccountNumber(), intent.getBankCode(), intent.getAmount(), transferContent);
            return new DonationInstructionsResponse(snapshot.getId(), intent.getBankCode(), intent.getAccountNumber(),
                    intent.getHolderName(), "SEPAY_LINKED_ACCOUNT", intent.getPaymentCode(), transferContent,
                    intent.getAmount().setScale(0), qrUrl, intent.getExpiresAt());
        }
        return new DonationInstructionsResponse(snapshot.getId(), identity.getBankSource(), identity.getAccountNumber(),
                snapshot.getHolderName(), "OWNER_DECLARED_NOT_BANK_VERIFIED");
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DonationSummaryResponse summary(Long callerId, Long clanId, Long id) {
        User caller = auth.caller(callerId);
        Clan clan = auth.reader(caller, clanId);
        campaigns.findVisibleById(clanId, id, auth.isOwner(caller, clan)).orElseThrow(DonationAuthorization::notFound);
        Object[] sums = donations.totals(id).get(0);
        BigDecimal gross = (BigDecimal) sums[0];
        BigDecimal refund = (BigDecimal) sums[1];
        BigDecimal reserved = (BigDecimal) sums[2];
        BigDecimal allocated = (BigDecimal) sums[3];
        BigDecimal incoming = donations.allocationIn(id);
        String basis = paymentEligibility.enabled() || entries.existsByDonationCampaignIdAndSource(id, "SEPAY")
                ? "RECORDED_RECEIPTS_NOT_BANK_BALANCE" : "OWNER_RECONCILED_NOT_BANK_BALANCE";
        return new DonationSummaryResponse(gross, refund, reserved, allocated, incoming, gross.subtract(refund),
                gross.subtract(refund).add(incoming).subtract(allocated), basis);
    }
}
