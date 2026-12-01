package com.company.project.module.website.repository;

import com.company.project.module.website.entity.WebsiteMediaUpload;
import com.company.project.module.website.enums.WebsiteMediaUploadStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface WebsiteMediaUploadRepository extends JpaRepository<WebsiteMediaUpload, Long> {
    @Query(value = "select id from website_media_uploads where id=:id and website_id=:websiteId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("websiteId") Long websiteId);

    default Optional<WebsiteMediaUpload> locked(Long id, Long websiteId) {
        return lockId(id, websiteId).flatMap(this::findById);
    }

    Optional<WebsiteMediaUpload> findByIdAndWebsiteId(Long id, Long websiteId);

    Optional<WebsiteMediaUpload> findByAssetIdAndWebsiteIdAndStatus(Long assetId, Long websiteId, WebsiteMediaUploadStatus status);

    List<WebsiteMediaUpload> findByAssetIdInAndWebsiteIdAndStatus(
            Collection<Long> assetIds, Long websiteId, WebsiteMediaUploadStatus status);
}
