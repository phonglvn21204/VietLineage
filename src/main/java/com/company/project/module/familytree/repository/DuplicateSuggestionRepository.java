package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.DuplicateReviewOrigin;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface DuplicateSuggestionRepository extends JpaRepository<DuplicateSuggestion, Long>,
        JpaSpecificationExecutor<DuplicateSuggestion> {
    Optional<DuplicateSuggestion> findByFamilyTreeIdAndSourceMemberIdAndDuplicateMemberIdAndRecordOrigin(
            Long treeId, Long sourceId, Long duplicateId, DuplicateReviewOrigin origin);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d.id from DuplicateSuggestion d where d.familyTree.id=:treeId "
            + "and d.sourceMember.id=:sourceId and d.duplicateMember.id=:duplicateId and d.recordOrigin=:origin")
    Optional<Long> lockId(@Param("treeId") Long treeId, @Param("sourceId") Long sourceId,
            @Param("duplicateId") Long duplicateId, @Param("origin") DuplicateReviewOrigin origin);
}

