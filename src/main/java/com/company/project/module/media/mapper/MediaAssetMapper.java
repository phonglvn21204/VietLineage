package com.company.project.module.media.mapper;

import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.dto.response.MediaAssetResponse;
import com.company.project.module.media.entity.MediaAsset;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface MediaAssetMapper {

    @Mapping(target = "albumId", source = "album.id")
    @Mapping(target = "albumName", source = "album.name")
    @Mapping(target = "uploaderId", source = "uploader.id")
    @Mapping(target = "uploaderName", source = "uploader.fullName")
    @Mapping(target = "viewUrl", ignore = true)
    MediaAssetResponse toResponse(MediaAsset asset);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "album", ignore = true)
    @Mapping(target = "uploader", ignore = true)
    @Mapping(target = "restorationRequests", ignore = true)
    @Mapping(target = "restorationResult", ignore = true)
    @Mapping(target = "familyMembers", ignore = true)
    @Mapping(target = "events", ignore = true)
    MediaAsset toEntity(CreateMediaAssetRequest request);
}
