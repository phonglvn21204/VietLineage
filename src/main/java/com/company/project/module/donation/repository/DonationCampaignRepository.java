package com.company.project.module.donation.repository;

import com.company.project.module.donation.entity.DonationCampaign;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DonationCampaignRepository extends JpaRepository<DonationCampaign, Long>, DonationCampaignReadRepository {
    @Query(value = "select id from donation_campaigns where id = :id and clan_id = :clanId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("clanId") Long clanId);

    @Query("select c.event.id, a.id from DonationCampaign c left join c.fundAccountVersion v "
            + "left join v.fundAccount a where c.id = :id and c.clan.id = :clanId")
    List<Object[]> referenceIds(@Param("id") Long id, @Param("clanId") Long clanId);
}
