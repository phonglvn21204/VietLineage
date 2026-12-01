package com.company.project.module.website.service;

import com.company.project.module.website.dto.response.GuestWebsiteResources;
import java.util.List;

public interface WebsiteGuestResourcesService {
    List<GuestWebsiteResources.Event> events(String slug, String token);
    List<GuestWebsiteResources.Album> albums(String slug, String token);
    GuestWebsiteResources.AlbumDetail album(String slug, String token, Long albumId, int page);
}
