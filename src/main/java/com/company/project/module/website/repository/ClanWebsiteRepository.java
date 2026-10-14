package com.company.project.module.website.repository;

import com.company.project.module.website.entity.ClanWebsite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Optional;

@Repository
public interface ClanWebsiteRepository extends JpaRepository<ClanWebsite, Long> {
    String READABLE = "c.id=:clanId "
            + "and o.status=com.company.project.module.user.enums.UserStatus.ACTIVE "
            + "and w.isPublished=true and w.visibility=com.company.project.module.website.enums.WebsiteVisibility.PRIVATE "
            + "and w.publishedOwnerId=o.id and w.publishedAt is not null and w.publishedAudienceEpoch=w.audienceEpoch "
            + "and w.theme='DEFAULT' and w.slug is not null and w.title is not null and w.description is not null "
            + "and exists(select u.id from User u where u.id=:userId "
            + "and u.status=com.company.project.module.user.enums.UserStatus.ACTIVE) "
            + "and (o.id=:userId or exists(select m.id from ClanMembership m where m.clan.id=c.id "
            + "and m.user.id=:userId and m.status=com.company.project.module.clan.enums.MembershipStatus.ACTIVE))";
    Optional<ClanWebsite> findByClanId(Long clanId);

    @Query(value = "select id from clan_websites where clan_id=:clanId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("clanId") Long clanId);

    @Query("select w from ClanWebsite w join w.clan c join c.owner o where " + READABLE)
    Optional<ClanWebsite> readable(@Param("clanId") Long clanId, @Param("userId") Long userId);
}
