package com.company.project.module.website.repository;

import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.time.Instant;

@Repository
public interface ClanWebsiteRepository extends JpaRepository<ClanWebsite, Long> {
    String PUBLICATION = "o.status=com.company.project.module.user.enums.UserStatus.ACTIVE "
            + "and w.isPublished=true "
            + "and w.publishedOwnerId=o.id and w.publishedAt is not null and w.publishedAudienceEpoch=w.audienceEpoch "
            + "and exists(select t.id from WebsiteTheme t where t.code=w.theme) and w.slug is not null and w.title is not null and w.description is not null ";
    String READABLE = "c.id=:clanId and " + PUBLICATION
            + "and exists(select u.id from User u where u.id=:userId "
            + "and u.status=com.company.project.module.user.enums.UserStatus.ACTIVE) "
            + "and (o.id=:userId or exists(select m.id from ClanMembership m where m.clan.id=c.id "
            + "and m.user.id=:userId and m.status=com.company.project.module.clan.enums.MembershipStatus.ACTIVE))";
    String GUEST = "w.slug=:websiteSlug and " + PUBLICATION
            + "and ((w.visibility=com.company.project.module.website.enums.WebsiteVisibility.PUBLIC and :publicDisabled=false) or "
            + "(w.visibility=com.company.project.module.website.enums.WebsiteVisibility.PROTECTED and exists("
            + "select g.id from WebsiteAccessGrant g, AccessCode ac where g.websiteId=w.id and g.accessCodeId=ac.id "
            + "and ac.website.id=w.id and g.tokenDigest=:digest and g.issuedAt<=:now and g.expiresAt>:now "
            + "and g.audienceEpoch=w.audienceEpoch and g.accessEpoch=w.accessEpoch "
            + "and ac.trustedIssuance=true and ac.isActive=true and ac.issuingOwnerId=o.id "
            + "and ac.issuedAudienceEpoch=w.audienceEpoch and ac.issuedAccessEpoch=w.accessEpoch "
            + "and ac.issuedAt<=:now and ac.validUntil>:now)))";
    Optional<ClanWebsite> findByClanId(Long clanId);
    Optional<ClanWebsite> findBySlug(String slug);

    boolean existsBySlug(String slug);

    @Query(value = "select id from clan_websites where clan_id=:clanId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("clanId") Long clanId);

    @Query("select w from ClanWebsite w join w.clan c join c.owner o where " + READABLE)
    Optional<ClanWebsite> readable(@Param("clanId") Long clanId, @Param("userId") Long userId);

    @Query("select new com.company.project.module.website.dto.response.WebsiteContentResponse(w.slug,w.title,w.description,w.theme) "
            + "from ClanWebsite w join w.clan c join c.owner o where " + GUEST)
    Optional<WebsiteContentResponse> guest(@Param("websiteSlug") String slug,
            @Param("digest") String digest, @Param("now") Instant now, @Param("publicDisabled") boolean publicDisabled);

    @Query("select w.clan.owner.id from ClanWebsite w where w.slug=:slug")
    Optional<Long> candidateOwner(@Param("slug") String slug);

    @Query("select w.clan.id from ClanWebsite w where w.slug=:slug")
    Optional<Long> candidateClan(@Param("slug") String slug);
}
