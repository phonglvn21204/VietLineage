package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Kiểm tra quan hệ không làm sai cấu trúc gia phả trước khi bên gọi lưu dữ liệu.
 *
 * <p>Bên gọi phải giữ transaction và khóa clan trước khóa cây trong suốt quá trình kiểm tra và ghi,
 * kể cả khi duyệt đề xuất hoặc merge thành viên, để tránh hai thao tác cùng vượt qua kiểm tra.
 */
@Service
@RequiredArgsConstructor
class FamilyRelationshipInvariantServiceImpl implements FamilyRelationshipInvariantService {
    private final FamilyRelationshipRepository relationships;
    private final VietnamConsanguinityChecker consanguinity;

    /**
     * Kiểm tra một quan hệ chuẩn bị tạo hoặc sửa.
     * Nếu đã ACCEPTED, ghép quan hệ này với các quan hệ đã xác nhận của clan để kiểm tra
     * trùng quan hệ, xung đột cha/mẹ ruột và vòng lặp trước khi lưu.
     */
    @Override
    public void validate(FamilyRelationship edge) {
        validateCandidate(edge, true);
    }

    @Override
    public void validateUpdate(FamilyRelationship previous, FamilyRelationship candidate) {
        boolean changed = previous.getStatus() != RelationshipStatus.ACCEPTED
                || previous.getRelationshipType() != candidate.getRelationshipType()
                || !Objects.equals(previous.getFromMember().getId(), candidate.getFromMember().getId())
                || !Objects.equals(previous.getToMember().getId(), candidate.getToMember().getId())
                || !Objects.equals(previous.getEpisode(), candidate.getEpisode())
                || !Objects.equals(previous.getHistoricalRecordReason(), candidate.getHistoricalRecordReason())
                || (candidate.getPartnershipState() == PartnershipState.ACTIVE
                        && previous.getPartnershipState() != candidate.getPartnershipState());
        validateCandidate(candidate, changed);
    }

    private void validateCandidate(FamilyRelationship edge, boolean checkPartnership) {
        validateRelationshipFacts(edge, false);
        // Quan hệ chưa được xác nhận không chiếm vai trò cha/mẹ hoặc khóa chống trùng.
        if (edge.getStatus() != RelationshipStatus.ACCEPTED) {
            edge.setCanonicalKey(null);
            return;
        }
        List<FamilyRelationship> existing =
                relationships
                        .findByFamilyTreeClanIdAndStatus(
                                edge.getFamilyTree().getClan().getId(), RelationshipStatus.ACCEPTED)
                        .stream()
                        .filter(e -> !Objects.equals(e.getId(), edge.getId()))
                        .toList();
        // Khi sửa, thay phiên bản cũ bằng bản đang kiểm tra để không tự báo trùng.
        var finalEdges = new ArrayList<>(existing);
        finalEdges.add(edge);
        validateAll(finalEdges);
        if (checkPartnership) {
            validateNewPartnerships(finalEdges, List.of(edge));
        }
    }

    @Override
    public void validateNewPartnerships(List<FamilyRelationship> finalEdges, List<FamilyRelationship> newEdges) {
        var evidence = finalEdges.stream().filter(e -> e.getStatus() == RelationshipStatus.ACCEPTED).toList();
        for (var edge : newEdges) {
            if (edge.getStatus() != RelationshipStatus.ACCEPTED
                    || !RelationshipType.isPartnership(edge.getRelationshipType())) {
                continue;
            }
            var assessment = consanguinity.assessRelationships(evidence, edge.getFromMember().getId(),
                    edge.getToMember().getId());
            boolean historical = edge.getHistoricalRecordReason() != null
                    && !edge.getHistoricalRecordReason().isBlank();
            if (!historical) {
                if (assessment.limitReached()) {
                    conflict("CONSANGUINITY_CHECK_INCOMPLETE", "Ancestry check reached its limit; review required");
                }
                if (assessment.prohibited()) {
                    conflict("CONSANGUINITY_PROHIBITED", "Recorded family relationships prohibit this partnership in Vietnam");
                }
                if (assessment.requiresReview()) {
                    conflict("CONSANGUINITY_REVIEW_REQUIRED", "Recorded family relationship evidence requires review");
                }
            }
        }
    }

    /**
     * Kiểm tra riêng một quan hệ: hai đầu khác nhau và đúng phạm vi cây/clan, loại quan hệ,
     * vai trò cha/mẹ và các mốc thời gian phải hợp lệ.
     *
     * @param allowHistoricalMembers true khi kiểm tra cả danh sách có quan hệ lịch sử;
     *     false khi tạo/sửa để chặn hồ sơ đã archive hoặc merge
     */
    private void validateRelationshipFacts(
            FamilyRelationship edge, boolean allowHistoricalMembers) {
        if (edge.getFromMember().getId().equals(edge.getToMember().getId())) {
            throw new BadRequestException("Self relationships are invalid");
        }
        Long treeId = edge.getFamilyTree().getId();
        if (!treeId.equals(edge.getFromMember().getFamilyTree().getId())) {
            throw new BadRequestException("Relationship origin must be the FROM member's tree");
        }
        for (FamilyMember member : List.of(edge.getFromMember(), edge.getToMember())) {
            if (!treeId.equals(member.getFamilyTree().getId())) {
                if (!edge.getFamilyTree().getClan().getId().equals(member.getFamilyTree().getClan().getId())
                        || (edge.getRelationshipType() != RelationshipType.PARENT_CHILD
                                && edge.getRelationshipType() != RelationshipType.SPOUSE)) {
                    throw new BadRequestException("Cross-tree relationships require the same clan and PARENT_CHILD or SPOUSE");
                }
            }
            // Giữ được quan hệ lịch sử, nhưng không cho tạo/sửa với hồ sơ đã archive hoặc merge.
            if (!allowHistoricalMembers && (member.isArchived() || member.getMergedInto() != null)) {
                conflict("MEMBER_ARCHIVED", "Relationship endpoint is archived");
            }
        }
        if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD) {
            if (edge.getParentageKind() == null || edge.getParentRole() == null) {
                throw new BadRequestException("Parentage kind and role are required");
            }
            if (edge.getStatus() == RelationshipStatus.ACCEPTED) {
                validateParentBirthOrder(edge.getFromMember(), edge.getToMember());
            }
        } else if (edge.getParentRole() != null) {
            throw new BadRequestException("Parent role applies to parent-child relationships");
        }
        // Dùng một biểu diễn thống nhất để các quan hệ tương đương không né kiểm tra trùng/cycle.
        if (edge.getRelationshipType() == RelationshipType.ADOPTIVE_PARENT
                || edge.getRelationshipType() == RelationshipType.ADOPTIVE_CHILD
                || edge.getRelationshipType() == RelationshipType.SIBLING
                || edge.getRelationshipType() == RelationshipType.GRANDPARENT_GRANDCHILD) {
            throw new BadRequestException("Use canonical PARENT_CHILD or a sourced assertion");
        }
        if (edge.getValidFrom() != null) {
            edge.getValidFrom().validate();
        }
        if (edge.getValidUntil() != null) {
            edge.getValidUntil().validate();
        }
        // Ngày có thể chỉ biết năm/tháng: chỉ chặn khi chắc chắn kết thúc trước bắt đầu.
        if (edge.getValidFrom() != null
                && edge.getValidUntil() != null
                && edge.getValidFrom().earliest() != null
                && edge.getValidUntil().latest() != null
                && edge.getValidFrom().earliest().isAfter(edge.getValidUntil().latest())) {
            throw new BadRequestException("Relationship end precedes start");
        }
        if (edge.getRelationshipType() != RelationshipType.ANCESTOR_ASSERTION
                && edge.getAssertedGenerations() != null) {
            throw new BadRequestException(
                    "assertedGenerations applies only to ancestor assertions");
        }
    }

    /**
     * Kiểm tra danh sách quan hệ dự kiến sau chỉnh sửa hoặc merge.
     * Các quan hệ ACCEPTED phải không trùng, không tranh cùng vai trò cha/mẹ ruột
     * và không tạo vòng lặp tổ tiên. Hàm cũng cập nhật canonicalKey trên từng quan hệ.
     */
    @Override
    public void validateAll(List<FamilyRelationship> finalEdges) {
        Set<String> biologicalParentRoles = new HashSet<>();
        Set<String> canonicalKeys = new HashSet<>();
        Map<Long, List<Long>> descendantsByAncestor = new HashMap<>();
        Map<Long, Integer> incomingAncestryCounts = new HashMap<>();
        for (var edge : finalEdges) {
            // Danh sách sau chỉnh sửa/merge có thể chứa quan hệ lịch sử với hồ sơ đã archive.
            validateRelationshipFacts(edge, true);
            if (edge.getStatus() != RelationshipStatus.ACCEPTED) {
                edge.setCanonicalKey(null);
                continue;
            }
            // Mỗi người con chỉ có một FATHER và một MOTHER ruột được xác nhận.
            // UNSPECIFIED và cha/mẹ nuôi không bị giới hạn bởi rule này.
            if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD
                    && edge.getParentageKind() == ParentageKind.BIOLOGICAL
                    && edge.getParentRole() != ParentRole.UNSPECIFIED
                    && !biologicalParentRoles.add(
                            edge.getToMember().getId() + ":" + edge.getParentRole())) {
                conflict("PARENT_CONFLICT", "An accepted biological parent already has this role");
            }
            edge.setCanonicalKey(canonicalKey(edge));
            if (!canonicalKeys.add(edge.getCanonicalKey())) {
                conflict("DUPLICATE_RELATIONSHIP", "Accepted relationship already exists");
            }
            // Chỉ quan hệ tổ tiên có hướng mới tham gia kiểm tra cycle; vợ/chồng không tham gia.
            if (RelationshipType.isAncestry(edge.getRelationshipType())) {
                Long ancestorId = edge.getFromMember().getId();
                Long descendantId = edge.getToMember().getId();
                descendantsByAncestor
                        .computeIfAbsent(ancestorId, ignored -> new ArrayList<>())
                        .add(descendantId);
                incomingAncestryCounts.putIfAbsent(ancestorId, 0);
                incomingAncestryCounts.merge(descendantId, 1, Integer::sum);
            }
        }
        validateNoAncestryCycle(descendantsByAncestor, incomingAncestryCounts);
    }

    /**
     * Phát hiện vòng lặp tổ tiên bằng cách lần lượt loại các đỉnh không còn cạnh đi vào.
     * Nếu không xử lý hết các đỉnh thì báo ANCESTRY_CYCLE.
     *
     * @param descendantsByAncestor các cạnh từ tổ tiên đến hậu duệ trong đồ thị cần kiểm tra
     * @param incomingAncestryCounts số cạnh đi vào mỗi người; bị giảm trực tiếp khi duyệt
     */
    private void validateNoAncestryCycle(
            Map<Long, List<Long>> descendantsByAncestor,
            Map<Long, Integer> incomingAncestryCounts) {
        // Thuật toán Kahn: bắt đầu từ những người không còn cạnh tổ tiên đi vào.
        var membersWithoutAncestors = new ArrayDeque<Long>();
        incomingAncestryCounts.forEach(
                (memberId, incomingCount) -> {
                    if (incomingCount == 0) {
                        membersWithoutAncestors.add(memberId);
                    }
                });
        int processedMemberCount = 0;
        while (!membersWithoutAncestors.isEmpty()) {
            Long ancestorId = membersWithoutAncestors.remove();
            processedMemberCount++;
            // Bỏ cạnh từ người vừa xử lý; hậu duệ hết cạnh đi vào sẽ được xử lý tiếp.
            for (Long descendantId : descendantsByAncestor.getOrDefault(ancestorId, List.of())) {
                if (incomingAncestryCounts.merge(descendantId, -1, Integer::sum) == 0) {
                    membersWithoutAncestors.add(descendantId);
                }
            }
        }
        // Nếu còn người chưa xử lý thì có vòng lặp, ví dụ A → B → C → A.
        if (processedMemberCount != incomingAncestryCounts.size()) {
            conflict("ANCESTRY_CYCLE", "Relationship would create an ancestry cycle");
        }
    }

    /**
     * Tạo khóa so sánh trùng từ loại quan hệ, hai thành viên và thông tin phân biệt
     * như parentageKind, episode hoặc số thế hệ. Hàm chỉ trả khóa, không lưu dữ liệu.
     * Bên gọi phải chuẩn hóa thứ tự hai đầu của quan hệ không có hướng trước khi gọi.
     */
    @Override
    public String canonicalKey(FamilyRelationship edge) {
        // Khóa nghiệp vụ nhận diện quan hệ trùng; bên gọi đã chuẩn hóa hai đầu vợ/chồng.
        String key =
                edge.getRelationshipType()
                        + ":"
                        + edge.getFromMember().getId()
                        + ":"
                        + edge.getToMember().getId();
        if (edge.getRelationshipType() == RelationshipType.PARENT_CHILD) {
            key += ":" + edge.getParentageKind();
            // Episode phân biệt các lần nhận nuôi/quan hệ pháp lý; cha/mẹ ruột không chia episode.
            if (edge.getParentageKind() != ParentageKind.BIOLOGICAL) {
                key += ":" + edge.getEpisode();
            }
        }
        if (RelationshipType.isPartnership(edge.getRelationshipType())) {
            // Cùng hai người vẫn có thể có nhiều lần kết hôn, nên episode là một phần của khóa.
            key += ":" + edge.getEpisode();
        }
        if (edge.getRelationshipType() == RelationshipType.ANCESTOR_ASSERTION) {
            key += ":" + edge.getAssertedGenerations();
        }
        return key;
    }

    /**
     * Kiểm tra lại thứ tự ngày sinh trong các quan hệ cha/mẹ–con ACCEPTED có thành viên này.
     * Dùng khi sửa ngày sinh hoặc khôi phục hồ sơ để tránh làm sai quan hệ đã tồn tại.
     */
    @Override
    public void validateMemberDates(FamilyMember member) {
        // Sửa ngày sinh hoặc khôi phục hồ sơ cũng phải kiểm tra lại quan hệ cha/mẹ–con đã có.
        for (FamilyRelationship edge :
                relationships.findByFamilyTreeClanIdAndStatus(
                        member.getFamilyTree().getClan().getId(), RelationshipStatus.ACCEPTED)) {
            if (edge.getRelationshipType() != RelationshipType.PARENT_CHILD) {
                continue;
            }
            if (edge.getFromMember().getId().equals(member.getId())
                    || edge.getToMember().getId().equals(member.getId())) {
                validateParentBirthOrder(edge.getFromMember(), edge.getToMember());
            }
        }
    }

    /**
     * Khi có đủ mốc ngày, mọi quan hệ cha/mẹ–con phải chứng minh cha/mẹ sinh trước con.
     * Không đoán tuổi từ ngày âm lịch, ngày gần đúng hoặc mốc chưa biết.
     */
    private void validateParentBirthOrder(FamilyMember parent, FamilyMember child) {
        GenealogyDate parentBirth =
                parent.getBirthDate() == null
                        ? GenealogyDate.exact(parent.getDateOfBirth())
                        : parent.getBirthDate();
        GenealogyDate childBirth =
                child.getBirthDate() == null
                        ? GenealogyDate.exact(child.getDateOfBirth())
                        : child.getBirthDate();
        // Khoảng ngày giao nhau chưa chứng minh được cha/mẹ lớn tuổi hơn con.
        if (parentBirth != null
                && childBirth != null
                && parentBirth.latest() != null
                && childBirth.earliest() != null
                && !parentBirth.latest().isBefore(childBirth.earliest())) {
            conflict("PARENT_DATE_CONFLICT", "Parent must be older than child");
        }
    }

    private void conflict(String code, String message) {
        throw new GenealogyException(code, message, HttpStatus.CONFLICT);
    }   
}
