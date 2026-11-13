package com.company.project.module.media.dto.response;

import com.company.project.module.media.enums.MediaType;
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
public class MediaAssetResponse {

    private Long id;
    private Long albumId;
    private String albumName;
    private Long uploaderId;
    private String uploaderName;
    private String fileUrl;
    private String viewUrl;
    private String thumbnailUrl;
    private MediaType mediaType;
    private String mimeType;
    private Long fileSize;
    private String caption;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
