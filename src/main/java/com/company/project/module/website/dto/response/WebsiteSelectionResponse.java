package com.company.project.module.website.dto.response;

import java.util.List;

public record WebsiteSelectionResponse(boolean configured, long version, List<Long> treeIds,
        List<Long> eventIds, List<Long> albumIds, List<Long> guestEventIds, List<Long> guestAlbumIds,
        List<Long> guestTreeIds) {
}
