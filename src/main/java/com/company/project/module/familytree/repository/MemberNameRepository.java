package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.MemberName;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface MemberNameRepository
        extends JpaRepository<MemberName, Long>, JpaSpecificationExecutor<MemberName> {
    void deleteByMemberId(Long memberId);
    List<MemberName> findByMemberId(Long memberId);
}
