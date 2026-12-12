package com.company.project.module.donation.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationProof;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.DonationFinancialMapper;
import com.company.project.module.donation.repository.DonationBankTransactionRepository;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.DonationCommandRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationProofRepository;
import com.company.project.module.donation.repository.DonationRefundRequestRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.repository.DonationSandboxRefundRepository;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationBankPolicy.BankKey;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.donation.support.DonationDispositionLocks;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.donation.support.DonationPaymentEligibility;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests command rejection before financial writes; native tests retain the locking guarantees. */
class DonationFinancialDecisionBoundaryTest {
    private final DonationAuthorization auth = mock(DonationAuthorization.class);
    private final DonationFinancialAccess access = mock(DonationFinancialAccess.class);
    private final DonationConfigurationLocks locks = mock(DonationConfigurationLocks.class);
    private final DonationBankPolicy policy = mock(DonationBankPolicy.class);
    private final DonationRepository donations = mock(DonationRepository.class);
    private final DonationCommandRepository commands = mock(DonationCommandRepository.class);
    private final DonationFinancialEntryRepository entries = mock(DonationFinancialEntryRepository.class);
    private final DonationBankTransactionRepository banks = mock(DonationBankTransactionRepository.class);
    private final DonationRefundRequestRepository refunds = mock(DonationRefundRequestRepository.class);
    private final DonationSandboxRefundRepository sandbox = mock(DonationSandboxRefundRepository.class);
    private final DonationProofRepository proofs = mock(DonationProofRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final EventFinanceGate finance = mock(EventFinanceGate.class);
    private final DonationFinancialServiceImpl service = new DonationFinancialServiceImpl(auth, access, locks,
            mock(DonationDispositionLocks.class), policy, donations, mock(DonationCampaignRepository.class), commands,
            entries, banks, refunds, sandbox, proofs, mock(DonationPaymentIntentRepository.class),
            mock(DonationPaymentEligibility.class), mock(SePayBankHubProperties.class), mock(DonationFinancialMapper.class),
            mock(DonationNoticeWriter.class), em, finance);
    private final ObjectMapper json = new ObjectMapper();
    private final User owner = User.builder().id(1L).build();
    private final User donor = User.builder().id(2L).build();
    private final Clan clan = Clan.builder().id(10L).owner(owner).build();
    private final LocalDateTime bankTime = LocalDateTime.of(2026, 1, 1, 9, 0);
    private FundAccount fund;
    private FundAccountVersion snapshot;
    private DonationCampaign campaign;
    private Donation donation;

    @BeforeEach
    void setup() {
        fund = FundAccount.builder().id(31L).clan(clan).enabled(true).identity(FundAccountIdentity.builder().id(33L).build()).build();
        snapshot = FundAccountVersion.builder().id(32L).clan(clan).fundAccount(fund).configVersion(0).build();
        campaign = DonationCampaign.builder().id(20L).clan(clan).status(DonationCampaignStatus.OPEN).fundAccountVersion(snapshot)
                .opensAt(LocalDateTime.of(2020, 1, 1, 0, 0)).build();
        donation = Donation.builder().id(3L).clan(clan).donor(donor).campaign(campaign).fundAccountVersion(snapshot)
                .amount(new BigDecimal("100")).confirmedAmount(BigDecimal.ZERO).refundedAmount(BigDecimal.ZERO)
                .reservedRefundAmount(BigDecimal.ZERO).allocatedAmount(BigDecimal.ZERO).status(DonationStatus.PENDING).build();
        when(auth.caller(1L)).thenReturn(owner);
        when(auth.reader(owner, 10L)).thenReturn(clan);
        when(access.lock(eq(3L), eq(owner), any())).thenReturn(donation);
        when(proofs.findByIdAndDonationId(40L, 3L)).thenReturn(Optional.of(proof(DonationProofPurpose.REVIEW, owner, null)));
        when(policy.identify(any(), any(), any(), any())).thenReturn(new BankKey("SYNTHETIC", "2026"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "purpose", "actor", "refund-bound", "consumed"})
    void receiptReviewCannotConsumeAProofFromAnotherActorPurposeOrRefund(String defect) {
        if (defect.equals("absent")) {
            when(proofs.findByIdAndDonationId(40L, 3L)).thenReturn(Optional.empty());
        } else {
            when(proofs.findByIdAndDonationId(40L, 3L)).thenReturn(Optional.of(proof(
                    defect.equals("purpose") ? DonationProofPurpose.DONOR_RECEIPT : DonationProofPurpose.REVIEW,
                    defect.equals("actor") ? donor : owner,
                    defect.equals("refund-bound") ? DonationRefundRequest.builder().id(50L).build() : null)));
            when(entries.existsByProofId(40L)).thenReturn(defect.equals("consumed"));
        }
        error("INVALID_DONATION_REFERENCE", () -> command(DonationFinancialAction.REVIEW, review()));
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-id", "absent", "kind", "actor", "amount", "fingerprint", "version"})
    void aMismatchedReceiptNeedsTheDonorsConsentForThisExactAmountReferenceAndVersion(String defect) {
        var body = review().put("amount", 90);
        if (!defect.equals("missing-id")) {
            body.put("mismatchConsentId", 50);
        }
        if (!defect.equals("absent")) {
            String fingerprint = DonationFinancialRequest.hash("33:IN:SYNTHETIC:2026:SYNTHETIC:" + bankTime);
            var consent = DonationFinancialEntry.builder().id(50L).donation(donation)
                    .kind(defect.equals("kind") ? "OPEN_ISSUE" : "AMOUNT_CONSENT")
                    .actor(defect.equals("actor") ? owner : donor).amount(new BigDecimal(defect.equals("amount") ? "89" : "90"))
                    .referenceDigest(defect.equals("fingerprint") ? "b".repeat(64) : fingerprint)
                    .resultVersion(defect.equals("version") ? 1 : 0).build();
            when(entries.findByIdAndDonationId(50L, 3L)).thenReturn(Optional.of(consent));
        }
        error("DONATION_STATE_CONFLICT", () -> command(DonationFinancialAction.REVIEW, body));
        noWrites();
    }

    @ParameterizedTest
    @EnumSource(value = DonationStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
    void anAlreadyDecidedDonationCannotBeReviewedAgain(DonationStatus state) {
        donation.setStatus(state);
        error("DONATION_STATE_CONFLICT", () -> command(DonationFinancialAction.REVIEW, review()));
        noWrites();
    }

    @ParameterizedTest
    @CsvSource({"OPEN,RESOLVED", "UNDER_REVIEW,UNDER_REVIEW", "RESOLVED,UNDER_REVIEW", "RESOLVED,RESOLVED"})
    void issueTransitionsCannotSkipReviewRepeatTheCurrentStateOrReopenAResolution(String current, String next) {
        when(entries.findByIdAndDonationId(60L, 3L)).thenReturn(Optional.of(DonationFinancialEntry.builder().id(60L).kind("OPEN_ISSUE").build()));
        if (!current.equals("OPEN")) {
            when(entries.findFirstByParentEntryIdOrderByIdDesc(60L)).thenReturn(Optional.of(DonationFinancialEntry.builder().issueState(current).build()));
        }
        error("DONATION_STATE_CONFLICT", () -> command(DonationFinancialAction.REVIEW_ISSUE, common().put("state", next)));
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-issue-kind", "refund-version", "release-in-flight", "record-in-flight", "refund-limit", "open-disposition", "unfunded-disposition", "bank-future", "receipt-cutoff"})
    void stateAndReferenceGuardsRejectCommandsBeforeRecordingAnyFinancialEffect(String defect) {
        DonationFinancialAction action = DonationFinancialAction.REVIEW;
        ObjectNode body = review();
        String code = "DONATION_STATE_CONFLICT";
        switch (defect) {
            case "wrong-issue-kind" -> {
                action = DonationFinancialAction.REVIEW_ISSUE;
                body = common().put("state", "UNDER_REVIEW");
                when(entries.findByIdAndDonationId(60L, 3L)).thenReturn(Optional.of(DonationFinancialEntry.builder().kind("AMOUNT_CONSENT").build()));
                code = "INVALID_DONATION_REFERENCE";
            }
            case "refund-version", "release-in-flight", "record-in-flight" -> {
                action = defect.equals("release-in-flight") ? DonationFinancialAction.RELEASE_REFUND
                        : defect.equals("record-in-flight") ? DonationFinancialAction.RECORD_REFUND : DonationFinancialAction.WITHDRAW_REFUND;
                body = action == DonationFinancialAction.RECORD_REFUND ? review() : common();
                body.put("expectedRequestVersion", 0).put("noOutstandingTransfer", true);
                when(refunds.findByIdAndDonationId(60L, 3L)).thenReturn(Optional.of(DonationRefundRequest.builder().id(60L)
                        .version(defect.equals("refund-version") ? 1 : 0).build()));
                when(sandbox.existsByRequestIdAndStatusNot(60L, "CONFIRMED")).thenReturn(true);
                if (defect.equals("refund-version")) {
                    code = "DONATION_VERSION_CONFLICT";
                }
            }
            case "refund-limit" -> {
                action = DonationFinancialAction.REQUEST_REFUND;
                body = common().put("amount", 1);
                code = "DONATION_REFUND_LIMIT";
            }
            case "open-disposition", "unfunded-disposition" -> {
                action = DonationFinancialAction.DISPOSITION;
                body = common().put("choice", "REFUND");
                campaign.setStatus(defect.equals("open-disposition") ? DonationCampaignStatus.OPEN : DonationCampaignStatus.CANCELLED);
            }
            case "bank-future" -> {
                body.put("bankOccurredAt", "2099-01-01T09:00:00");
                code = "INVALID_DONATION_REQUEST";
            }
            case "receipt-cutoff" -> when(finance.receiptCutoff(campaign)).thenReturn(bankTime);
            default -> throw new IllegalArgumentException(defect);
        }
        DonationFinancialAction requestedAction = action;
        ObjectNode requestedBody = body;
        error(code, () -> command(requestedAction, requestedBody));
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"campaign-version", "snapshot-absent", "snapshot-version", "account-disabled", "account-version", "future-window", "ended-window", "not-open"})
    void creatingADonationRequiresCurrentCampaignAndFundConfigurationInsideTheCollectionWindow(String defect) {
        Query query = mock(Query.class, RETURNS_SELF);
        when(query.getResultList()).thenReturn(List.of(0L));
        when(em.createNativeQuery(any(String.class))).thenReturn(query);
        when(locks.campaign(eq(10L), eq(20L), eq(0L), isNull(), isNull())).thenReturn(campaign);
        switch (defect) {
            case "campaign-version" -> campaign.setVersion(1);
            case "snapshot-absent" -> campaign.setFundAccountVersion(null);
            case "snapshot-version" -> campaign.setFundAccountVersion(FundAccountVersion.builder().id(32L).fundAccount(fund).configVersion(1).build());
            case "account-disabled" -> fund.setEnabled(false);
            case "account-version" -> fund.setVersion(1);
            case "future-window" -> campaign.setOpensAt(LocalDateTime.of(2099, 1, 1, 0, 0));
            case "ended-window" -> campaign.setClosesAt(LocalDateTime.of(2021, 1, 1, 0, 0));
            case "not-open" -> campaign.setStatus(DonationCampaignStatus.CLOSED);
            default -> throw new IllegalArgumentException(defect);
        }
        var body = json.createObjectNode().put("amount", 100).put("currency", "VND")
                .put("expectedCampaignVersion", 0).put("expectedFundAccountVersion", 0);
        String code = defect.startsWith("campaign") || defect.startsWith("snapshot") ? "DONATION_VERSION_CONFLICT" : "DONATION_STATE_CONFLICT";
        error(code, () -> service.create(1L, 10L, 20L, "SYNTHETIC_KEY", DonationFinancialRequest.fromJson(body, DonationFinancialAction.CREATE_DONATION)));
        verify(donations, never()).saveAndFlush(any());
        noWrites();
    }

    private void command(DonationFinancialAction action, ObjectNode body) {
        service.command(1L, 3L, 60L, action, "SYNTHETIC_KEY", DonationFinancialRequest.fromJson(body, action));
    }

    private ObjectNode common() {
        return json.createObjectNode().put("expectedVersion", 0).put("reason", "Synthetic reason");
    }

    private ObjectNode review() {
        return common().put("decision", "CONFIRM_RECEIPT").put("amount", 100).put("proofId", 40)
                .put("bankReference", "SYNTHETIC").put("bankOccurredAt", "2026-01-01T09:00:00");
    }

    private DonationProof proof(DonationProofPurpose purpose, User actor, DonationRefundRequest refund) {
        return DonationProof.builder().id(40L).donation(donation).purpose(purpose).actor(actor).refundRequest(refund).build();
    }

    private void noWrites() {
        verify(entries, never()).saveAndFlush(any());
        verify(banks, never()).saveAndFlush(any());
        verify(commands, never()).saveAndFlush(any());
        verify(donations, never()).flush();
    }

    private void error(String code, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(DonationException.class)
                .satisfies(error -> assertThat(((DonationException) error).getErrorCode()).isEqualTo(code));
    }
}
