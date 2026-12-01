package com.company.project.module.website.repository;

import com.company.project.module.website.entity.WebsitePostAsset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WebsitePostAssetRepository extends JpaRepository<WebsitePostAsset, Long> {
    boolean existsByPostIdAndAssetId(Long postId, Long assetId);

    List<WebsitePostAsset> findByPostId(Long postId);

    @Modifying
    @Query("delete from WebsitePostAsset wpa where wpa.post.id = :postId")
    void deleteByPostId(@Param("postId") Long postId);
}
