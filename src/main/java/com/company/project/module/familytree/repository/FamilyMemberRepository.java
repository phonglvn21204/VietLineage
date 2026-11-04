package com.company.project.module.familytree.repository;

import com.company.project.module.familytree.entity.FamilyMember;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;
import java.util.Collection;

@Repository
public interface FamilyMemberRepository
        extends JpaRepository<FamilyMember, Long>,
                JpaSpecificationExecutor<FamilyMember>,
                FamilyMemberSearchRepository {
    interface MemberTreeOrigin {
        Long getMemberId();
        Long getTreeId();
        String getTreeName();
        long getTreeVersion();
    }

    @Query("select m.id as memberId, t.id as treeId, t.name as treeName, t.version as treeVersion "
            + "from FamilyMember m join m.familyTree t where m.id in :ids")
    List<MemberTreeOrigin> findOriginsByIds(@Param("ids") Collection<Long> ids);

    Page<FamilyMember> findByFamilyTreeId(Long familyTreeId, Pageable pageable);
    long countByFamilyTreeClanId(Long clanId);

    @Query("select t.clan.id from FamilyTree t where t.id = :id")
    Optional<Long> findTreeClanId(@Param("id") Long treeId);

    // Scalar first touch avoids a stale member in the persistence context before acquiring the tree
    // lock.
    @Query("select m.familyTree.id from FamilyMember m where m.id = :id")
    Optional<Long> findTreeId(@Param("id") Long id);

    Optional<FamilyMember> findByIdAndFamilyTreeId(Long id, Long treeId);

    Optional<FamilyMember> findByIdAndFamilyTreeClanId(Long id, Long clanId);
}
