package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.DuplicateReviewRequest;
import com.company.project.module.familytree.dto.response.DuplicateReviewCommandResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewMatchResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewPreviewResponse;
import com.company.project.module.familytree.dto.response.DuplicateReviewResponse;
import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.DuplicateReviewAction;
import com.company.project.module.familytree.enums.DuplicateReviewOrigin;
import com.company.project.module.familytree.enums.DuplicateStatus;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.DuplicateReviewMapper;
import com.company.project.module.familytree.model.DuplicateDetectionSnapshot;
import com.company.project.module.familytree.repository.DuplicateSuggestionRepository;
import com.company.project.module.familytree.service.DuplicateReviewService;
import com.company.project.module.familytree.support.DuplicateDetectionReader;
import com.company.project.module.familytree.support.DuplicateReviewAccess;
import com.company.project.module.familytree.support.DuplicateReviewScope;
import com.company.project.module.familytree.support.GenealogyAudit;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class DuplicateReviewServiceImpl implements DuplicateReviewService {
    private final DuplicateReviewAccess access;
    private final DuplicateDetectionReader reader;
    private final DuplicateSuggestionRepository reviews;
    private final DuplicateReviewMapper mapper;
    private final GenealogyAudit audit;
    private final ClanAuthorization caller;
    private final EntityManager em;

    @Override
    public DuplicateReviewPreviewResponse preview(Long treeId, Long a, Long b) {
        distinct(a, b);
        var tree = access.read(treeId);
        reader.requireEligible(treeId, a);
        reader.requireEligible(treeId, b);
        var snapshot = reader.read(tree);
        var pair = DuplicateDetectionSnapshot.Pair.of(a, b);
        var row = reviews.findByFamilyTreeIdAndSourceMemberIdAndDuplicateMemberIdAndRecordOrigin(
                treeId, pair.low(), pair.high(), DuplicateReviewOrigin.MVP);
        var match = reader.match(snapshot, a, b);
        List<DuplicateReviewAction> actions = new ArrayList<>();
        if (match.isPresent()) {
            actions.add(DuplicateReviewAction.DISMISS);
            actions.add(DuplicateReviewAction.CONFIRM);
        }
        if (row.isPresent()) {
            actions.add(DuplicateReviewAction.REOPEN);
        }
        return new DuplicateReviewPreviewResponse(treeId, tree.getVersion(), a, snapshot.member(a).getVersion(),
                b, snapshot.member(b).getVersion(), DuplicateDetectionSnapshot.METHOD, snapshot.key(a, b),
                row.map(r -> mapper.response(r, DuplicateReviewScope.currentness(r, snapshot, reader))).orElse(null),
                match.map(m -> new DuplicateReviewMatchResponse(m.rankingScore(), m.signals(), m.warnings())).orElse(null),
                List.copyOf(actions));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DuplicateReviewCommandResponse decide(Long treeId, DuplicateReviewRequest request) {
        Long a = request.memberAId(), b = request.memberBId();
        distinct(a, b);
        var tree = access.write(treeId);
        reader.requireEligible(treeId, a);
        reader.requireEligible(treeId, b);
        var snapshot = reader.read(tree);
        if (request.expectedTreeVersion() != tree.getVersion()
                || request.expectedAVersion() != snapshot.member(a).getVersion()
                || request.expectedBVersion() != snapshot.member(b).getVersion()) {
            throw conflict("VERSION_CONFLICT");
        }
        if (!DuplicateDetectionSnapshot.METHOD.equals(request.detectionMethod())
                || !snapshot.key(a, b).equals(request.snapshotKey())) {
            throw conflict("DUPLICATE_CONTEXT_CHANGED");
        }
        var pair = DuplicateDetectionSnapshot.Pair.of(a, b);
        var existingId = reviews.lockId(treeId, pair.low(), pair.high(), DuplicateReviewOrigin.MVP);
        DuplicateSuggestion row = existingId.map(id -> {
            var loaded = reviews.findById(id).orElseThrow();
            em.refresh(loaded);
            return loaded;
        }).orElse(null);
        if (request.expectedReviewVersion() != (row == null ? -1 : row.getVersion())) {
            throw conflict("VERSION_CONFLICT");
        }
        if (request.action() == DuplicateReviewAction.REOPEN) {
            if (row == null) {
                throw conflict("VERSION_CONFLICT");
            }
        } else if (reader.match(snapshot, a, b).isEmpty()) {
            throw conflict("DUPLICATE_NOT_A_CANDIDATE");
        }
        DuplicateStatus status = switch (request.action()) {
            case DISMISS -> DuplicateStatus.REJECTED;
            case CONFIRM -> DuplicateStatus.CONFIRMED;
            case REOPEN -> DuplicateStatus.PENDING;
        };
        if (row != null && row.getStatus() == status && snapshot.key(a, b).equals(row.getContextKey())
                && row.getReviewer().getId().equals(caller.callerId())) {
            throw conflict("STATE_UNCHANGED");
        }
        boolean created = row == null;
        Long before = created ? null : row.getVersion();
        if (created) {
            row = DuplicateSuggestion.builder().recordOrigin(DuplicateReviewOrigin.MVP).familyTree(tree)
                    .sourceMember(snapshot.member(pair.low())).duplicateMember(snapshot.member(pair.high())).build();
        }
        row.setReviewer(caller.caller());
        row.setStatus(status);
        row.setObservedTreeVersion(tree.getVersion());
        row.setObservedSourceVersion(snapshot.member(pair.low()).getVersion());
        row.setObservedDuplicateVersion(snapshot.member(pair.high()).getVersion());
        row.setDetectionMethod(DuplicateDetectionSnapshot.METHOD);
        row.setContextKey(snapshot.key(a, b));
        row.setReviewedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        reviews.saveAndFlush(row);
        audit.review(tree, row, request.action(), before);
        return new DuplicateReviewCommandResponse(created,
                mapper.response(row, DuplicateReviewScope.currentness(row, snapshot, reader)));
    }

    @Override
    public PageResponse<DuplicateReviewResponse> list(Long treeId, DuplicateStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 50 || (long) page * size > Integer.MAX_VALUE
                || status == DuplicateStatus.MERGED) {
            throw new BadRequestException("Invalid duplicate review page");
        }
        var tree = access.read(treeId);
        var snapshot = reader.read(tree);
        var scope = DuplicateReviewScope.eligible(treeId);
        if (status != null) {
            scope = scope.and((r, q, cb) -> cb.equal(r.get("status"), status));
        }
        var rows = reviews.findAll(scope, PageRequest.of(page, size, Sort.by("id")));
        return PageResponse.from(rows.map(r -> mapper.response(r,
                DuplicateReviewScope.currentness(r, snapshot, reader))));
    }

    private static void distinct(Long a, Long b) {
        if (a == null || b == null || a < 1 || b < 1 || a.equals(b)) {
            throw new BadRequestException("Choose two distinct profiles");
        }
    }

    private static GenealogyException conflict(String code) {
        return new GenealogyException(code, "Duplicate review conflicts with current data", HttpStatus.CONFLICT);
    }
}

