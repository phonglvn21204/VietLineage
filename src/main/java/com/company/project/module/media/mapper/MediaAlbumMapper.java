package com.company.project.module.media.mapper;

import com.company.project.module.media.dto.request.CreateMediaAlbumRequest;
import com.company.project.module.media.dto.response.MediaAlbumResponse;
import com.company.project.module.media.entity.MediaAlbum;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface MediaAlbumMapper {

    @Mapping(target = "branchId", source = "album.branch.id")
    @Mapping(target = "treeId", source = "album.branch.tree.id")
    @Mapping(target = "clanId", source = "album.clan.id")
    @Mapping(target = "assetCount", source = "assetCount")
    @Mapping(target = "id", source = "album.id")
    @Mapping(target = "name", source = "album.name")
    @Mapping(target = "description", source = "album.description")
    @Mapping(target = "coverUrl", source = "album.coverUrl")
    @Mapping(target = "coverViewUrl", ignore = true)
    @Mapping(target = "createdAt", source = "album.createdAt")
    @Mapping(target = "updatedAt", source = "album.updatedAt")
    MediaAlbumResponse toResponse(MediaAlbum album, long assetCount);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "clan", ignore = true)
    @Mapping(target = "branch", ignore = true)
    @Mapping(target = "assets", ignore = true)
    MediaAlbum toEntity(CreateMediaAlbumRequest request);
}
