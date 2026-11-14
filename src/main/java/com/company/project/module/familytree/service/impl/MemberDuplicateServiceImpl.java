package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.response.MemberDuplicateCandidateResponse;
import com.company.project.module.familytree.dto.response.MemberDuplicateCandidatesResponse;
import com.company.project.module.familytree.dto.response.MemberDuplicateCheckResponse;
import com.company.project.module.familytree.dto.request.MemberDuplicateCheckRequest;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.DuplicateReviewCurrentness;
import com.company.project.module.familytree.enums.DuplicateStatus;
import com.company.project.module.familytree.model.DuplicateDetectionSnapshot;
import com.company.project.module.familytree.repository.DuplicateSuggestionRepository;
import com.company.project.module.familytree.service.MemberDuplicateService;
import com.company.project.module.familytree.support.DuplicateDetectionReader;
import com.company.project.module.familytree.support.DuplicateReviewScope;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class MemberDuplicateServiceImpl implements MemberDuplicateService {
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization caller;
    private final DuplicateDetectionReader reader;
    private final DuplicateSuggestionRepository reviews;

    @Override
    public MemberDuplicateCheckResponse check(Long treeId, MemberDuplicateCheckRequest request) {
        caller.caller();
        var tree = authorization.readTree(treeId);
        authorization.requireWrite(tree.getClan());
        String name = VietnameseNameNormalizer.display(request.fullName());
        String search = VietnameseNameNormalizer.search(name);
        Set<Long> parentIds = request.parentIds() == null ? Set.of() : request.parentIds();
        for (Long id : parentIds) {
            reader.requireEligible(treeId, id);
        }
        var snapshot = reader.read(tree);
        var candidates = new ArrayList<MemberDuplicateCheckResponse.Candidate>();
        for (var member : snapshot.members().values()) {
            if (!search.equals(VietnameseNameNormalizer.search(member.getFullName()))) {
                continue;
            }
            var profile = snapshot.profiles().get(member.getId());
            var parents = profile.parents().stream().map(p -> p.memberId()).distinct().sorted()
                    .map(snapshot.members()::get).filter(Objects::nonNull)
                    .map(p -> new MemberDuplicateCheckResponse.Parent(p.getId(), p.getFullName())).toList();
            Integer year = member.getBirthDate() != null ? member.getBirthDate().getYear()
                    : member.getDateOfBirth() == null ? null : member.getDateOfBirth().getYear();
            candidates.add(new MemberDuplicateCheckResponse.Candidate(member.getId(), member.getFullName(), year,
                    parents, name.equalsIgnoreCase(VietnameseNameNormalizer.display(member.getFullName())),
                    parents.stream().anyMatch(p -> parentIds.contains(p.id())),
                    year != null && year.equals(request.birthYear())));
        }
        candidates.sort(Comparator.comparing(MemberDuplicateCheckResponse.Candidate::sharedParent).reversed()
                .thenComparing(Comparator.comparing(MemberDuplicateCheckResponse.Candidate::sameBirthYear).reversed())
                .thenComparing(MemberDuplicateCheckResponse.Candidate::memberId));
        return new MemberDuplicateCheckResponse(treeId, candidates.size(), candidates.stream().limit(20).toList());
    }

    @Override
    public MemberDuplicateCandidatesResponse candidates(Long treeId, Long memberId, int limit) {
        if (limit < 1 || limit > 50) {
            throw new BadRequestException("Duplicate candidate limit must be between 1 and 50");
        }
        caller.caller();
        var tree = authorization.readTree(treeId);
        authorization.requireWrite(tree.getClan());
        var source = reader.requireEligible(treeId, memberId);
        var snapshot = reader.read(tree);
        Specification<DuplicateSuggestion> rejected = DuplicateReviewScope.eligible(treeId).and((r, q, cb) ->
                cb.and(cb.equal(r.get("status"), DuplicateStatus.REJECTED),
                        cb.equal(r.get("reviewer").get("id"), caller.callerId()),
                        cb.or(cb.equal(r.get("sourceMember").get("id"), memberId),
                                cb.equal(r.get("duplicateMember").get("id"), memberId))));
        var incident = reviews.findAll(rejected, PageRequest.of(0, DuplicateDetectionReader.MEMBER_LIMIT));
        DuplicateDetectionReader.complete(incident.getTotalElements(), DuplicateDetectionReader.MEMBER_LIMIT);
        Set<Long> suppressed = new HashSet<>();
        for (var review : incident) {
            if (DuplicateReviewScope.currentness(review, snapshot, reader) == DuplicateReviewCurrentness.CURRENT) {
                Long a = review.getSourceMember().getId(), b = review.getDuplicateMember().getId();
                suppressed.add(a.equals(memberId) ? b : a);
            }
        }
        var candidates = new ArrayList<MemberDuplicateCandidateResponse>();
        for (var member : snapshot.members().values()) {
            Long id = member.getId();
            if (id.equals(memberId) || suppressed.contains(id)) {
                continue;
            }
            reader.match(snapshot, memberId, id).ifPresent(match -> candidates.add(
                    new MemberDuplicateCandidateResponse(id, member.getVersion(), member.getFullName(),
                            match.rankingScore(), match.signals(), match.warnings())));
        }
        candidates.sort(Comparator.comparingInt(MemberDuplicateCandidateResponse::rankingScore)
                .reversed().thenComparing(MemberDuplicateCandidateResponse::memberId));
        return new MemberDuplicateCandidatesResponse(treeId, tree.getVersion(), memberId, source.getVersion(),
                DuplicateDetectionSnapshot.METHOD, candidates.size(), limit, candidates.size() > limit,
                candidates.stream().limit(limit).toList());
    }
}
