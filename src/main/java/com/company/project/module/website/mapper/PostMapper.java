package com.company.project.module.website.mapper;

import com.company.project.module.website.dto.response.PostContentResponse;
import com.company.project.module.website.dto.response.PostManagementResponse;
import com.company.project.module.website.entity.Post;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface PostMapper {
    @Mapping(target = "websiteId", source = "website.id")
    @Mapping(target = "authorId", source = "author.id")
    @Mapping(target = "coverAssetId", source = "coverAsset.id")
    @Mapping(target = "blocks", ignore = true)
    PostManagementResponse management(Post post);

    @Mapping(target = "coverAssetId", source = "coverAsset.id")
    @Mapping(target = "blocks", ignore = true)
    PostContentResponse content(Post post);
}
