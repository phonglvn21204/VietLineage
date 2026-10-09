package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.MemberName;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberNameRepository extends JpaRepository<MemberName, Long> {
    void deleteByMemberId(Long memberId);
}
