package com.company.project.module.donation.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.dto.request.SandboxRefundRequest;
import com.company.project.module.donation.dto.response.SandboxRefundResponse;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationBankTransaction;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.entity.DonationSandboxRefund;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.DonationAmounts;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.model.RefundProcessingResult;
import com.company.project.module.donation.model.RefundReservation;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRefundRequestRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.DonationSandboxRefundRepository;
import com.company.project.module.donation.service.DonationSandboxRefundService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.user.entity.User;
import com.company.project.module.eventfinance.support.EventFinanceGate;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Only provider-generated SANDBOX debits settle these attempts. This service never orders a real
 * payout.
 */
@Service
public class DonationSandboxRefundServiceImpl implements DonationSandboxRefundService {
    private static final Pattern CODE = Pattern.compile("(?<![A-Z0-9])RF[A-Z0-9]{16}(?![A-Z0-9])");
    private final DonationAuthorization auth;
    private final DonationFinancialAccess access;
    private final DonationSandboxRefundRepository attempts;
    private final DonationRefundRequestRepository requests;
    private final DonationPaymentIntentRepository intents;
    private final DonationRepository donations;
    private final DonationBankTransactionRepository banks;
    private final DonationFinancialEntryRepository entries;
    private final SePayBankAccountAccess eligibility;
    private final SePayBankHubClient client;
    private final SePayBankHubProperties properties;
    private final DonationNoticeWriter notices;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final EventFinanceGate finance;

    public DonationSandboxRefundServiceImpl(
            DonationAuthorization auth,
            DonationFinancialAccess access,
            DonationSandboxRefundRepository attempts,
            DonationRefundRequestRepository requests,
            DonationPaymentIntentRepository intents,
            DonationRepository donations,
            DonationBankTransactionRepository banks,
            DonationFinancialEntryRepository entries,
            SePayBankAccountAccess eligibility,
            SePayBankHubClient client,
            SePayBankHubProperties properties,
            DonationNoticeWriter notices,
            EntityManager em,
            PlatformTransactionManager manager,
            EventFinanceGate finance) {
        this.auth = auth;
        this.access = access;
        this.attempts = attempts;
        this.requests = requests;
        this.intents = intents;
        this.donations = donations;
        this.banks = banks;
        this.entries = entries;
        this.eligibility = eligibility;
        this.client = client;
        this.properties = properties;
        this.notices = notices;
        this.em = em;
        this.finance = finance;
        this.tx = new TransactionTemplate(manager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setTimeout(10);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SandboxRefundResponse initiate(
            Long caller, Long donationId, Long requestId, String key, SandboxRefundRequest body) {
        requireSandbox();
        Prepared prepared = tx.execute(status -> prepare(caller, donationId, requestId, key, body));
        if (!prepared.created()) {
            return tx.execute(status -> response(attempts.findById(prepared.id()).orElseThrow()));
        }
        // The attempt is durable before HTTP. Never replay an ambiguous provider POST.
        String providerId = null;
        try {
            providerId =
                    client.simulateSandboxDebit(prepared.account(), body.amount(), prepared.code());
        } catch (RuntimeException ignored) {
            // A timeout or malformed response does not establish that the remote creation failed.
        }
        String confirmedProviderId = providerId;
        return tx.execute(
                status -> {
                    DonationSandboxRefund attempt =
                            em.find(
                                    DonationSandboxRefund.class,
                                    prepared.id(),
                                    LockModeType.PESSIMISTIC_WRITE);
                    em.refresh(attempt);
                    if (!"CONFIRMED".equals(attempt.getStatus())) {
                        attempt.setStatus(confirmedProviderId == null ? "UNKNOWN" : "SUBMITTED");
                        attempt.setProviderTransactionId(confirmedProviderId);
                    }
                    return response(attempt);
                });
    }

    private Prepared prepare(
            Long callerId, Long donationId, Long requestId, String key, SandboxRefundRequest body) {
        User caller = auth.caller(callerId);
        Donation visible = access.visible(donationId, caller);
        auth.owner(caller, visible.getClan().getId());
        String digest = DonationFinancialRequest.hash(donationId + ":" + requestId + ":" + body);
        var previous = attempts.findByActorIdAndIdempotencyKey(callerId, key);
        if (previous.isPresent()) {
            if (!previous.get().getRequestDigest().equals(digest)) {
                throw DonationException.commandConflict();
            }
            return new Prepared(previous.get().getId(), false, null, null);
        }
        em.find(
                DonationCampaign.class,
                visible.getCampaign().getId(),
                LockModeType.PESSIMISTIC_WRITE);
        Donation d = access.lock(donationId, caller, DonationFinancialAction.REVIEW);
        previous = attempts.findByActorIdAndIdempotencyKey(callerId, key);
        if (previous.isPresent()) {
            if (!previous.get().getRequestDigest().equals(digest)) {
                throw DonationException.commandConflict();
            }
            return new Prepared(previous.get().getId(), false, null, null);
        }
        DonationFinancialAccess.version(d, body.expectedVersion());
        DonationRefundRequest request =
                requests.findByIdAndDonationId(requestId, donationId)
                        .orElseThrow(DonationAuthorization::notFound);
        em.refresh(request);
        if (request.getVersion() != body.expectedRequestVersion()) {
            throw DonationException.versionConflict();
        }
        RefundReservation reservation = reservation(request);
        reservation.transfer(
                body.amount()); // Check the approved, still reserved amount under the donation
        // lock.
        if (request.getDestinationAccountNumber() == null
                || attempts.existsByRequestIdAndStatusNot(requestId, "CONFIRMED")) {
            throw DonationException.stateConflict();
        }
        var intent =
                intents.findByDonationId(donationId).orElseThrow(DonationException::stateConflict);
        if (!"SANDBOX".equals(intent.getEnvironment()) || !"PAID".equals(intent.getStatus())) {
            throw DonationException.stateConflict();
        }
        var account = eligibility.requireEligible(d.getFundAccountVersion());
        if (!"SANDBOX".equals(account.environment())
                || !account.bankAccountXid().equals(intent.getBankAccountXid())) {
            throw DonationException.stateConflict();
        }
        String code =
                "RF"
                        + UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .substring(0, 16)
                                .toUpperCase(Locale.ROOT);
        LocalDateTime issued = now().withNano(0);
        DonationSandboxRefund attempt =
                attempts.saveAndFlush(
                        DonationSandboxRefund.builder()
                                .request(request)
                                .actorId(callerId)
                                .idempotencyKey(key)
                                .requestDigest(digest)
                                .transferCode(code)
                                .bankAccountXid(intent.getBankAccountXid())
                                .accountNumber(
                                        d.getFundAccountVersion()
                                                .getFundAccount()
                                                .getIdentity()
                                                .getAccountNumber())
                                .amount(body.amount())
                                .issuedAt(issued)
                                .expiresAt(issued.plusMinutes(30))
                                .status("SUBMITTING")
                                .build());
        return new Prepared(attempt.getId(), true, attempt.getBankAccountXid(), code);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SandboxRefundResponse> list(Long caller, Long donationId, Long requestId) {
        access.visible(donationId, auth.caller(caller));
        requests.findByIdAndDonationId(requestId, donationId)
                .orElseThrow(DonationAuthorization::notFound);
        return attempts.findByRequestIdOrderByIdDesc(requestId).stream()
                .map(this::response)
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RefundProcessingResult process(SePayBankEvent event) {
        if (!"SANDBOX".equals(event.getEnvironment()) || !"debit".equals(event.getTransferType())) {
            return null;
        }
        Matcher matcher = CODE.matcher(event.getContent());
        if (!matcher.find()) {
            return null;
        }
        String code = matcher.group();
        if (matcher.find()) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "AMBIGUOUS_REFUND_CODE");
        }
        if (!code.equals(event.getContent())) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "REFUND_CODE_MISMATCH");
        }
        DonationSandboxRefund candidate = attempts.findByTransferCode(code).orElse(null);
        if (candidate == null) {
            return null;
        }
        Long donationId = candidate.getRequest().getDonation().getId();
        Donation scope = donations.findById(donationId).orElseThrow();
        em.find(Clan.class, scope.getClan().getId(), LockModeType.PESSIMISTIC_READ);
        em.find(
                DonationCampaign.class,
                scope.getCampaign().getId(),
                LockModeType.PESSIMISTIC_WRITE);
        em.createNativeQuery("select id from donations where id=:id for update")
                .setParameter("id", donationId)
                .getResultList();
        Donation d = donations.findById(donationId).orElseThrow();
        em.refresh(d);
        DonationRefundRequest request =
                requests.findById(candidate.getRequest().getId()).orElseThrow();
        em.refresh(request);
        DonationSandboxRefund attempt =
                em.find(
                        DonationSandboxRefund.class,
                        candidate.getId(),
                        LockModeType.PESSIMISTIC_WRITE);
        em.refresh(attempt);
        if (!attempt.getBankAccountXid().equals(event.getBankAccountXid())
                || !attempt.getAccountNumber().equals(event.getAccountNumber())) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "REFUND_ACCOUNT_MISMATCH");
        }
        // Bind only after both financial locks and account scope checks; never expose a foreign
        // donation in another account's queue.
        event.setDonationId(donationId);
        if ("CONFIRMED".equals(attempt.getStatus())) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "REFUND_ALREADY_COMPLETED");
        }
        if (finance.expenseReferenceUsed(d.getClan().getId(), event.getTransactionId())
                || finance.settled(d.getCampaign())) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "REFUND_TRANSACTION_MISMATCH");
        }
        if (attempt.getAmount().compareTo(event.getAmount()) != 0
                || attempt.getProviderTransactionId() != null
                        && !attempt.getProviderTransactionId().equals(event.getTransactionId())) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "REFUND_TRANSACTION_MISMATCH");
        }
        if (event.getBankOccurredAt().isBefore(attempt.getIssuedAt())
                || !event.getBankOccurredAt().isBefore(attempt.getExpiresAt())) {
            return new RefundProcessingResult("REVIEW_REQUIRED", "REFUND_TIME_MISMATCH");
        }
        if (event.getBankOccurredAt().isAfter(now())) {
            return new RefundProcessingResult("RECEIVED", "REFUND_AWAITING_BANK_TIME");
        }
        RefundReservation reservation = reservation(request).transfer(event.getAmount());
        DonationAmounts money =
                new DonationAmounts(
                                d.getAmount(),
                                d.getConfirmedAmount(),
                                d.getRefundedAmount(),
                                d.getReservedRefundAmount(),
                                d.getAllocatedAmount())
                        .completeRefund(event.getAmount());
        em.flush();
        DonationBankTransaction bank =
                banks.saveAndFlush(
                        DonationBankTransaction.builder()
                                .donation(d)
                                .accountIdentity(
                                        d.getFundAccountVersion().getFundAccount().getIdentity())
                                .source("SEPAY_SANDBOX")
                                .providerEventId(event.getId())
                                .direction("OUT")
                                .referenceNamespace("SEPAY_SANDBOX_REFUND")
                                .referenceScope(event.getBankAccountXid())
                                .referenceValue(event.getTransactionId())
                                .amount(event.getAmount())
                                .bankOccurredAt(event.getBankOccurredAt())
                                .build());
        request.setCompletedAmount(reservation.completed());
        request.setStatus(reservation.status());
        d.setRefundedAmount(money.refundedAmount());
        d.setReservedRefundAmount(money.reservedRefundAmount());
        d.setStatus(
                money.refundState().name().equals("FULL")
                        ? DonationStatus.REFUNDED
                        : DonationStatus.SUCCESS);
        LocalDateTime touch = LocalDateTime.now(ZoneOffset.UTC);
        d.setUpdatedAt(Objects.equals(touch, d.getUpdatedAt()) ? touch.plusNanos(1000) : touch);
        donations.flush();
        DonationFinancialEntry entry =
                entries.saveAndFlush(
                        DonationFinancialEntry.builder()
                                .donation(d)
                                .source("SEPAY_SANDBOX")
                                .providerEventId(event.getId())
                                .kind("SANDBOX_REFUND")
                                .refundRequest(request)
                                .bankTransaction(bank)
                                .bankDirection("OUT")
                                .amount(event.getAmount())
                                .resultVersion(d.getVersion())
                                .build());
        attempt.setStatus("CONFIRMED");
        attempt.setProviderTransactionId(event.getTransactionId());
        notices.financial(entry);
        return new RefundProcessingResult("CONFIRMED", "SANDBOX_REFUND_CONFIRMED");
    }

    private RefundReservation reservation(DonationRefundRequest r) {
        return new RefundReservation(
                r.getRequestedAmount(),
                r.getApprovedAmount(),
                r.getCompletedAmount(),
                r.getReleasedAmount(),
                r.getStatus());
    }

    private SandboxRefundResponse response(DonationSandboxRefund r) {
        return new SandboxRefundResponse(
                r.getId(),
                r.getRequest().getId(),
                r.getStatus(),
                "SANDBOX",
                r.getAmount(),
                r.getTransferCode());
    }

    private void requireSandbox() {
        if (!properties.isEnabled() || !"SANDBOX".equals(properties.getEnvironment())) {
            throw DonationException.sepayUnavailable();
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE);
    }

    private record Prepared(Long id, boolean created, String account, String code) {}
}
