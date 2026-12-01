package com.company.project.module.website.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.support.EventValidation;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.dto.response.GuestWebsiteResources;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.service.WebsiteSharingService;
import com.company.project.module.website.service.WebsiteGuestResourcesService;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class GuestWebsiteResourcesService implements WebsiteGuestResourcesService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final WebsiteSharingService sharing;
    private final ClanWebsiteRepository websites;
    private final MediaAlbumRepository albums;
    private final MediaAssetRepository assets;
    private final StorageService storage;
    private final EntityManager em;

    @Override
    public List<GuestWebsiteResources.Event> events(String slug, String token) {
        ClanWebsite website = readable(slug, token);
        List<GuestWebsiteResources.Event> result = new ArrayList<>();
        for (Long id : selected(website, "guestEventIds")) {
            em.createQuery("select e from Event e where e.id=:id and e.clan.id=:clanId and e.status=:status",
                    com.company.project.module.event.entity.Event.class)
                    .setParameter("id", id).setParameter("clanId", website.getClan().getId())
                    .setParameter("status", EventStatus.PUBLISHED).getResultStream().findFirst()
                    .ifPresent(e -> result.add(new GuestWebsiteResources.Event(e.getId(), e.getName(), e.getDescription(),
                            e.getType().name(), e.getStartTime(), e.getEndTime(), EventValidation.TIME_ZONE)));
        }
        return result;
    }

    @Override
    public List<GuestWebsiteResources.Album> albums(String slug, String token) {
        ClanWebsite website = readable(slug, token);
        List<GuestWebsiteResources.Album> result = new ArrayList<>();
        for (Long id : selected(website, "guestAlbumIds")) {
            albums.findByIdAndClanId(id, website.getClan().getId())
                    .ifPresent(a -> result.add(new GuestWebsiteResources.Album(a.getId(), a.getName(), a.getDescription())));
        }
        return result;
    }

    @Override
    public GuestWebsiteResources.AlbumDetail album(String slug, String token, Long albumId, int page) {
        if (page < 0 || page > 10000) throw WebsiteAuthorization.notFound();
        ClanWebsite website = readable(slug, token);
        if (!selected(website, "guestAlbumIds").contains(albumId)) throw WebsiteAuthorization.notFound();
        var album = albums.findByIdAndClanId(albumId, website.getClan().getId())
                .orElseThrow(WebsiteAuthorization::notFound);
        var images = assets.findByAlbumIdAndMediaType(albumId, MediaType.IMAGE, PageRequest.of(page, 24))
                .map(this::image);
        return new GuestWebsiteResources.AlbumDetail(album.getId(), album.getName(), album.getDescription(),
                PageResponse.from(images));
    }

    private GuestWebsiteResources.Image image(MediaAsset asset) {
        var signed = storage.mediaAssetDownload(asset.getFileUrl(), asset.getUploader() == null ? null : asset.getUploader().getId());
        return new GuestWebsiteResources.Image(asset.getId(), asset.getCaption(), signed == null ? null : signed.url());
    }

    private ClanWebsite readable(String slug, String token) {
        sharing.site(slug, token);
        return websites.findBySlug(slug).orElseThrow(WebsiteAuthorization::notFound);
    }

    private List<Long> selected(ClanWebsite website, String field) {
        if (website.getSelectionJson() == null) return List.of();
        try {
            JsonNode node = JSON.readTree(website.getSelectionJson()).path(field);
            if (!node.isArray()) return List.of();
            List<Long> ids = new ArrayList<>();
            node.forEach(value -> { if (value.isIntegralNumber() && value.longValue() > 0) ids.add(value.longValue()); });
            return ids;
        } catch (Exception ex) {
            throw WebsiteAuthorization.notFound();
        }
    }
}
