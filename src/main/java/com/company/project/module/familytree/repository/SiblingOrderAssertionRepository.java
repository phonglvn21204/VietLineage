package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.SiblingOrderAssertion;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SiblingOrderAssertionRepository
        extends JpaRepository<SiblingOrderAssertion, Long>,
                JpaSpecificationExecutor<SiblingOrderAssertion> {
    @Override
    @EntityGraph(attributePaths = {"parent", "olderMember", "youngerMember"})
    Page<SiblingOrderAssertion> findAll(Specification<SiblingOrderAssertion> spec, Pageable page);

    // Scrubbing assertion text does not need the three related member profiles.
    @Query("""
            select o from SiblingOrderAssertion o
            where o.parent.id = :memberId
               or o.olderMember.id = :memberId
               or o.youngerMember.id = :memberId
            """)
    Page<SiblingOrderAssertion> findIncidentToMember(@Param("memberId") Long memberId, Pageable page);
}
