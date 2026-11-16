package com.company.project.module.donation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.dto.request.SandboxPaymentRequest;
import com.company.project.module.donation.dto.response.SandboxPaymentResponse;
import com.company.project.module.donation.dto.response.SandboxPaymentStateResponse;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationSandboxPayment;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.SandboxPaymentMapper;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.DonationSandboxPaymentRepository;
import com.company.project.module.donation.service.DonationSandboxPaymentService;
import com.company.project.module.donation.service.DonationFinancialService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.Instant;
import com.company.project.module.donation.model.DonationWindow;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** A durable, single Sandbox POST per donation. Only the existing SePay inbox can confirm money. */
@Service
public class DonationSandboxPaymentServiceImpl implements DonationSandboxPaymentService {
    private final DonationFinancialService financial;
    private final DonationAuthorization auth;
    private final DonationFinancialAccess access;
    private final DonationRepository donations;
    private final DonationPaymentIntentRepository intents;
    private final DonationSandboxPaymentRepository attempts;
    private final SePayBankAccountAccess eligibility;
    private final SePayBankHubClient client;
    private final SePayBankHubProperties properties;
    private final SandboxPaymentMapper mapper;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public DonationSandboxPaymentServiceImpl(DonationFinancialService financial, DonationAuthorization auth, DonationFinancialAccess access,
            DonationRepository donations, DonationPaymentIntentRepository intents,
            DonationSandboxPaymentRepository attempts, SePayBankAccountAccess eligibility,
            SePayBankHubClient client, SePayBankHubProperties properties, SandboxPaymentMapper mapper,
            EntityManager em, PlatformTransactionManager manager) {
        this.financial = financial;
        this.auth = auth;
        this.access = access;
        this.donations = donations;
        this.intents = intents;
        this.attempts = attempts;
        this.eligibility = eligibility;
        this.client = client;
        this.properties = properties;
        this.mapper = mapper;
        this.em = em;
        this.tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setTimeout(10);
    }

    @Override
    @Transactional(readOnly = true)
    public SandboxPaymentStateResponse state(Long callerId, Long donationId) {
        Donation d = own(callerId, donationId);
        var intent = intents.findByDonationId(donationId);
        boolean enabled = sandbox() && intent.isPresent()
                && "SANDBOX".equals(intent.get().getEnvironment())
                && intent.get().getAccountNumber().equals(d.getFundAccountVersion().getFundAccount()
                        .getIdentity().getAccountNumber());
        return new SandboxPaymentStateResponse(enabled,
                intent.map(i -> i.getEnvironment()).orElse(properties.getEnvironment()),
                attempts.findByDonationId(donationId).map(mapper::response).orElse(null));
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public SandboxPaymentResponse initiate(Long callerId, Long donationId, String key, SandboxPaymentRequest body) {
        if (!sandbox()) {
            throw DonationException.sepayUnavailable();
        }
        Prepared prepared = tx.execute(status -> prepare(callerId, donationId, key, body));
        if (!prepared.created()) {
            return tx.execute(status -> mapper.response(attempts.findById(prepared.id()).orElseThrow()));
        }
        String providerId = null;
        try {
            // No sender number is sent to SePay: its API does not verify a sender or debit it.
            providerId = client.simulateSandboxCredit(prepared.account(), prepared.amount(), prepared.code());
        } catch (RuntimeException ignored) {
            // The remote POST may have succeeded. Never issue another POST for this donation.
        }
        String submittedId = providerId;
        return tx.execute(status -> {
            DonationSandboxPayment attempt = em.find(DonationSandboxPayment.class, prepared.id(),
                    LockModeType.PESSIMISTIC_WRITE);
            em.refresh(attempt);
            if ("SUBMITTING".equals(attempt.getStatus())) {
                attempt.setStatus(submittedId == null ? "UNKNOWN" : "SUBMITTED");
                attempt.setProviderTransactionId(submittedId);
            }
            return mapper.response(attempt);
        });
    }

    private Prepared prepare(Long callerId, Long donationId, String key, SandboxPaymentRequest body) {
        Donation d = own(callerId, donationId);
        String digest = DonationFinancialRequest.hash(donationId + ":" + body);
        var previous = attempts.findByActorIdAndIdempotencyKey(callerId, key);
        if (previous.isPresent()) {
            return replay(previous.get(), digest);
        }
        User caller = auth.caller(callerId);
        auth.reader(caller, d.getClan().getId());
        // Reuse the QR intake gate and its reference/campaign/donation lock order.
        financial.instructions(callerId, donationId);
        donations.lockDonor(donationId, callerId).orElseThrow(DonationAuthorization::notFound);
        em.refresh(d);
        previous = attempts.findByActorIdAndIdempotencyKey(callerId, key);
        if (previous.isPresent()) {
            return replay(previous.get(), digest);
        }
        if (attempts.findByDonationId(donationId).isPresent()) {
            throw DonationException.stateConflict();
        }
        DonationFinancialAccess.version(d, body.expectedVersion());
        var intent = intents.findByDonationId(donationId).orElseThrow(DonationException::stateConflict);
        em.refresh(intent);
        LocalDateTime issued = LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE).truncatedTo(ChronoUnit.MICROS);
        if (d.getRecordOrigin() != DonationRecordOrigin.MVP_RECORDED || d.getStatus() != DonationStatus.PENDING
                || !"PENDING".equals(intent.getStatus()) || !"SANDBOX".equals(intent.getEnvironment())
                || !issued.isBefore(intent.getExpiresAt())
                || !intent.getAccountNumber().equals(d.getFundAccountVersion().getFundAccount()
                        .getIdentity().getAccountNumber())) {
            throw DonationException.stateConflict();
        }
        var account = eligibility.requireEligible(d.getFundAccountVersion());
        if (!"SANDBOX".equals(account.environment())
                || !account.bankAccountXid().equals(intent.getBankAccountXid())
                || !account.accountNumber().equals(intent.getAccountNumber())) {
            throw DonationException.stateConflict();
        }
        DonationSandboxPayment attempt = attempts.saveAndFlush(DonationSandboxPayment.builder()
                .donationId(donationId).intentId(intent.getId()).actorId(callerId)
                .idempotencyKey(key).requestDigest(digest).environment("SANDBOX")
                .senderAccountNumber(body.senderAccountNumber()).bankAccountXid(intent.getBankAccountXid())
                .accountNumber(intent.getAccountNumber()).paymentCode(intent.getPaymentCode())
                .amount(intent.getAmount()).issuedAt(issued).expiresAt(intent.getExpiresAt())
                .status("SUBMITTING").build());
        return new Prepared(attempt.getId(), true, attempt.getBankAccountXid(), attempt.getAmount(), attempt.getPaymentCode());
    }

    private Donation own(Long caller, Long donation) {
        Donation d = access.visible(donation, auth.caller(caller));
        if (!d.getDonor().getId().equals(caller)) {
            throw new AccessDeniedException("Sandbox payment is available only for this donation's donor");
        }
        return d;
    }

    private Prepared replay(DonationSandboxPayment previous, String digest) {
        if (!previous.getRequestDigest().equals(digest)) {
            throw DonationException.commandConflict();
        }
        return new Prepared(previous.getId(), false, null, null, null);
    }

    private boolean sandbox() {
        return properties.isEnabled() && "SANDBOX".equals(properties.getEnvironment());
    }

    private record Prepared(Long id, boolean created, String account, BigDecimal amount, String code) {}
}
