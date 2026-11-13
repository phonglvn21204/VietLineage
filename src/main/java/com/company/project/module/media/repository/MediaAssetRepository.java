package com.company.project.module.media.repository;

import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> {

    Page<MediaAsset> findByAlbumId(Long albumId, Pageable pageable);

    Page<MediaAsset> findByAlbumIdAndMediaType(Long albumId, MediaType mediaType, Pageable pageable);

    Page<MediaAsset> findByAlbumClanId(Long clanId, Pageable pageable);

    Page<MediaAsset> findByAlbumClanIdAndMediaType(Long clanId, MediaType mediaType, Pageable pageable);

    Optional<MediaAsset> findByIdAndAlbumClanId(Long id, Long clanId);

    Optional<MediaAsset> findFirstByAlbumIdAndFileUrl(Long albumId, String fileUrl);

    long countByAlbumId(Long albumId);

    @Query("SELECT a FROM MediaAsset a JOIN a.familyMembers m WHERE m.id = :memberId")
    Page<MediaAsset> findByFamilyMemberId(@Param("memberId") Long memberId, Pageable pageable);
}
