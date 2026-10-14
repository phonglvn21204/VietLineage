package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.Donation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;

public interface DonationRepository extends JpaRepository<Donation, Long> {
    @Query("select d from Donation d left join d.clan c left join c.owner o where d.id=:id and (d.donor.id=:caller or o.id=:caller)")
    Optional<Donation> visible(@Param("id") Long id, @Param("caller") Long caller);

    @Query(value = "select id from donations where id=:id and donor_id=:caller for update", nativeQuery = true)
    Optional<Long> lockDonor(@Param("id") Long id, @Param("caller") Long caller);

    @Query(value = "select id from donations where id=:id and clan_id in (select id from clans where owner_id=:caller) for update", nativeQuery = true)
    Optional<Long> lockOwner(@Param("id") Long id, @Param("caller") Long caller);

    @Query(value = "select id from donations where id=:id and (donor_id=:caller or clan_id in (select id from clans where owner_id=:caller)) for update", nativeQuery = true)
    Optional<Long> lockVisible(@Param("id") Long id, @Param("caller") Long caller);

    Page<Donation> findByDonorId(Long caller, Pageable page);
    Page<Donation> findByClanId(Long clan, Pageable page);

    @Query("select coalesce(sum(d.confirmedAmount),0),coalesce(sum(d.refundedAmount),0),coalesce(sum(d.reservedRefundAmount),0),coalesce(sum(d.allocatedAmount),0) from Donation d where d.campaign.id=:campaign and d.recordOrigin=com.company.project.module.donation.enums.DonationRecordOrigin.MVP_RECORDED")
    List<Object[]> totals(@Param("campaign") Long campaign);

    @Query("select coalesce(sum(e.amount),0) from DonationFinancialEntry e where e.kind='DISPOSITION' and e.targetCampaign.id=:campaign")
    BigDecimal allocationIn(@Param("campaign") Long campaign);
}
