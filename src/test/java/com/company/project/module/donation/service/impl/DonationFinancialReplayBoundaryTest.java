package com.company.project.module.donation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.dto.response.DonationCommandResponse;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationCommand;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.enums.DonationCommandOperation;
import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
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
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.donation.support.DonationDispositionLocks;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.donation.support.DonationPaymentEligibility;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Models a committed command becoming visible after lock acquisition; it does not prove database concurrency. */
class DonationFinancialReplayBoundaryTest {
    private final DonationAuthorization auth = mock(DonationAuthorization.class);
    private final DonationFinancialAccess access = mock(DonationFinancialAccess.class);
    private final DonationConfigurationLocks locks = mock(DonationConfigurationLocks.class);
    private final DonationRepository donations = mock(DonationRepository.class);
    private final DonationCommandRepository commands = mock(DonationCommandRepository.class);
    private final DonationFinancialEntryRepository entries = mock(DonationFinancialEntryRepository.class);
    private final DonationBankTransactionRepository banks = mock(DonationBankTransactionRepository.class);
    private final DonationRefundRequestRepository refunds = mock(DonationRefundRequestRepository.class);
    private final DonationPaymentIntentRepository intents = mock(DonationPaymentIntentRepository.class);
    private final DonationPaymentEligibility eligibility = mock(DonationPaymentEligibility.class);
    private final DonationNoticeWriter notices = mock(DonationNoticeWriter.class);
    private final EntityManager em = mock(EntityManager.class);
    private final EventFinanceGate finance = mock(EventFinanceGate.class);
    private final DonationFinancialMapper mapper = new DonationFinancialMapper();
    private final DonationFinancialServiceImpl service = new DonationFinancialServiceImpl(auth, access, locks,
            mock(DonationDispositionLocks.class), mock(DonationBankPolicy.class), donations,
            mock(DonationCampaignRepository.class), commands, entries, banks, refunds,
            mock(DonationSandboxRefundRepository.class), mock(DonationProofRepository.class), intents,
            eligibility, mock(SePayBankHubProperties.class), mapper, notices, em, finance);
    private final ObjectMapper json = new ObjectMapper();
    private final User caller = User.builder().id(1L).fullName("Synthetic donor owner").build();
    private final Clan clan = Clan.builder().id(10L).owner(caller).build();
    private final DonationCampaign campaign = DonationCampaign.builder().id(20L).clan(clan).build();
    private Donation donation;

    @BeforeEach
    void setUp() {
        donation = Donation.builder().id(30L).donor(caller).clan(clan).campaign(campaign)
                .recordOrigin(DonationRecordOrigin.MVP_RECORDED).amount(BigDecimal.valueOf(100))
                .confirmedAmount(BigDecimal.ZERO).refundedAmount(BigDecimal.ZERO)
                .reservedRefundAmount(BigDecimal.ZERO).allocatedAmount(BigDecimal.ZERO).status(DonationStatus.PENDING).build();
        when(auth.caller(1L)).thenReturn(caller);
        when(auth.reader(caller, 10L)).thenReturn(clan);
        when(access.visible(30L, caller)).thenReturn(donation);
    }

    @Test
    void creationCommittedDuringTheCampaignWaitReplaysWithoutIssuingAnotherClaimOrIntent() {
        var body = json.createObjectNode().put("amount", 100).put("currency", "VND")
                .put("expectedCampaignVersion", 0).put("expectedFundAccountVersion", 0);
        DonationFinancialRequest request = DonationFinancialRequest.fromJson(body, DonationFinancialAction.CREATE_DONATION);
        DonationFinancialEntry entry = prepareReplay(DonationFinancialAction.CREATE_DONATION, request.digest("CREATE_DONATION:10:20"),
                "CREATE_DONATION");
        Query query = mock(Query.class, RETURNS_SELF);
        when(em.createNativeQuery(any(String.class))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(0L));
        when(locks.campaign(10L, 20L, 0L, null, null)).thenReturn(campaign);
        var before = mapper.donation(donation);

        DonationCommandResponse response = service.create(1L, 10L, 20L, "synthetic-replay", request);

        assertThat(response).isEqualTo(new DonationCommandResponse(before, mapper.entry(entry)));
        assertThat(response.donation().id()).isEqualTo(30L);
        assertThat(response.entry().kind()).isEqualTo("CREATE_DONATION");
        assertThat(mapper.donation(donation)).isEqualTo(before);
        verify(auth).reader(caller, 10L);
        verify(locks).campaign(10L, 20L, 0L, null, null);
        verify(access).visible(30L, caller);
        noNewEffects();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reviewCommittedDuringTheDonationWaitReplaysOnlyWithCurrentOwnerAuthority(boolean ownerRevoked) {
        donation.setStatus(DonationStatus.FAILED);
        donation.setVersion(1L);
        var body = json.createObjectNode().put("expectedVersion", 0).put("reason", "Synthetic reason")
                .put("decision", "REJECT_CLAIM");
        DonationFinancialRequest request = DonationFinancialRequest.fromJson(body, DonationFinancialAction.REVIEW);
        DonationFinancialEntry entry = prepareReplay(DonationFinancialAction.REVIEW, request.digest("REVIEW:30:null"), "REJECT_CLAIM");
        when(access.lock(30L, caller, DonationFinancialAction.REVIEW)).thenReturn(donation);
        if (ownerRevoked) {
            doThrow(new AccessDeniedException("Synthetic revoked authority")).when(access).requireOwner(donation, caller);
        }
        var before = mapper.donation(donation);

        if (ownerRevoked) {
            assertThatThrownBy(() -> service.command(1L, 30L, null, DonationFinancialAction.REVIEW, "synthetic-replay", request))
                    .isInstanceOf(AccessDeniedException.class)
                    .satisfies(error -> assertThat(((AccessDeniedException) error).getErrorCode()).isEqualTo("ACCESS_DENIED"));
            verify(entries, never()).findByDonationIdAndResultVersion(30L, 1L);
        } else {
            DonationCommandResponse response = service.command(1L, 30L, null, DonationFinancialAction.REVIEW, "synthetic-replay", request);
            assertThat(response).isEqualTo(new DonationCommandResponse(before, mapper.entry(entry)));
            assertThat(response.donation().status()).isEqualTo("FAILED");
            assertThat(response.entry().resultVersion()).isEqualTo(1);
        }

        assertThat(mapper.donation(donation)).isEqualTo(before);
        verify(access).lock(30L, caller, DonationFinancialAction.REVIEW);
        verify(access).visible(30L, caller);
        verify(access).requireOwner(donation, caller);
        noNewEffects();
    }

    private DonationFinancialEntry prepareReplay(DonationFinancialAction action, String digest, String kind) {
        DonationCommand command = DonationCommand.builder().id(50L).principal(caller)
                .operation(DonationCommandOperation.valueOf(action.name())).idempotencyKey("synthetic-replay")
                .requestDigest(digest).donation(donation).resultVersion(donation.getVersion()).build();
        DonationFinancialEntry entry = DonationFinancialEntry.builder().id(40L).donation(donation).actor(caller)
                .kind(kind).amount(BigDecimal.valueOf(100)).resultVersion(donation.getVersion()).source("MANUAL").build();
        when(commands.findByPrincipalIdAndOperationAndIdempotencyKey(1L, command.getOperation(), "synthetic-replay"))
                .thenReturn(Optional.empty(), Optional.of(command));
        when(entries.findByDonationIdAndResultVersion(30L, donation.getVersion())).thenReturn(Optional.of(entry));
        return entry;
    }

    private void noNewEffects() {
        verify(entries, never()).saveAndFlush(any());
        verify(commands, never()).saveAndFlush(any());
        verifyNoInteractions(donations, banks, refunds, intents, eligibility, notices, finance);
    }
}
