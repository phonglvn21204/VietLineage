package com.company.project.module.donation.service.impl;

import com.company.project.common.time.BusinessTime;

import com.company.project.module.donation.dto.request.RefundReceiptRequest;
import com.company.project.module.donation.dto.response.RefundReceiptResponse;
import com.company.project.module.donation.entity.DonationFinancialEntry;
import com.company.project.module.donation.entity.DonationRefundReceiptEvent;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.donation.repository.DonationProofRepository;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.RefundReceiptState;
import com.company.project.module.donation.repository.DonationFinancialEntryRepository;
import com.company.project.module.donation.repository.DonationRefundReceiptEventRepository;
import com.company.project.module.donation.service.DonationRefundReceiptService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationFinancialAccess;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.user.entity.User;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DonationRefundReceiptServiceImpl implements DonationRefundReceiptService {
    private final DonationAuthorization auth;
    private final DonationFinancialAccess access;
    private final DonationFinancialEntryRepository entries;
    private final DonationRefundReceiptEventRepository events;
    private final DonationNoticeWriter notices;
    private final DonationProofRepository proofs;

    @Override
    public RefundReceiptResponse detail(Long callerId, Long donationId, Long transferId) {
        User caller = auth.caller(callerId);
        var donation = access.visible(donationId, caller);
        var entry = transfer(donationId, transferId);
        return response(entry, caller.getId().equals(donation.getDonor().getId()),
                auth.isOwner(caller, donation.getClan()));
    }

    @Override
    @Transactional
    public RefundReceiptResponse update(Long callerId, Long donationId, Long transferId, String key,
            RefundReceiptRequest request) {
        User caller = auth.caller(callerId);
        boolean donorAction = request.state() == RefundReceiptState.RECEIVED
                || request.state() == RefundReceiptState.NOT_RECEIVED;
        // Existing authorization obtains the clan lock before financial reads.
        var donation = access.lockProof(donationId, caller, !donorAction);
        var entry = transfer(donationId, transferId);
        boolean donor = caller.getId().equals(donation.getDonor().getId());
        boolean owner = auth.isOwner(caller, donation.getClan());
        var replay = events.findByTransferEntryIdAndActorIdAndCommandKey(transferId, callerId, key);
        if (replay.isPresent()) {
            var event = replay.get();
            if (event.getPreviousVersion() != request.expectedVersion()
                    || !event.getState().equals(request.state().name())
                    || !Objects.equals(event.getReason(), request.reason())
                    || !Objects.equals(event.getProofId(), request.proofId())) {
                throw DonationException.commandConflict();
            }
            return response(entry, donor, owner);
        }
        var latest = events.findFirstByTransferEntryIdOrderByIdDesc(transferId);
        long version = latest.map(DonationRefundReceiptEvent::getId).orElse(0L);
        var state = latest.map(e -> RefundReceiptState.valueOf(e.getState()))
                .orElse(RefundReceiptState.AWAITING_CONFIRMATION);
        if (version != request.expectedVersion()) {
            throw DonationException.versionConflict();
        }
        if (!state.allows(request.state(), donor, owner)) {
            throw DonationException.stateConflict();
        }
        if (request.proofId() != null) {
            var proof = proofs.findByIdAndDonationId(request.proofId(), donationId)
                    .orElseThrow(DonationException::invalidReference);
            if (proof.getPurpose() != DonationProofPurpose.REFUND_DISPUTE
                    || !Objects.equals(proof.getTransferEntryId(), transferId)
                    || !proof.getActor().getId().equals(callerId)
                    || events.existsByProofId(request.proofId())) {
                throw DonationException.invalidReference();
            }
        }
        var event = events.saveAndFlush(DonationRefundReceiptEvent.builder()
                .transferEntryId(transferId).actorId(callerId).previousVersion(version)
                .commandKey(key).state(request.state().name()).reason(request.reason()).proofId(request.proofId())
                .recordedAt(BusinessTime.nowUtc()).build());
        notices.refundReceipt(entry, event.getId(), request.state().name(), donorAction);
        return response(entry, donor, owner);
    }

    private DonationFinancialEntry transfer(Long donation, Long transfer) {
        DonationAuthorization.requireId(transfer);
        var entry = entries.findByIdAndDonationId(transfer, donation)
                .orElseThrow(DonationAuthorization::notFound);
        if (!Set.of("REFUND_TRANSFER", "SANDBOX_REFUND").contains(entry.getKind())
                || entry.getRefundRequest() == null || entry.getAmount() == null
                || entry.getAmount().signum() <= 0
                || entry.getDonation().getRecordOrigin() != DonationRecordOrigin.MVP_RECORDED) {
            throw DonationAuthorization.notFound();
        }
        return entry;
    }

    private RefundReceiptResponse response(DonationFinancialEntry entry, boolean donor, boolean owner) {
        var history = events.findTop50ByTransferEntryIdOrderByIdDesc(entry.getId());
        var latest = history.isEmpty() ? null : history.get(0);
        long version = latest == null ? 0L : latest.getId();
        var state = latest == null ? RefundReceiptState.AWAITING_CONFIRMATION
                : RefundReceiptState.valueOf(latest.getState());
        return new RefundReceiptResponse(entry.getId(), entry.getRefundRequest().getId(),
                entry.getAmount(), entry.getSource(), version, state.name(),
                Arrays.stream(RefundReceiptState.values()).filter(next -> state.allows(next, donor, owner))
                        .map(Enum::name).toList(),
                history.stream().map(e -> new RefundReceiptResponse.Event(e.getId(), e.getActorId(),
                        e.getState(), e.getReason(), e.getRecordedAt(), e.getProofId())).toList());
    }
}
