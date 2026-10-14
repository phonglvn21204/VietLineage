package com.company.project.module.website.repository;

import com.company.project.module.website.dto.response.PostManagementSummaryResponse;
import com.company.project.module.website.dto.response.PostSummaryResponse;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.PostStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface PostRepository extends JpaRepository<Post, Long> {
    String JOIN = " from Post p join p.website w join w.clan c join c.owner o ";
    String VISIBLE = ClanWebsiteRepository.READABLE
            + " and p.status=com.company.project.module.website.enums.PostStatus.PUBLISHED "
            + "and p.publishedAt is not null and p.publishedOwnerId=o.id "
            + "and p.publishedAudienceEpoch=w.audienceEpoch and p.publishedVersion=p.version";
    String MANAGED = " from Post p where p.website.id=:websiteId "
            + "and p.status<>com.company.project.module.website.enums.PostStatus.DELETED "
            + "and (:status is null or p.status=:status)";

    Optional<Post> findByIdAndWebsiteId(Long id, Long websiteId);

    @Query(value = "select id from posts where id=:id and website_id=:websiteId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("websiteId") Long websiteId);

    @Query(value = "select new com.company.project.module.website.dto.response.PostManagementSummaryResponse("
            + "p.id,p.slug,p.title,p.status,p.version,p.publishedAt)" + MANAGED + " order by p.id desc",
            countQuery = "select count(p.id)" + MANAGED)
    Page<PostManagementSummaryResponse> managed(@Param("websiteId") Long websiteId, @Param("status") PostStatus status, Pageable page);

    @Query(value = "select new com.company.project.module.website.dto.response.PostSummaryResponse("
            + "p.slug,p.title,p.excerpt,p.publishedAt)" + JOIN + "where " + VISIBLE + " order by p.publishedAt desc,p.id desc",
            countQuery = "select count(p.id)" + JOIN + "where " + VISIBLE)
    Page<PostSummaryResponse> readable(@Param("clanId") Long clanId, @Param("userId") Long userId, Pageable page);

    @Query("select p" + JOIN + "where " + VISIBLE + " and p.slug=:slug")
    Optional<Post> readableDetail(@Param("clanId") Long clanId, @Param("userId") Long userId, @Param("slug") String slug);
}
