package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.TreeNavigationLink;
import com.company.project.module.familytree.enums.TreeNavigationStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TreeNavigationLinkRepository extends JpaRepository<TreeNavigationLink, Long> {
    Optional<TreeNavigationLink> findByCodeHash(String codeHash);
    List<TreeNavigationLink> findBySourceMemberFamilyTreeIdAndSourceMemberIdInAndStatus(
            Long treeId, List<Long> memberIds, TreeNavigationStatus status);
    boolean existsBySourceMemberIdAndTargetTreeIdAndStatus(Long sourceMemberId, Long targetTreeId,
            TreeNavigationStatus status);
    List<TreeNavigationLink> findByTargetClanIdAndStatus(Long targetClanId, TreeNavigationStatus status);
}
