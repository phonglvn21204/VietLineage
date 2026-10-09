package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.SiblingOrderAssertion;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SiblingOrderAssertionRepository
        extends JpaRepository<SiblingOrderAssertion, Long>,
                JpaSpecificationExecutor<SiblingOrderAssertion> {
    @Override
    @EntityGraph(attributePaths = {"parent", "olderMember", "youngerMember"})
    Page<SiblingOrderAssertion> findAll(Specification<SiblingOrderAssertion> spec, Pageable page);
}
