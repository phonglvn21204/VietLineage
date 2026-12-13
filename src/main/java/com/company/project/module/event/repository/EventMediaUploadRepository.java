package com.company.project.module.event.repository;

import com.company.project.module.event.entity.EventMediaUpload;
import com.company.project.module.media.repository.MediaAssetRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface EventMediaUploadRepository extends JpaRepository<EventMediaUpload, Long> {
    @Query(value = "select id from event_media_uploads where id=:id and event_id=:eventId for update", nativeQuery = true)
    Optional<Long> lockId(@Param("id") Long id, @Param("eventId") Long eventId);

    default Optional<EventMediaUpload> locked(Long id, Long eventId) {
        return lockId(id, eventId).flatMap(this::findById);
    }

    Optional<EventMediaUpload> findByAssetIdAndEventId(Long assetId, Long eventId);

    @Query("select u from EventMediaUpload u where u.event.id=:eventId and u.status="
            + "com.company.project.module.event.enums.EventMediaUploadStatus.VERIFIED "
            + "and (u.sourceMemberId=:memberId or (u.sourceMemberId is null and :memberId is null)) "
            + "and exists (select e.id from Event e join e.mediaAssets a where e.id=:eventId and a.id=u.asset.id) "
            + "and exists (select a.id from MediaAsset a where a.id=u.asset.id and "
            + MediaAssetRepository.READABLE + ") order by u.asset.id")
    Page<EventMediaUpload> attached(@Param("eventId") Long eventId, @Param("memberId") Long memberId, @Param("owner") boolean owner, Pageable page);

    @Query(value = "select count(*) from event_media where event_id=:eventId and media_asset_id=:assetId", nativeQuery = true)
    long attachmentCount(@Param("eventId") Long eventId, @Param("assetId") Long assetId);
}
