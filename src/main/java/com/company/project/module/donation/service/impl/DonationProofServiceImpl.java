package com.company.project.module.donation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.donation.dto.request.DonationProofRequest;
import com.company.project.module.donation.dto.response.DonationProofResponse;
import com.company.project.module.donation.dto.response.DonationProofTicketResponse;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationProof;
import com.company.project.module.donation.entity.DonationProofUpload;
import com.company.project.module.donation.entity.DonationRefundRequest;
import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.repository.DonationProofRepository;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationRefundReceiptEventRepository;
import com.company.project.module.donation.model.RefundReceiptState;
import java.util.Set;
import com.company.project.module.donation.repository.DonationProofUploadRepository;
import com.company.project.module.donation.repository.DonationRefundRequestRepository;
import com.company.project.module.donation.service.DonationProofService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DonationProofServiceImpl implements DonationProofService {
    private final DonationAuthorization auth;
    private final DonationFinancialAccess access;
    private final DonationProofRepository proofs;
    private final DonationProofUploadRepository uploads;
    private final DonationRefundRequestRepository refunds;
    private final DonationProofStore store;
    private final DonationFinancialEntryRepository entries;
    private final DonationRefundReceiptEventRepository receiptEvents;
    private final EntityManager em;
    private final TransactionTemplate tx;

    DonationProofServiceImpl(DonationAuthorization auth, DonationFinancialAccess access, DonationProofRepository proofs,
            DonationProofUploadRepository uploads, DonationRefundRequestRepository refunds, DonationProofStore store,
            EntityManager em, PlatformTransactionManager transactions, DonationFinancialEntryRepository entries,
            DonationRefundReceiptEventRepository receiptEvents) {
        this.auth = auth;
        this.access = access;
        this.proofs = proofs;
        this.uploads = uploads;
        this.refunds = refunds;
        this.store = store;
        this.entries = entries;
        this.receiptEvents = receiptEvents;
        this.em = em;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private <T> T fresh(Supplier<T> work) {
        return tx.execute(status -> {
            em.clear();
            return work.get();
        });
    }

    @Override
    public DonationProofTicketResponse reserve(Long caller, Long id, DonationProofRequest r) {
        boolean owner = r.purpose() != DonationProofPurpose.DONOR_RECEIPT
                && r.purpose() != DonationProofPurpose.REFUND_DISPUTE;
        Job job = fresh(() -> {
            User actor = auth.caller(caller);
            Donation d = access.lockProof(id, actor, owner);
            DonationFinancialAccess.version(d, r.expectedVersion());
            if (!store.available()) {
                throw DonationException.proofUnavailable();
            }
            DonationRefundRequest request = boundRequest(d, r.purpose(), r.refundRequestId());
            state(d, r.purpose());
            disputeState(d, r.purpose(), r.transferEntryId());
            DonationProofUpload ticket = uploads.saveAndFlush(DonationProofUpload.builder().donation(d).actor(actor)
                    .purpose(r.purpose()).refundRequest(request).transferEntryId(r.transferEntryId()).expectedDonationVersion(d.getVersion())
                    .mime(r.mime()).sizeBytes(r.sizeBytes()).state("PENDING")
                    .pendingKey("private/donation/pending/" + id + "/" + UUID.randomUUID())
                    .expiresAt(Instant.now().plusSeconds(300)).build());
            return job(ticket);
        });
        try {
            PrivateMediaFileResponse url = store.upload(job.pending(), job.mime(), job.size());
            fresh(() -> {
                DonationProofUpload t = locked(caller, id, job.id(), owner, r.expectedVersion(), r.transferEntryId());
                if (!"PENDING".equals(t.getState()) || Instant.now().isAfter(t.getExpiresAt())) {
                    throw DonationException.stateConflict();
                }
                return true;
            });
            return ticket(job.id(), url, job.expires());
        } catch (RuntimeException ex) {
            fail(caller, id, job.id(), owner, null);
            throw ex;
        }
    }

    @Override
    public DonationProofResponse finalizeUpload(Long caller, Long id, Long ticketId, long version, boolean owner) {
        return finalizeBound(caller, id, ticketId, version, owner, null);
    }

    @Override
    public DonationProofResponse finalizeDispute(Long caller, Long id, Long transfer, Long ticketId, long version) {
        DonationAuthorization.requireId(transfer);
        return finalizeBound(caller, id, ticketId, version, false, transfer);
    }

    private DonationProofResponse finalizeBound(Long caller, Long id, Long ticketId, long version, boolean owner,
            Long transfer) {
        Claim claim = fresh(() -> {
            DonationProofUpload t = locked(caller, id, ticketId, owner, version, transfer);
            if ("VERIFIED".equals(t.getState())) {
                return new Claim(job(t), null, response(proofs.findByIdAndDonationId(t.getProofId(), id)
                        .orElseThrow(DonationException::stateConflict)));
            }
            if (!store.available()) {
                throw DonationException.proofUnavailable();
            }
            Instant now = Instant.now();
            if (!now.isBefore(t.getExpiresAt()) || "FAILED".equals(t.getState())
                    || ("VERIFYING".equals(t.getState()) && now.isBefore(t.getLeaseUntil()))) {
                throw DonationException.stateConflict();
            }
            state(t.getDonation(), t.getPurpose());
            disputeState(t.getDonation(), t.getPurpose(), t.getTransferEntryId());
            boundRequest(t.getDonation(), t.getPurpose(), t.getRefundRequest() == null ? null : t.getRefundRequest().getId());
            String token = UUID.randomUUID().toString();
            t.setState("VERIFYING");
            t.setClaimToken(token);
            t.setSealedKey("private/donation/sealed/" + id + "/" + UUID.randomUUID());
            t.setLeaseUntil(now.plusSeconds(90));
            uploads.flush();
            return new Claim(job(t), token, null);
        });
        if (claim.done() != null) {
            return claim.done();
        }
        Job job = claim.job();
        try {
            String sealed = store.seal(job.pending(), job.sealed(), job.mime(), job.size());
            if (!job.sealed().equals(sealed)) {
                throw DonationException.invalidReference();
            }
            return fresh(() -> {
                DonationProofUpload t = locked(caller, id, ticketId, owner, version, transfer);
                if (!"VERIFYING".equals(t.getState()) || !claim.token().equals(t.getClaimToken())
                        || !Instant.now().isBefore(t.getLeaseUntil())) {
                    throw DonationException.stateConflict();
                }
                state(t.getDonation(), t.getPurpose());
            disputeState(t.getDonation(), t.getPurpose(), t.getTransferEntryId());
                boundRequest(t.getDonation(), t.getPurpose(), t.getRefundRequest() == null ? null : t.getRefundRequest().getId());
                DonationProof p = proofs.saveAndFlush(DonationProof.builder().donation(t.getDonation()).actor(t.getActor())
                        .refundRequest(t.getRefundRequest()).transferEntryId(t.getTransferEntryId()).purpose(t.getPurpose()).mime(t.getMime()).sizeBytes(t.getSizeBytes())
                        .sealedKey(t.getSealedKey()).uploadId(t.getId()).build());
                t.setProofId(p.getId());
                t.setState("VERIFIED");
                uploads.flush();
                return response(p);
            });
        } catch (RuntimeException ex) {
            fail(caller, id, ticketId, owner, claim.token());
            throw ex;
        }
    }

    private DonationProofUpload locked(Long caller, Long id, Long ticketId, boolean owner, long version, Long transfer) {
        Donation d = access.lockProof(id, auth.caller(caller), owner);
        uploads.lockId(ticketId, id).orElseThrow(DonationAuthorization::notFound);
        DonationProofUpload t = uploads.findById(ticketId).orElseThrow(DonationAuthorization::notFound);
        em.refresh(t);
        if (!t.getActor().getId().equals(caller) || !Objects.equals(transfer, t.getTransferEntryId())
                || (transfer != null && t.getPurpose() != DonationProofPurpose.REFUND_DISPUTE)
                || (transfer == null && (t.getPurpose() == DonationProofPurpose.REFUND_DISPUTE
                        || owner != (t.getPurpose() != DonationProofPurpose.DONOR_RECEIPT)))) {
            throw denied();
        }
        // Verified replay remains accessible; a new claim/completion must use the original Donation version.
        if (!"VERIFIED".equals(t.getState())) {
            DonationFinancialAccess.version(d, version);
            if (version != t.getExpectedDonationVersion()) {
                throw DonationException.versionConflict();
            }
        }
        return t;
    }

    private void fail(Long caller, Long id, Long ticket, boolean owner, String token) {
        try {
            fresh(() -> {
                access.lockProof(id, auth.caller(caller), owner);
                uploads.lockId(ticket, id).orElseThrow(DonationAuthorization::notFound);
                DonationProofUpload t = uploads.findById(ticket).orElseThrow();
                em.refresh(t);
                if (t.getActor().getId().equals(caller) && ("PENDING".equals(t.getState()) && token == null
                        || "VERIFYING".equals(t.getState()) && Objects.equals(token, t.getClaimToken()))) {
                    t.setState("FAILED");
                    uploads.flush();
                }
                return true;
            });
        } catch (RuntimeException ignored) {
            // Never replace the original sanitized failure or alter a newer claim.
        }
    }

    @Override
    public DonationProofTicketResponse download(Long caller, Long id, Long proofId, boolean owner) {
        String key = fresh(() -> downloadKey(caller, id, proofId, owner));
        PrivateMediaFileResponse url = store.download(key);
        fresh(() -> downloadKey(caller, id, proofId, owner));
        return ticket(proofId, url, Instant.now().plusSeconds(60));
    }

    private String downloadKey(Long caller, Long id, Long proofId, boolean owner) {
        User actor = auth.caller(caller);
        Donation d = access.visible(id, actor);
        if (owner) {
            access.requireOwner(d, actor);
        }
        DonationProof p = proofs.findByIdAndDonationId(proofId, id).orElseThrow(DonationAuthorization::notFound);
        if (p.getPurpose() == DonationProofPurpose.REFUND_DISPUTE
                || owner != (p.getPurpose() != DonationProofPurpose.DONOR_RECEIPT)) {
            throw DonationAuthorization.notFound();
        }
        if (!store.available()) {
            throw DonationException.proofUnavailable();
        }
        return p.getSealedKey();
    }

    @Override
    public DonationProofTicketResponse downloadDispute(Long caller, Long id, Long transfer, Long proofId) {
        String key = fresh(() -> disputeKey(caller, id, transfer, proofId));
        PrivateMediaFileResponse url = store.download(key);
        fresh(() -> disputeKey(caller, id, transfer, proofId));
        return ticket(proofId, url, Instant.now().plusSeconds(60));
    }

    private String disputeKey(Long caller, Long id, Long transfer, Long proofId) {
        User actor = auth.caller(caller);
        Donation d = access.visible(id, actor);
        if (!actor.getId().equals(d.getDonor().getId())) {
            access.requireOwner(d, actor);
        }
        DonationProof p = proofs.findByIdAndDonationId(proofId, id).orElseThrow(DonationAuthorization::notFound);
        if (p.getPurpose() != DonationProofPurpose.REFUND_DISPUTE
                || !Objects.equals(transfer, p.getTransferEntryId())
                || !receiptEvents.existsByTransferEntryIdAndProofId(transfer, proofId)) {
            throw DonationAuthorization.notFound();
        }
        if (!store.available()) {
            throw DonationException.proofUnavailable();
        }
        return p.getSealedKey();
    }

    private void disputeState(Donation donation, DonationProofPurpose purpose, Long transfer) {
        if (purpose != DonationProofPurpose.REFUND_DISPUTE) {
            if (transfer != null) {
                throw DonationException.invalidRequest();
            }
            return;
        }
        DonationAuthorization.requireId(transfer);
        var entry = entries.findByIdAndDonationId(transfer, donation.getId())
                .orElseThrow(DonationAuthorization::notFound);
        if (!Set.of("REFUND_TRANSFER", "SANDBOX_REFUND").contains(entry.getKind())
                || entry.getRefundRequest() == null) {
            throw DonationException.invalidReference();
        }
        var state = receiptEvents.findFirstByTransferEntryIdOrderByIdDesc(transfer)
                .map(e -> RefundReceiptState.valueOf(e.getState()))
                .orElse(RefundReceiptState.AWAITING_CONFIRMATION);
        if (!state.allows(RefundReceiptState.NOT_RECEIVED, true, false)) {
            throw DonationException.stateConflict();
        }
    }

    private DonationRefundRequest boundRequest(Donation d, DonationProofPurpose purpose, Long id) {
        if (purpose != DonationProofPurpose.REFUND_TRANSFER) {
            return null;
        }
        DonationRefundRequest r = refunds.findByIdAndDonationId(id, d.getId()).orElseThrow(DonationException::invalidReference);
        em.refresh(r);
        if (r.getStatus() != RefundRequestStatus.APPROVED && r.getStatus() != RefundRequestStatus.PARTIALLY_COMPLETED) {
            throw DonationException.stateConflict();
        }
        return r;
    }

    private void state(Donation d, DonationProofPurpose purpose) {
        if ((purpose == DonationProofPurpose.REVIEW || purpose == DonationProofPurpose.DONOR_RECEIPT)
                && d.getStatus() != DonationStatus.PENDING
                || purpose == DonationProofPurpose.ADJUSTMENT && d.getConfirmedAmount().signum() == 0) {
            throw DonationException.stateConflict();
        }
    }

    private AccessDeniedException denied() {
        return new AccessDeniedException("Donation operation is unavailable for this account");
    }

    private Job job(DonationProofUpload t) {
        return new Job(t.getId(), t.getPendingKey(), t.getSealedKey(), t.getMime(), t.getSizeBytes(), t.getExpiresAt());
    }

    private DonationProofResponse response(DonationProof p) {
        return new DonationProofResponse(p.getId(), p.getPurpose(), p.getRefundRequest() == null ? null : p.getRefundRequest().getId(),
                p.getMime(), p.getSizeBytes(), em.createQuery("select p.createdAt from DonationProof p where p.id=:id", LocalDateTime.class)
                        .setParameter("id", p.getId()).getSingleResult());
    }

    private DonationProofTicketResponse ticket(Long id, PrivateMediaFileResponse url, Instant limit) {
        if (url == null || url.expiresAt() == null || url.expiresAt().isAfter(limit)) {
            throw DonationException.proofUnavailable();
        }
        return new DonationProofTicketResponse(id, url.url(), url.httpMethod(), url.expiresAt(), url.requiredHeaders());
    }

    private record Job(Long id, String pending, String sealed, String mime, long size, Instant expires) {
    }
    private record Claim(Job job, String token, DonationProofResponse done) {
    }
}
