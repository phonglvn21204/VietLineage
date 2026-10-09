package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.MemberPrivacyRequest;
import com.company.project.module.familytree.enums.PrivacyRequestStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.Optional;

public interface MemberPrivacyRequestRepository
        extends JpaRepository<MemberPrivacyRequest, Long>,
                JpaSpecificationExecutor<MemberPrivacyRequest> {
    Optional<MemberPrivacyRequest> findByIdAndFamilyTreeId(Long id, Long treeId);

    boolean existsByMemberIdAndStatusIn(Long memberId, Collection<PrivacyRequestStatus> statuses);
}
