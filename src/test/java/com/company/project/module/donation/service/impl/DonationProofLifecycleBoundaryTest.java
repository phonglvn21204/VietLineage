package com.company.project.module.donation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.donation.dto.request.DonationProofRequest;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationProof;
import com.company.project.module.donation.entity.DonationProofUpload;
import com.company.project.module.donation.entity.DonationRefundReceiptEvent;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.RefundReceiptState;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationProofRepository;
import com.company.project.module.donation.repository.DonationProofUploadRepository;
import com.company.project.module.donation.repository.DonationRefundReceiptEventRepository;
import com.company.project.module.donation.repository.DonationRefundRequestRepository;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Exercises storage I/O boundaries; real database race guarantees remain in PostgreSQL tests. */
class DonationProofLifecycleBoundaryTest {
    private final DonationAuthorization auth = mock(DonationAuthorization.class);
    private final DonationFinancialAccess access = mock(DonationFinancialAccess.class);
    private final DonationProofRepository proofs = mock(DonationProofRepository.class);
    private final DonationProofUploadRepository uploads = mock(DonationProofUploadRepository.class);
    private final DonationRefundRequestRepository refunds = mock(DonationRefundRequestRepository.class);
    private final DonationProofStore store = mock(DonationProofStore.class);
    private final DonationFinancialEntryRepository entries = mock(DonationFinancialEntryRepository.class);
    private final DonationRefundReceiptEventRepository receipts = mock(DonationRefundReceiptEventRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final DonationProofServiceImpl service = new DonationProofServiceImpl(auth, access, proofs, uploads,
            refunds, store, em, transactions, entries, receipts);
    private final User donor = User.builder().id(1L).build();
    private final LocalDateTime recorded = LocalDateTime.of(2026, 12, 1, 0, 0);
    private Donation donation;
    private DonationProofUpload ticket;

    @BeforeEach
    void setup() {
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        donation = Donation.builder().id(10L).donor(donor).version(3).status(DonationStatus.PENDING)
                .confirmedAmount(BigDecimal.ZERO).build();
        ticket = DonationProofUpload.builder().id(20L).donation(donation).actor(donor)
                .purpose(DonationProofPurpose.DONOR_RECEIPT).expectedDonationVersion(3).sizeBytes(100)
                .mime("image/png").state("PENDING").pendingKey("private/donation/pending/10/synthetic")
                .expiresAt(Instant.now().plusSeconds(300)).build();
        when(auth.caller(1L)).thenReturn(donor);
        when(access.lockProof(eq(10L), eq(donor), anyBoolean())).thenReturn(donation);
        when(access.visible(10L, donor)).thenReturn(donation);
        when(store.available()).thenReturn(true);
        when(uploads.lockId(20L, 10L)).thenReturn(Optional.of(20L));
        when(uploads.findById(20L)).thenAnswer(call -> Optional.of(ticket));
        when(uploads.saveAndFlush(any())).thenAnswer(call -> {
            ticket = call.getArgument(0);
            ticket.setId(20L);
            return ticket;
        });
        when(store.upload(anyString(), anyString(), anyLong())).thenReturn(url("PUT", 30));
        when(store.download(anyString())).thenReturn(url("GET", 30));
        when(store.seal(anyString(), anyString(), anyString(), anyLong())).thenAnswer(call -> call.getArgument(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"actor", "ordinary-on-owner", "owner-on-donor", "dispute-on-ordinary", "transfer-on-ordinary", "ticket-version", "donation-version"})
    void aTicketCannotBeFinalizedByAnotherActorRouteOrRevision(String defect) {
        boolean owner = defect.equals("ordinary-on-owner");
        if (defect.equals("actor")) {
            ticket.setActor(User.builder().id(99L).build());
        } else if (defect.equals("owner-on-donor")) {
            ticket.setPurpose(DonationProofPurpose.REVIEW);
        } else if (defect.equals("dispute-on-ordinary")) {
            ticket.setPurpose(DonationProofPurpose.REFUND_DISPUTE);
        } else if (defect.equals("transfer-on-ordinary")) {
            ticket.setTransferEntryId(30L);
        } else if (defect.equals("ticket-version")) {
            ticket.setExpectedDonationVersion(2);
        } else if (defect.equals("donation-version")) {
            donation.setVersion(4);
        }
        if (defect.endsWith("version")) {
            error("DONATION_VERSION_CONFLICT", () -> service.finalizeUpload(1L, 10L, 20L, 3, owner));
        } else {
            assertThatThrownBy(() -> service.finalizeUpload(1L, 10L, 20L, 3, owner)).isInstanceOf(AccessDeniedException.class);
        }
        verify(store, never()).seal(anyString(), anyString(), anyString(), anyLong());
        verify(proofs, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"other-transfer", "wrong-purpose", "missing-transfer"})
    void disputeFinalizeRequiresItsExactTransferAndDisputePurpose(String defect) {
        ticket.setPurpose(defect.equals("wrong-purpose") ? DonationProofPurpose.DONOR_RECEIPT : DonationProofPurpose.REFUND_DISPUTE);
        ticket.setTransferEntryId(defect.equals("missing-transfer") ? null : defect.equals("other-transfer") ? 31L : 30L);
        assertThatThrownBy(() -> service.finalizeDispute(1L, 10L, 30L, 20L, 3)).isInstanceOf(AccessDeniedException.class);
        verify(proofs, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "failed", "live-claim", "storage-unavailable"})
    void anUnavailableOrExpiredTicketDoesNotStartStorageVerification(String defect) {
        if (defect.equals("expired")) {
            ticket.setExpiresAt(Instant.now().minusSeconds(1));
        } else if (defect.equals("failed")) {
            ticket.setState("FAILED");
        } else if (defect.equals("live-claim")) {
            ticket.setState("VERIFYING");
            ticket.setLeaseUntil(Instant.now().plusSeconds(60));
        } else {
            when(store.available()).thenReturn(false);
        }
        error(defect.equals("storage-unavailable") ? "DONATION_PROOF_UNAVAILABLE" : "DONATION_STATE_CONFLICT",
                () -> service.finalizeUpload(1L, 10L, 20L, 3, false));
        verify(store, never()).seal(anyString(), anyString(), anyString(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "expired-lease"})
    void aValidOrAbandonedClaimSealsTheServerKeyAndBindsOneProof(String initial) {
        if (initial.equals("expired-lease")) {
            ticket.setState("VERIFYING");
            ticket.setClaimToken("abandoned");
            ticket.setLeaseUntil(Instant.now().minusSeconds(1));
        }
        metadata();
        when(proofs.saveAndFlush(any())).thenAnswer(call -> {
            DonationProof p = call.getArgument(0);
            assertThat(p.getSealedKey()).isEqualTo(ticket.getSealedKey()).startsWith("private/donation/sealed/10/");
            assertThat(p.getUploadId()).isEqualTo(20L);
            assertThat(p.getActor().getId()).isEqualTo(1L);
            return proof(DonationProofPurpose.DONOR_RECEIPT, null);
        });
        var result = service.finalizeUpload(1L, 10L, 20L, 3, false);
        assertThat(result.id()).isEqualTo(40L);
        assertThat(result.recordedAt()).isEqualTo(recorded);
        assertThat(ticket.getState()).isEqualTo("VERIFIED");
        assertThat(ticket.getProofId()).isEqualTo(40L);
        verify(proofs).saveAndFlush(any());
    }

    @Test
    void verifiedReplayReturnsBoundMetadataEvenAfterTheDonationVersionChanges() {
        ticket.setState("VERIFIED");
        ticket.setProofId(40L);
        donation.setVersion(4);
        when(proofs.findByIdAndDonationId(40L, 10L)).thenReturn(Optional.of(proof(DonationProofPurpose.DONOR_RECEIPT, null)));
        when(store.available()).thenReturn(false);
        metadata();
        assertThat(service.finalizeUpload(1L, 10L, 20L, 3, false).id()).isEqualTo(40L);
        verify(store, never()).seal(anyString(), anyString(), anyString(), anyLong());
        verify(proofs, never()).saveAndFlush(any());
    }

    @Test
    void verifiedReplayCannotInventMissingProofMetadata() {
        ticket.setState("VERIFIED");
        ticket.setProofId(40L);
        error("DONATION_STATE_CONFLICT", () -> service.finalizeUpload(1L, 10L, 20L, 3, false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-key", "state", "token", "lease", "version", "authority", "donation-state"})
    void completionRechecksAuthorityRevisionAndItsExactClaimAfterStorageIO(String defect) {
        when(store.seal(anyString(), anyString(), anyString(), anyLong())).thenAnswer(call -> {
            switch (defect) {
                case "state" -> ticket.setState("FAILED");
                case "token" -> ticket.setClaimToken("newer-claim");
                case "lease" -> ticket.setLeaseUntil(Instant.now().minusSeconds(1));
                case "version" -> donation.setVersion(4);
                case "authority" -> when(access.lockProof(10L, donor, false)).thenThrow(new AccessDeniedException("Synthetic revocation"));
                case "donation-state" -> donation.setStatus(DonationStatus.FAILED);
                default -> { }
            }
            return defect.equals("wrong-key") ? "private/donation/sealed/other" : call.getArgument(1);
        });
        if (defect.equals("authority")) {
            assertThatThrownBy(() -> service.finalizeUpload(1L, 10L, 20L, 3, false)).isInstanceOf(AccessDeniedException.class);
        } else {
            error(defect.equals("wrong-key") ? "INVALID_DONATION_REFERENCE" : defect.equals("version")
                    ? "DONATION_VERSION_CONFLICT" : "DONATION_STATE_CONFLICT",
                    () -> service.finalizeUpload(1L, 10L, 20L, 3, false));
        }
        verify(proofs, never()).saveAndFlush(any());
        if (defect.equals("token")) {
            assertThat(ticket.getState()).isEqualTo("VERIFYING");
            assertThat(ticket.getClaimToken()).isEqualTo("newer-claim");
        } else if (!defect.equals("authority")) {
            assertThat(ticket.getState()).isEqualTo("FAILED");
        }
    }

    @ParameterizedTest
    @EnumSource(value = DonationStatus.class, names = {"SUCCESS", "FAILED", "REFUNDED"})
    void pendingDonationEvidenceCannotBeAddedAfterTheDonationLeavesPending(DonationStatus status) {
        donation.setStatus(status);
        error("DONATION_STATE_CONFLICT", () -> service.reserve(1L, 10L, request(DonationProofPurpose.DONOR_RECEIPT, null, null)));
        verify(uploads, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = RefundRequestStatus.class, names = {"APPROVED", "PARTIALLY_COMPLETED"}, mode = EnumSource.Mode.EXCLUDE)
    void aTransferProofCannotBeReservedForAnUnapprovedOrFinishedRefund(RefundRequestStatus status) {
        when(refunds.findByIdAndDonationId(50L, 10L)).thenReturn(Optional.of(DonationRefundRequest.builder().id(50L).status(status).build()));
        error("DONATION_STATE_CONFLICT", () -> service.reserve(1L, 10L, request(DonationProofPurpose.REFUND_TRANSFER, 50L, null)));
        verify(uploads, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(value = RefundRequestStatus.class, names = {"APPROVED", "PARTIALLY_COMPLETED"})
    void eligibleTransferReservationRetainsTheScopedRefundRequest(RefundRequestStatus status) {
        var refund = DonationRefundRequest.builder().id(50L).status(status).build();
        when(refunds.findByIdAndDonationId(50L, 10L)).thenReturn(Optional.of(refund));
        assertThat(service.reserve(1L, 10L, request(DonationProofPurpose.REFUND_TRANSFER, 50L, null)).ticketId()).isEqualTo(20L);
        assertThat(ticket.getRefundRequest()).isSameAs(refund);
        verify(access, times(2)).lockProof(10L, donor, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-refund", "zero-adjustment", "unrelated-transfer", "storage", "version"})
    void invalidReservationCreatesNoTicketAndMakesNoUploadRequest(String defect) {
        DonationProofPurpose purpose = defect.equals("missing-refund") ? DonationProofPurpose.REFUND_TRANSFER
                : defect.equals("zero-adjustment") ? DonationProofPurpose.ADJUSTMENT : DonationProofPurpose.DONOR_RECEIPT;
        if (defect.equals("storage")) {
            when(store.available()).thenReturn(false);
        } else if (defect.equals("version")) {
            donation.setVersion(4);
        }
        String code = switch (defect) {
            case "missing-refund" -> "INVALID_DONATION_REFERENCE";
            case "zero-adjustment" -> "DONATION_STATE_CONFLICT";
            case "unrelated-transfer" -> "INVALID_DONATION_REQUEST";
            case "storage" -> "DONATION_PROOF_UNAVAILABLE";
            default -> "DONATION_VERSION_CONFLICT";
        };
        error(code, () -> service.reserve(1L, 10L, request(purpose, defect.equals("missing-refund") ? 50L : null,
                defect.equals("unrelated-transfer") ? 30L : null)));
        verify(uploads, never()).saveAndFlush(any());
        verify(store, never()).upload(anyString(), anyString(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"state", "expired", "newer-claim", "actor", "storage-failure"})
    void reservationRechecksTheTicketAndDoesNotOverwriteAnotherClaimAfterUploadIO(String defect) {
        var failure = new IllegalStateException("Synthetic storage failure");
        when(store.upload(anyString(), anyString(), anyLong())).thenAnswer(call -> {
            switch (defect) {
                case "state" -> ticket.setState("FAILED");
                case "expired" -> ticket.setExpiresAt(Instant.now().minusSeconds(1));
                case "newer-claim" -> { ticket.setState("VERIFYING"); ticket.setClaimToken("newer"); }
                case "actor" -> ticket.setActor(User.builder().id(99L).build());
                case "storage-failure" -> throw failure;
                default -> throw new IllegalArgumentException(defect);
            }
            return url("PUT", 30);
        });
        if (defect.equals("actor")) {
            assertThatThrownBy(() -> service.reserve(1L, 10L, request(DonationProofPurpose.DONOR_RECEIPT, null, null)))
                    .isInstanceOf(AccessDeniedException.class);
        } else if (defect.equals("storage-failure")) {
            assertThatThrownBy(() -> service.reserve(1L, 10L, request(DonationProofPurpose.DONOR_RECEIPT, null, null))).isSameAs(failure);
        } else {
            error("DONATION_STATE_CONFLICT", () -> service.reserve(1L, 10L, request(DonationProofPurpose.DONOR_RECEIPT, null, null)));
        }
        assertThat(ticket.getState()).isEqualTo(defect.equals("newer-claim") ? "VERIFYING" : defect.equals("actor") ? "PENDING" : "FAILED");
        verify(proofs, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(RefundReceiptState.class)
    void disputeEvidenceIsOnlyAdmittedWhileTheDonorCanDeclareNonReceipt(RefundReceiptState state) {
        var refund = DonationRefundRequest.builder().id(50L).build();
        when(entries.findByIdAndDonationId(30L, 10L)).thenReturn(Optional.of(DonationFinancialEntry.builder()
                .id(30L).kind("REFUND_TRANSFER").refundRequest(refund).build()));
        when(receipts.findFirstByTransferEntryIdOrderByIdDesc(30L)).thenReturn(Optional.of(DonationRefundReceiptEvent.builder().state(state.name()).build()));
        if (state == RefundReceiptState.AWAITING_CONFIRMATION || state == RefundReceiptState.AWAITING_RECONFIRMATION) {
            assertThat(service.reserve(1L, 10L, request(DonationProofPurpose.REFUND_DISPUTE, null, 30L)).ticketId()).isEqualTo(20L);
            assertThat(ticket.getTransferEntryId()).isEqualTo(30L);
        } else {
            error("DONATION_STATE_CONFLICT", () -> service.reserve(1L, 10L, request(DonationProofPurpose.REFUND_DISPUTE, null, 30L)));
            verify(uploads, never()).saveAndFlush(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "wrong-kind", "no-refund"})
    void unrelatedJournalEntriesCannotAuthorizeDisputeEvidence(String defect) {
        if (!defect.equals("absent")) {
            when(entries.findByIdAndDonationId(30L, 10L)).thenReturn(Optional.of(DonationFinancialEntry.builder().id(30L)
                    .kind(defect.equals("wrong-kind") ? "SEPAY_RECEIPT" : "REFUND_TRANSFER")
                    .refundRequest(defect.equals("no-refund") ? null : DonationRefundRequest.builder().id(50L).build()).build()));
        }
        if (defect.equals("absent")) {
            assertThatThrownBy(() -> service.reserve(1L, 10L, request(DonationProofPurpose.REFUND_DISPUTE, null, 30L)))
                    .isInstanceOf(ResourceNotFoundException.class);
        } else {
            error("INVALID_DONATION_REFERENCE", () -> service.reserve(1L, 10L, request(DonationProofPurpose.REFUND_DISPUTE, null, 30L)));
        }
        verify(uploads, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({"DONOR_RECEIPT,true", "REVIEW,false", "REFUND_TRANSFER,false", "ADJUSTMENT,false", "REFUND_DISPUTE,false", "REFUND_DISPUTE,true"})
    void ordinaryDownloadRoutesDoNotExposeProofsOfAnotherPurpose(DonationProofPurpose purpose, boolean owner) {
        when(proofs.findByIdAndDonationId(40L, 10L)).thenReturn(Optional.of(proof(purpose, 30L)));
        assertThatThrownBy(() -> service.download(1L, 10L, 40L, owner)).isInstanceOf(ResourceNotFoundException.class);
        verify(store, never()).download(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"purpose", "transfer", "no-receipt", "storage"})
    void disputeDownloadRequiresPurposeTransferReceiptBindingAndAvailableStorage(String defect) {
        when(proofs.findByIdAndDonationId(40L, 10L)).thenReturn(Optional.of(proof(
                defect.equals("purpose") ? DonationProofPurpose.DONOR_RECEIPT : DonationProofPurpose.REFUND_DISPUTE,
                defect.equals("transfer") ? 31L : 30L)));
        when(receipts.existsByTransferEntryIdAndProofId(30L, 40L)).thenReturn(!defect.equals("no-receipt"));
        if (defect.equals("storage")) {
            when(store.available()).thenReturn(false);
            error("DONATION_PROOF_UNAVAILABLE", () -> service.downloadDispute(1L, 10L, 30L, 40L));
        } else {
            assertThatThrownBy(() -> service.downloadDispute(1L, 10L, 30L, 40L)).isInstanceOf(ResourceNotFoundException.class);
        }
        verify(store, never()).download(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ordinary", "dispute"})
    void aSignedDownloadURLIsNotReturnedWhenAccessIsRevokedDuringStorageIO(String route) {
        boolean dispute = route.equals("dispute");
        when(proofs.findByIdAndDonationId(40L, 10L)).thenReturn(Optional.of(proof(
                dispute ? DonationProofPurpose.REFUND_DISPUTE : DonationProofPurpose.DONOR_RECEIPT, dispute ? 30L : null)));
        when(receipts.existsByTransferEntryIdAndProofId(30L, 40L)).thenReturn(true);
        when(store.download(anyString())).thenAnswer(call -> {
            when(access.visible(10L, donor)).thenThrow(DonationAuthorization.notFound());
            return url("GET", 30);
        });
        assertThatThrownBy(() -> {
            if (dispute) {
                service.downloadDispute(1L, 10L, 30L, 40L);
            } else {
                service.download(1L, 10L, 40L, false);
            }
        }).isInstanceOf(ResourceNotFoundException.class);
        verify(store).download("private/donation/sealed/10/synthetic");
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-url", "no-expiry", "too-long"})
    void storageCannotReturnAnUnboundedDownloadTicket(String defect) {
        when(proofs.findByIdAndDonationId(40L, 10L)).thenReturn(Optional.of(proof(DonationProofPurpose.DONOR_RECEIPT, null)));
        when(store.download(anyString())).thenReturn(defect.equals("no-url") ? null : new PrivateMediaFileResponse(
                "https://synthetic.invalid/proof", "GET", defect.equals("no-expiry") ? null : Instant.now().plusSeconds(600), Map.of()));
        error("DONATION_PROOF_UNAVAILABLE", () -> service.download(1L, 10L, 40L, false));
    }

    private DonationProof proof(DonationProofPurpose purpose, Long transfer) {
        return DonationProof.builder().id(40L).donation(donation).actor(donor).purpose(purpose)
                .transferEntryId(transfer).mime("image/png").sizeBytes(100).uploadId(20L)
                .sealedKey("private/donation/sealed/10/synthetic").build();
    }

    private DonationProofRequest request(DonationProofPurpose purpose, Long refund, Long transfer) {
        return new DonationProofRequest(3, purpose, refund, "image/png", 100, transfer);
    }

    private PrivateMediaFileResponse url(String method, int seconds) {
        return new PrivateMediaFileResponse("https://synthetic.invalid/proof", method, Instant.now().plusSeconds(seconds), Map.of());
    }

    @SuppressWarnings("unchecked")
    private void metadata() {
        TypedQuery<LocalDateTime> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(LocalDateTime.class))).thenReturn(query);
        when(query.setParameter("id", 40L)).thenReturn(query);
        when(query.getSingleResult()).thenReturn(recorded);
    }

    private void error(String code, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(DonationException.class)
                .satisfies(error -> assertThat(((DonationException) error).getErrorCode()).isEqualTo(code));
    }
}
