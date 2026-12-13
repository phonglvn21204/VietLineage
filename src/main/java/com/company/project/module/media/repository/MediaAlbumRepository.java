package com.company.project.module.media.repository;

import com.company.project.module.media.entity.MediaAlbum;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MediaAlbumRepository extends JpaRepository<MediaAlbum, Long> {

    @Query("select a from MediaAlbum a where a.clan.id = :clanId "
            + "and (:branchId is null or a.branch.id = :branchId) "
            + "and (:unassigned = false or a.branch is null) "
            + "and lower(a.name) like lower(concat('%', :keyword, '%'))")
    Page<MediaAlbum> findFiltered(@Param("clanId") Long clanId, @Param("keyword") String keyword,
            @Param("branchId") Long branchId, @Param("unassigned") boolean unassigned, Pageable pageable);

    Page<MediaAlbum> findByClanId(Long clanId, Pageable pageable);

    Page<MediaAlbum> findByClanIdAndNameContainingIgnoreCase(Long clanId, String keyword, Pageable pageable);

    Optional<MediaAlbum> findByIdAndClanId(Long id, Long clanId);

    boolean existsByClanIdAndName(Long clanId, String name);

    boolean existsByClanIdAndNameAndIdNot(Long clanId, String name, Long id);

    @Query("SELECT COUNT(a) FROM MediaAsset a WHERE a.album.id = :albumId")
    long countAssetsByAlbumId(@Param("albumId") Long albumId);
}
