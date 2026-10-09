package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface MemberAccountLinkRepository
        extends JpaRepository<MemberAccountLink, Long>,
                JpaSpecificationExecutor<MemberAccountLink> {
    @Override
    @EntityGraph(attributePaths = {"member", "targetUser", "familyTree"})
    Page<MemberAccountLink> findAll(Specification<MemberAccountLink> scope, Pageable page);

    Optional<MemberAccountLink> findByIdAndFamilyTreeId(Long id, Long treeId);

    boolean existsByFamilyTreeIdAndConfirmedUserId(Long treeId, Long userId);

    boolean existsByConfirmedMemberId(Long memberId);

    boolean existsByMemberIdAndTargetUserIdAndStatus(
            Long memberId, Long userId, AccountLinkStatus status);

    List<MemberAccountLink> findByMemberIdAndStatus(Long memberId, AccountLinkStatus status);
}
