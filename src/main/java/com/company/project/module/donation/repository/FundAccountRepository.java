package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.FundAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface FundAccountRepository extends JpaRepository<FundAccount, Long> {
    Page<FundAccount> findByClanId(Long clanId, Pageable pageable);

    boolean existsByIdAndClanId(Long id, Long clanId);

    @Query(value = "select id from fund_accounts where id = :id and clan_id = :clanId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("clanId") Long clanId);
}
