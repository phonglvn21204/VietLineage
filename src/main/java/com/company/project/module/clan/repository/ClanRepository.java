package com.company.project.module.clan.repository;

import com.company.project.module.clan.entity.Clan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ClanRepository extends JpaRepository<Clan, Long> {
    @Query("select c from Clan c where c.owner.id = :userId or exists "
            + "(select m.id from ClanMembership m where m.clan = c and m.user.id = :userId "
            + "and m.status = com.company.project.module.clan.enums.MembershipStatus.ACTIVE)")
    Page<Clan> findAccessibleByUserId(@Param("userId") Long userId, Pageable pageable);

    Optional<Clan> findByCode(String code);

    boolean existsByCode(String code);

    @Query(value = "select id from clans where id = :id for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id);

    /**
     * Platform-admin oversight listing with an optional name substring filter.
     */
    @Query("select c from Clan c where (:name is null or lower(c.name) like lower(concat('%', cast(:name as string), '%')))")
    Page<Clan> searchForAdministration(@Param("name") String name, Pageable pageable);
}

