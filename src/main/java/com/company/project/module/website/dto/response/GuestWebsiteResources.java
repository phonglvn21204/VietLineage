package com.company.project.module.website.dto.response;

import com.company.project.common.response.PageResponse;
import java.time.LocalDateTime;

public final class GuestWebsiteResources {
    private GuestWebsiteResources() {}

    public record Event(Long id, String name, String description, String type,
            LocalDateTime startTime, LocalDateTime endTime, String timeZone) {}

    public record Album(Long id, String name, String description) {}

    public record Image(Long id, String caption, String url) {}

    public record AlbumDetail(Long id, String name, String description, PageResponse<Image> images) {}
}
