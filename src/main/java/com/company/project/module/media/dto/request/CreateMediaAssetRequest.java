package com.company.project.module.media.dto.request;

import com.company.project.module.media.enums.MediaType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateMediaAssetRequest {

    private Long albumId;

    @NotBlank(message = "File URL is required")
    @Size(max = 255, message = "File URL must not exceed 255 characters")
    private String fileUrl;

    @Size(max = 255, message = "Thumbnail URL must not exceed 255 characters")
    private String thumbnailUrl;

    @NotNull(message = "Media type is required")
    private MediaType mediaType;

    @NotBlank(message = "MIME type is required")
    @Size(max = 100, message = "MIME type must not exceed 100 characters")
    private String mimeType;

    @NotNull(message = "File size is required")
    @Positive(message = "File size must be positive")
    private Long fileSize;

    @Size(max = 255, message = "Caption must not exceed 255 characters")
    private String caption;
}
