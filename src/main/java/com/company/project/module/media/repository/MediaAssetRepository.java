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
    // The same predicate protects detail, signed links, cover, list and count queries.
    String READABLE = "not exists (select m.id from FamilyMember m join m.mediaAssets linked "
            + "where linked.id = a.id and (m.erasurePending = true or m.directIdentifiersRemoved = true "
            + "or m.mergedInto is not null or (:owner = false and (m.archived = true "
            + "or m.visibility <> com.company.project.module.familytree.enums.GenealogyVisibility.MEMBERS_ONLY))))";

    @Query("select a from MediaAsset a left join a.album album where "
            + "(album.clan.id = :clanId or (album is null and :memberId is not null)) "
            + "and (:albumId is null or album.id = :albumId) "
            + "and (:mediaType is null or a.mediaType = :mediaType) "
            + "and (:memberId is null or exists (select m.id from FamilyMember m join m.mediaAssets linked "
            + "where m.id = :memberId and m.familyTree.clan.id = :clanId and linked.id = a.id)) and " + READABLE)
    Page<MediaAsset> findReadable(@Param("clanId") Long clanId, @Param("albumId") Long albumId,
            @Param("mediaType") MediaType mediaType, @Param("memberId") Long memberId,
            @Param("owner") boolean owner, Pageable pageable);

    @Query("select count(a) > 0 from MediaAsset a where a.id = :id and " + READABLE)
    boolean isReadable(@Param("id") Long id, @Param("owner") boolean owner);

    @Query("select count(a) from MediaAsset a where a.album.id = :albumId and " + READABLE)
    long countReadable(@Param("albumId") Long albumId, @Param("owner") boolean owner);

    Page<MediaAsset> findByAlbumId(Long albumId, Pageable pageable);

    Page<MediaAsset> findByAlbumIdAndMediaType(Long albumId, MediaType mediaType, Pageable pageable);

    Page<MediaAsset> findByAlbumClanId(Long clanId, Pageable pageable);

    Page<MediaAsset> findByAlbumClanIdAndMediaType(Long clanId, MediaType mediaType, Pageable pageable);

    Optional<MediaAsset> findByIdAndAlbumClanId(Long id, Long clanId);

    Optional<MediaAsset> findFirstByAlbumIdAndFileUrl(Long albumId, String fileUrl);

    long countByAlbumId(Long albumId);

    @Query("select count(a) > 0 from MediaAsset a where a.id = :id and "
            + "(exists (select p.id from Post p where p.coverAsset = a) "
            + "or exists (select p.id from WebsitePostAsset p where p.asset = a))")
    boolean isUsedByWebsite(@Param("id") Long id);

    @Query("SELECT a FROM MediaAsset a JOIN a.familyMembers m WHERE m.id = :memberId")
    Page<MediaAsset> findByFamilyMemberId(@Param("memberId") Long memberId, Pageable pageable);
}
