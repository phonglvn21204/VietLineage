package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.MemberPrivacyRequestBody;
import com.company.project.module.familytree.dto.request.PrivacyProcessRequest;
import com.company.project.module.familytree.dto.response.PrivacyRequestResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberPrivacyRequest;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.PrivacyRequestStatus;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.MemberPrivacyRequestMapper;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.MemberMergeRecordRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.MemberPrivacyRequestRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.familytree.service.MemberPrivacyService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;

import jakarta.persistence.criteria.JoinType;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Removes direct identifiers in this module. The retained graph and compliance metadata are not
 * anonymous.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class MemberPrivacyServiceImpl implements MemberPrivacyService {
    private static final String REDACTED = "Thông tin định danh đã được gỡ";
    private final FamilyTreeAuthorization auth;
    private final ClanAuthorization caller;
    private final FamilyTreeRepository trees;
    private final FamilyMemberRepository members;
    private final MemberPrivacyRequestRepository requests;
    private final MemberAccountLinkRepository links;
    private final MemberNameRepository names;
    private final SourceEvidenceRepository evidence;
    private final FamilyRelationshipRepository edges;
    private final SiblingOrderAssertionRepository orders;
    private final ChangeProposalRepository proposals;
    private final MemberMergeRecordRepository merges;
    private final MemberPrivacyRequestMapper mapper;
    private final GenealogyAudit audit;
    private final EvidenceFileStorage files;
    private final TransactionTemplate tx;

    @Override
    @Transactional
    public PrivacyRequestResponse submit(Long treeId, MemberPrivacyRequestBody body) {
        var tree =
                trees.findOneById(treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        var member =
                members.findByIdAndFamilyTreeId(body.getMemberId(), treeId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FamilyMember", body.getMemberId()));
        if (!auth.isOwner(tree.getClan())
                && !links.existsByMemberIdAndTargetUserIdAndStatus(
                        member.getId(), caller.callerId(), AccountLinkStatus.CONFIRMED)) {
            throw new AccessDeniedException("A confirmed self link or the tree owner is required");
        }
        if (member.isDirectIdentifiersRemoved()
                || requests.existsByMemberIdAndStatusIn(
                        member.getId(),
                        List.of(
                                PrivacyRequestStatus.PENDING,
                                PrivacyRequestStatus.PROCESSING,
                                PrivacyRequestStatus.REQUIRES_MANUAL_REVIEW))) {
            conflict("PRIVACY_REQUEST_EXISTS");
        }
        var request =
                MemberPrivacyRequest.builder()
                        .familyTree(tree)
                        .member(member)
                        .requester(caller.caller())
                        .reason(body.getReason())
                        .status(PrivacyRequestStatus.PENDING)
                        .build();
        requests.saveAndFlush(request);
        audit.record(tree, "PRIVACY_REQUEST", "MEMBER", member.getId(), null, null);
        return mapper.response(request);
    }

    private MemberPrivacyRequest request(Long treeId, Long id) {
        return requests.findByIdAndFamilyTreeId(id, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("PrivacyRequest", id));
    }

    @Override
    public PrivacyRequestResponse get(Long treeId, Long id) {
        var request = request(treeId, id);
        if (!auth.isOwner(request.getFamilyTree().getClan())
                && !request.getRequester().getId().equals(caller.callerId())) {
            throw new ResourceNotFoundException("PrivacyRequest", id);
        }
        return mapper.response(request);
    }

    @Override
    public PageResponse<PrivacyRequestResponse> list(Long treeId, Pageable page) {
        var tree =
                trees.findById(treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        boolean owner = auth.isOwner(tree.getClan());
        Long callerId = caller.callerId();
        return PageResponse.from(
                requests.findAll(
                                (r, q, cb) ->
                                        cb.and(
                                                cb.equal(r.get("familyTree").get("id"), treeId),
                                                owner
                                                        ? cb.conjunction()
                                                        : cb.equal(
                                                                r.get("requester").get("id"),
                                                                callerId)),
                                page)
                        .map(mapper::response));
    }

    // Commit the hold before S3 I/O. An outage must not roll the hold back or report erasure
    // completed.
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PrivacyRequestResponse process(Long treeId, Long id, PrivacyProcessRequest body) {
        var held =
                Objects.requireNonNull(
                        tx.execute(
                                s -> {
                                    var tree = auth.lockTreeForWrite(treeId);
                                    var request = request(treeId, id);
                                    var member = request.getMember();
                                    if (request.getVersion() != body.getExpectedVersion()
                                            || member.getVersion()
                                                    != body.getExpectedMemberVersion()) {
                                        conflict("VERSION_CONFLICT");
                                    }
                                    if (request.getStatus() == PrivacyRequestStatus.COMPLETED) {
                                        conflict("PRIVACY_ALREADY_COMPLETED");
                                    }
                                    var sources = evidence.findByFamilyMemberId(member.getId());
                                    if (sources.size() > 20_000) {
                                        conflict("PRIVACY_REFERENCE_LIMIT");
                                    }
                                    boolean unsafeReferences =
                                            member.getOutgoingRelationships().stream()
                                                            .anyMatch(
                                                                    e ->
                                                                            e.getFamilyTree()
                                                                                            == null
                                                                                    || !treeId
                                                                                            .equals(
                                                                                                    e.getFamilyTree()
                                                                                                            .getId()))
                                                    || member.getIncomingRelationships().stream()
                                                            .anyMatch(
                                                                    e ->
                                                                            e.getFamilyTree()
                                                                                            == null
                                                                                    || !treeId
                                                                                            .equals(
                                                                                                    e.getFamilyTree()
                                                                                                            .getId()))
                                                    || member.getRelatedEvents().stream()
                                                            .anyMatch(
                                                                    e ->
                                                                            !tree.getClan()
                                                                                    .getId()
                                                                                    .equals(
                                                                                            e.getClan()
                                                                                                    .getId()))
                                                    || sources.stream()
                                                            .anyMatch(
                                                                    e ->
                                                                            e.getPrivateObjectKey()
                                                                                            != null
                                                                                    && !e.getPrivateObjectKey()
                                                                                            .matches(
                                                                                                    "evidence(-pending)?/"
                                                                                                            + e
                                                                                                                    .getId()
                                                                                                            + "/[0-9a-f-]{36}\\.(pdf|jpg|png|webp)"));
                                    if (!member.isErasurePending()) {
                                        member.setArchived(true);
                                        member.setArchivedAt(LocalDateTime.now());
                                        member.setVisibility(GenealogyVisibility.RESTRICTED);
                                        member.setErasurePending(true);
                                        member.setUpdatedAt(LocalDateTime.now());
                                        tree.setUpdatedAt(LocalDateTime.now());
                                        // Existing PUT lasts five minutes; existing GET lasts one.
                                        // Six minutes covers clock skew.
                                        if (sources.stream()
                                                .anyMatch(e -> e.getPrivateObjectKey() != null)) {
                                            request.setPurgeNotBefore(
                                                    LocalDateTime.now().plusMinutes(6));
                                        }
                                    }
                                    request.setReviewer(caller.caller());
                                    request.setExternalCopiesAttested(
                                            body.isExternalCopiesHandled());
                                    request.setStatus(
                                            !body.isExternalCopiesHandled()
                                                            || member.getMergedInto() != null
                                                            || unsafeReferences
                                                    ? PrivacyRequestStatus.REQUIRES_MANUAL_REVIEW
                                                    : PrivacyRequestStatus.PROCESSING);
                                    request.setUpdatedAt(LocalDateTime.now());
                                    requests.flush();
                                    return new Hold(
                                            mapper.response(request),
                                            sources.stream()
                                                    .filter(e -> e.getPrivateObjectKey() != null)
                                                    .map(SourceEvidence::getId)
                                                    .toList());
                                }));
        var state = held.response();
        if (state.status() != PrivacyRequestStatus.PROCESSING
                || state.purgeNotBefore() != null
                        && LocalDateTime.now().isBefore(state.purgeNotBefore())) {
            return state;
        }
        for (Long evidenceId : held.privateEvidenceIds()) {
            files.purgeEvidence(evidenceId);
        }
        return Objects.requireNonNull(
                tx.execute(
                        s -> {
                            var tree = auth.lockTreeForWrite(treeId);
                            var request = request(treeId, id);
                            var member = request.getMember();
                            if (request.getVersion() != state.version()
                                    || member.getVersion() != state.memberVersion()
                                    || request.getStatus() != PrivacyRequestStatus.PROCESSING) {
                                conflict("VERSION_CONFLICT");
                            }
                            scrub(tree, member);
                            member.setErasurePending(false);
                            member.setDirectIdentifiersRemoved(true);
                            member.setIdentifiersRemovedAt(LocalDateTime.now());
                            member.setUpdatedAt(LocalDateTime.now());
                            request.setReason(REDACTED);
                            request.setCompletedAt(LocalDateTime.now());
                            request.setStatus(PrivacyRequestStatus.COMPLETED);
                            tree.setUpdatedAt(LocalDateTime.now());
                            requests.flush();
                            audit.record(
                                    tree,
                                    "REMOVE_DIRECT_IDENTIFIERS",
                                    "MEMBER",
                                    member.getId(),
                                    state.memberVersion(),
                                    member.getVersion());
                            return mapper.response(request);
                        }));
    }

    private void scrub(FamilyTree tree, FamilyMember member) {
        Long id = member.getId();
        names.deleteByMemberId(id);
        names.flush();
        member.getNames().clear();
        for (var source : evidence.findByFamilyMemberId(id)) {
            source.setTitle(REDACTED);
            source.setDescription(null);
            source.setSourceUrl(null);
            source.setSourceType(null);
            source.setFileUrl(null);
            source.setPrivateObjectKey(null);
            source.setFileSize(null);
            source.setFileContentType(null);
            source.setFileVerifiedAt(null);
            source.setVisibility(GenealogyVisibility.RESTRICTED);
        }
        var incident =
                edges.findAll(
                        (r, q, cb) ->
                                cb.or(
                                        cb.equal(r.get("fromMember").get("id"), id),
                                        cb.equal(r.get("toMember").get("id"), id)),
                        PageRequest.of(0, 20_001));
        if (incident.getTotalElements() > 20_000) {
            conflict("PRIVACY_REFERENCE_LIMIT");
        }
        for (var edge : incident) {
            edge.setSourceNote(REDACTED);
            edge.setDescription(null);
            edge.setVisibility(GenealogyVisibility.RESTRICTED);
            if (edge.getValidFrom() != null) {
                edge.getValidFrom().setRawText(null);
            }
            if (edge.getValidUntil() != null) {
                edge.getValidUntil().setRawText(null);
            }
        }
        var ordered =
                orders.findAll(
                        (r, q, cb) ->
                                cb.or(
                                        cb.equal(r.get("parent").get("id"), id),
                                        cb.equal(r.get("olderMember").get("id"), id),
                                        cb.equal(r.get("youngerMember").get("id"), id)),
                        PageRequest.of(0, 20_001));
        if (ordered.getTotalElements() > 20_000) {
            conflict("PRIVACY_REFERENCE_LIMIT");
        }
        for (var order : ordered) {
            order.setSourceNote(REDACTED);
            order.setVisibility(GenealogyVisibility.RESTRICTED);
        }
        var changed =
                proposals.findAll(
                        (r, q, cb) ->
                                cb.and(
                                        cb.equal(r.get("familyTree").get("id"), tree.getId()),
                                        cb.or(
                                                cb.equal(
                                                        r.join("subjectMember", JoinType.LEFT)
                                                                .get("id"),
                                                        id),
                                                cb.equal(
                                                        r.join("otherMember", JoinType.LEFT)
                                                                .get("id"),
                                                        id),
                                                cb.isNull(r.get("action")))),
                        PageRequest.of(0, 20_001));
        if (changed.getTotalElements() > 20_000) {
            conflict("PRIVACY_REFERENCE_LIMIT");
        }
        for (var proposal : changed) {
            proposal.setTitle(REDACTED);
            proposal.setDescription(null);
            proposal.setPayloadJson(null);
            if (proposal.getStatus() == ChangeProposalStatus.PENDING
                    || proposal.getStatus() == ChangeProposalStatus.DRAFT) {
                proposal.setStatus(ChangeProposalStatus.CANCELLED);
            }
            for (var review : proposal.getReviews()) {
                review.setComment(null);
            }
        }
        // Snapshots include notes from the whole tree, so conservatively remove all recovery
        // payloads in its scope.
        for (var merge : merges.findByFamilyTreeId(tree.getId())) {
            merge.setBeforeJson(null);
            merge.setAfterJson(null);
        }
        for (var status : List.of(AccountLinkStatus.CONFIRMED, AccountLinkStatus.PENDING)) {
            for (var link : links.findByMemberIdAndStatus(id, status)) {
                link.setConfirmedMember(null);
                link.setConfirmedUser(null);
                link.setStatus(AccountLinkStatus.REVOKED);
                link.setRevokedAt(LocalDateTime.now());
                link.setRevokedBy(caller.caller());
            }
        }
        member.getMediaAssets().clear();
        for (var event : member.getRelatedEvents()) {
            event.setName(REDACTED);
            event.setDescription(null);
            event.getMediaAssets().clear();
        }
        member.setFullName("Hồ sơ đã khử thông tin định danh");
        member.setUnknownName(true);
        member.setGender(Gender.UNKNOWN);
        member.setBirthDate(null);
        member.setDeathDate(null);
        member.setDeathAnniversary(null);
        member.setDateOfBirth(null);
        member.setDateOfDeath(null);
        member.setLifeStatus(LifeStatus.UNKNOWN);
        member.setHometown(null);
        member.setBiography(null);
        member.setAvatarUrl(null);
        member.setGenerationLevel(null);
        member.setUser(null);
    }

    private void conflict(String code) {
        throw new GenealogyException(
                code, "Privacy processing requires review or retry", HttpStatus.CONFLICT);
    }

    private record Hold(PrivacyRequestResponse response, List<Long> privateEvidenceIds) {}
}
