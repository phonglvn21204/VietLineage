package com.company.project.module.media.dto.response;

import com.company.project.common.response.PageResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MediaAlbumDetailResponse {

    private Long id;
    private Long clanId;
    private Long branchId;
    private Long treeId;
    private String name;
    private String description;
    private String coverUrl;
    private String coverViewUrl;
    private long assetCount;
    private PageResponse<MediaAssetResponse> assets;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
