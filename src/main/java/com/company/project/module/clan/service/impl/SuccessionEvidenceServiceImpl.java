package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.SuccessionUploadCommand;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.dto.response.SuccessionUploadResponse;
import com.company.project.module.clan.entity.SuccessionEvidence;
import com.company.project.module.clan.entity.SuccessionRequest;
import com.company.project.module.clan.repository.SuccessionEvidenceRepository;
import com.company.project.module.clan.repository.SuccessionRequestRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.service.SuccessionEvidenceService;
import com.company.project.module.clan.service.SuccessionService;
import com.company.project.module.clan.support.SuccessionAccess;
import com.company.project.module.clan.support.SuccessionNoticeWriter;
import com.company.project.module.clan.support.SuccessionRequests;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.PrivateMediaObjects;
import com.company.project.module.storage.support.SuccessionProofPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SuccessionEvidenceServiceImpl implements SuccessionEvidenceService {
    private final TransactionTemplate tx;
    private final SuccessionRequests contexts;
    private final SuccessionAccess access;
    private final ClanAuthorization caller;
    private final SuccessionEvidenceRepository evidence;
    private final SuccessionRequestRepository requests;
    private final SuccessionService service;
    private final PrivateMediaObjects storage;
    private final SuccessionNoticeWriter notices;
    private final AuditLogService audit;
    private final Clock clock;

    @Override
    public SuccessionUploadResponse upload(Long clanId, Long requestId, SuccessionUploadCommand command) {
        String extension = SuccessionProofPolicy.extension(command.contentType());
        SuccessionProofPolicy.size(command.sizeBytes());
        Ticket ticket = tx.execute(status -> {
            SuccessionRequest request = writable(clanId, requestId, command.expectedVersion());
            if (!contexts.details(request)) {
                throw new AccessDeniedException("Request participant or council required to upload evidence");
            }
            long liveTickets = evidence.findByRequestIdOrderById(requestId).stream()
                    .filter(e -> "READY".equals(e.getState()) || e.getRequestRevision() == request.getRevision()
                            && clock.instant().isBefore(e.getExpiresAt())).count();
            if (liveTickets >= 10) {
                SuccessionRequests.conflict("SUCCESSION_EVIDENCE_LIMIT");
            }
            SuccessionEvidence row = new SuccessionEvidence();
            row.setRequestId(requestId);
            row.setUploaderUserId(caller.callerId());
            row.setRequestRevision(request.getRevision());
            row.setContentType(command.contentType());
            row.setSizeBytes(command.sizeBytes());
            row.setState("PENDING");
            row.setExpiresAt(clock.instant().plus(Duration.ofMinutes(10)));
            row.setPendingKey("succession-pending/" + requestId + "/" + UUID.randomUUID() + "." + extension);
            return ticket(evidence.saveAndFlush(row));
        });
        // Signing and object I/O run outside the clan transaction; sealing rechecks authority and revision.
        PrivateMediaFileResponse file = storage.uploadSuccession(ticket.pending(), ticket.mime(), ticket.size());
        tx.executeWithoutResult(status -> checkPending(clanId, requestId, ticket.id(), command.expectedVersion()));
        return new SuccessionUploadResponse(ticket.id(), file);
    }

    @Override
    public SuccessionRequestResponse finalizeUpload(Long clanId, Long requestId, Long evidenceId, long expectedVersion) {
        Ticket ticket = tx.execute(status -> {
            SuccessionRequest request = contexts.find(clanId, requestId, true);
            SuccessionEvidence row = own(requestId, evidenceId);
            if (!"READY".equals(row.getState())) {
                checkPending(clanId, requestId, evidenceId, expectedVersion);
            }
            return ticket(row);
        });
        if (ticket.sealed() != null) {
            return service.get(clanId, requestId);
        }
        String destination = "succession-evidence/" + requestId + "/" + UUID.randomUUID()
                + "." + SuccessionProofPolicy.extension(ticket.mime());
        String sealed = storage.sealSuccession(ticket.pending(), destination, ticket.mime(), ticket.size());
        tx.executeWithoutResult(status -> {
            SuccessionEvidence row = checkPending(clanId, requestId, evidenceId, expectedVersion);
            SuccessionRequest request = contexts.find(clanId, requestId, true);
            row.setSealedKey(sealed);
            row.setState("READY");
            SuccessionRequests.changed(request);
            request.setUpdatedAt(LocalDateTime.now());
            requests.flush();
            var recipients = new HashSet<>(access.council(clanId).userIds());
            recipients.add(request.getRequesterUserId());
            recipients.add(request.getCandidateUserId());
            recipients.add(request.getHolderUserId());
            notices.write(clanId, "REQUEST", requestId, request.getVersion(), "EVIDENCE", recipients, false);
            audit.append(new AuditEntry(caller.callerId(), "SUCCESSION_EVIDENCE_READY", "SUCCESSION_REQUEST", requestId,
                    Map.of("clanId", clanId, "evidenceId", evidenceId, "revision", request.getRevision())));
        });
        return service.get(clanId, requestId);
    }

    @Override
    public PrivateMediaFileResponse download(Long clanId, Long requestId, Long evidenceId) {
        String key = tx.execute(status -> downloadable(clanId, requestId, evidenceId));
        PrivateMediaFileResponse file = storage.downloadSuccession(key);
        tx.executeWithoutResult(status -> downloadable(clanId, requestId, evidenceId));
        return file;
    }

    private SuccessionRequest writable(Long clanId, Long requestId, long version) {
        SuccessionRequest request = contexts.find(clanId, requestId, true);
        SuccessionRequests.version(request, version);
        SuccessionRequests.mutable(request);
        if (!contexts.current(request, access.clan(clanId, false))) {
            SuccessionRequests.conflict("SUCCESSION_AUTHORITY_CHANGED");
        }
        return request;
    }

    private SuccessionEvidence checkPending(Long clanId, Long requestId, Long evidenceId, long version) {
        SuccessionRequest request = writable(clanId, requestId, version);
        SuccessionEvidence row = own(requestId, evidenceId);
        if (!"PENDING".equals(row.getState()) || row.getRequestRevision() != request.getRevision()
                || !clock.instant().isBefore(row.getExpiresAt())) {
            SuccessionRequests.conflict("SUCCESSION_UPLOAD_STALE");
        }
        return row;
    }

    private SuccessionEvidence own(Long requestId, Long evidenceId) {
        SuccessionEvidence row = find(requestId, evidenceId);
        if (!row.getUploaderUserId().equals(caller.callerId())) {
            throw new AccessDeniedException("Only the uploader can finalize evidence");
        }
        return row;
    }

    private String downloadable(Long clanId, Long requestId, Long evidenceId) {
        SuccessionRequest request = contexts.find(clanId, requestId, false);
        access.member(clanId, caller.callerId(), false);
        SuccessionEvidence row = find(requestId, evidenceId);
        if (!"READY".equals(row.getState()) || !contexts.details(request) && !row.getUploaderUserId().equals(caller.callerId())) {
            throw new ResourceNotFoundException("Succession evidence", evidenceId);
        }
        return row.getSealedKey();
    }

    private SuccessionEvidence find(Long requestId, Long evidenceId) {
        return evidence.findByIdAndRequestId(evidenceId, requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Succession evidence", evidenceId));
    }

    private Ticket ticket(SuccessionEvidence row) {
        return new Ticket(row.getId(), row.getPendingKey(), row.getSealedKey(), row.getContentType(), row.getSizeBytes());
    }

    private record Ticket(Long id, String pending, String sealed, String mime, long size) {}
}
