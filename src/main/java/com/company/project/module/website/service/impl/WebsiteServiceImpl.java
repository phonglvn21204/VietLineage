package com.company.project.module.website.service.impl;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.request.CreateWebsiteRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.request.WebsiteSelectionRequest;
import com.company.project.module.website.dto.response.SlugSuggestionResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteSelectionResponse;
import com.company.project.module.website.support.WebsiteSlugGenerator;
import java.util.ArrayList;
import java.util.List;
import com.company.project.module.website.dto.response.WebsiteManagementResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.mapper.WebsiteMapper;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.WebsiteThemeRepository;
import com.company.project.module.website.entity.WebsiteTheme;
import com.company.project.module.website.service.WebsiteService;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.website.support.WebsiteInput;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.PostStatus;
import jakarta.persistence.EntityManager;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class WebsiteServiceImpl implements WebsiteService {
    private static final ObjectMapper SELECTION_JSON = new ObjectMapper();
    private final ClanWebsiteRepository websites;
    private final WebsiteAuthorization authority;
    private final WebsiteMapper mapper;
    private final AuditLogRepository audit;
    private final EntityManager em;
    private final WebsiteSharingPolicy sharingPolicy;
    private final PostRepository posts;
    private final WebsiteThemeRepository themes;

    @Override
    @Transactional
    public WebsiteManagementResponse create(Long userId, Long clanId, CreateWebsiteRequest request) {
        Clan clan = authority.owner(userId, clanId, true);
        if (websites.lockId(clanId).isPresent()) {
            throw WebsiteException.duplicate(true);
        }
        requireSelectableTheme(request.theme());
        ClanWebsite website = websites.saveAndFlush(ClanWebsite.builder().clan(clan).slug(request.slug())
                .title(request.title()).description(request.description()).theme(request.theme()).isPublished(false).build());
        record(userId, website, "WEBSITE_CREATE");
        return mapper.management(website);
    }

    @Override
    public WebsiteManagementResponse detail(Long userId, Long clanId) {
        authority.contentManager(userId, clanId, false);
        return mapper.management(websites.findByClanId(clanId).orElseThrow(WebsiteAuthorization::notFound));
    }

    @Override
    @Transactional
    public WebsiteManagementResponse update(Long userId, Long clanId, UpdateWebsiteRequest request) {
        ClanWebsite website = locked(userId, clanId, request.version());
        if (Boolean.TRUE.equals(website.getIsPublished())
                && (request.theme() == null || request.title() != null || request.description() != null || request.visibility() != null)) {
            throw WebsiteException.state();
        }
        String title = request.title() == null ? website.getTitle() : request.title();
        String description = request.description() == null ? website.getDescription() : request.description();
        String theme = request.theme() == null ? website.getTheme() : request.theme();
        if (!Objects.equals(theme, website.getTheme())) {
            requireSelectableTheme(theme);
        }
        WebsiteVisibility visibility = request.visibility() == null ? website.getVisibility() : request.visibility();
        if (Objects.equals(title, website.getTitle()) && Objects.equals(description, website.getDescription())
                && Objects.equals(theme, website.getTheme()) && visibility == website.getVisibility()) {
            throw WebsiteException.invalid();
        }
        if (visibility != website.getVisibility()) {
            if (visibility != WebsiteVisibility.PRIVATE) {
                sharingPolicy.requireApproved();
                sharingPolicy.requireAudience(website, visibility, title, description);
            }
            for (Long id : posts.lockPublished(website.getId())) {
                Post post = posts.findById(id).orElseThrow(WebsiteAuthorization::notFound);
                em.refresh(post);
                post.setStatus(PostStatus.HIDDEN);
            }
            website.setAudienceEpoch(Math.addExact(website.getAudienceEpoch(), 1));
            website.setAccessEpoch(Math.addExact(website.getAccessEpoch(), 1));
            website.setVisibility(visibility);
        }
        website.setTitle(title);
        website.setDescription(description);
        website.setTheme(theme);
        return saved(userId, website, "WEBSITE_UPDATE");
    }

    @Override
    @Transactional
    public WebsiteManagementResponse publish(Long userId, Long clanId, WebsiteCommandRequest request) {
        if (!request.audienceDisclosureAcknowledged()) {
            throw WebsiteException.invalid();
        }
        ClanWebsite website = locked(userId, clanId, request.version());
        if (Boolean.TRUE.equals(website.getIsPublished())) {
            throw WebsiteException.state();
        }
        if (website.getVisibility() != WebsiteVisibility.PRIVATE) {
            sharingPolicy.requireApproved();
            sharingPolicy.requireWebsitePublication(website);
        }
        // Legacy records require explicit review; the old publication flag is not evidence of approval.
        WebsiteInput.slug(website.getSlug());
        WebsiteInput.text(website.getTitle(), 255);
        WebsiteInput.text(website.getDescription(), 5000);
        if (!themes.existsByCode(website.getTheme())) {
            throw WebsiteException.state();
        }
        website.setIsPublished(true);
        website.setPublishedOwnerId(userId);
        website.setPublishedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        website.setPublishedAudienceEpoch(website.getAudienceEpoch());
        return saved(userId, website, "WEBSITE_PUBLISH");
    }

    @Override
    @Transactional
    public WebsiteManagementResponse unpublish(Long userId, Long clanId, WebsiteCommandRequest request) {
        ClanWebsite website = locked(userId, clanId, request.version());
        if (!Boolean.TRUE.equals(website.getIsPublished())) {
            throw WebsiteException.state();
        }
        website.setIsPublished(false);
        website.setAccessEpoch(Math.addExact(website.getAccessEpoch(), 1));
        return saved(userId, website, "WEBSITE_UNPUBLISH");
    }

    @Override
    public WebsiteContentResponse content(Long userId, Long clanId) {
        authority.caller(userId);
        if (clanId == null || clanId <= 0) {
            throw WebsiteAuthorization.notFound();
        }
        return mapper.content(websites.readable(clanId, userId).orElseThrow(WebsiteAuthorization::notFound));
    }

    @Override
    public WebsiteSelectionResponse selection(Long userId, Long clanId) {
        authority.owner(userId, clanId, false);
        return selectionOf(websites.findByClanId(clanId).orElseThrow(WebsiteAuthorization::notFound));
    }

    @Override
    @Transactional
    public WebsiteSelectionResponse updateSelection(Long userId, Long clanId, WebsiteSelectionRequest request) {
        ClanWebsite website = locked(userId, clanId, request.version());
        List<Long> badTrees = request.treeIds().stream()
                .filter(id -> !belongsToClan(FamilyTree.class, id, clanId)).toList();
        List<Long> badAlbums = request.albumIds().stream()
                .filter(id -> !belongsToClan(MediaAlbum.class, id, clanId)).toList();
        List<Long> badEvents = request.eventIds().stream()
                .filter(id -> !publishedEvent(id, clanId)).toList();
        if (!badTrees.isEmpty() || !badAlbums.isEmpty() || !badEvents.isEmpty()
                || !request.treeIds().containsAll(request.guestTreeIds())
                || !request.eventIds().containsAll(request.guestEventIds())
                || !request.albumIds().containsAll(request.guestAlbumIds())) {
            log.warn("Rejected website selection clanId={} version={} badTrees={} badAlbums={} badEvents={}",
                    clanId, request.version(), badTrees, badAlbums, badEvents);
            throw WebsiteException.invalid();
        }
        try {
            website.setSelectionJson(SELECTION_JSON.writeValueAsString(request));
        } catch (JsonProcessingException ex) {
            throw WebsiteException.state();
        }
        saved(userId, website, "WEBSITE_SELECTION_UPDATE");
        return selectionOf(website);
    }

    @Override
    public WebsiteSelectionResponse contentSelection(Long userId, Long clanId) {
        authority.caller(userId);
        ClanWebsite website = websites.readable(clanId, userId).orElseThrow(WebsiteAuthorization::notFound);
        WebsiteSelectionResponse selection = selectionOf(website);
        return new WebsiteSelectionResponse(selection.configured(), selection.version(),
                selection.treeIds().stream().filter(id -> belongsToClan(FamilyTree.class, id, clanId)).toList(),
                selection.eventIds().stream().filter(id -> publishedEvent(id, clanId)).toList(),
                selection.albumIds().stream().filter(id -> belongsToClan(MediaAlbum.class, id, clanId)).toList(),
                selection.guestEventIds(), selection.guestAlbumIds(), selection.guestTreeIds());
    }

    private WebsiteSelectionResponse selectionOf(ClanWebsite website) {
        if (website.getSelectionJson() == null) {
            return new WebsiteSelectionResponse(false, website.getVersion(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }
        try {
            WebsiteSelectionRequest selected = SELECTION_JSON.readValue(website.getSelectionJson(), WebsiteSelectionRequest.class);
            return new WebsiteSelectionResponse(true, website.getVersion(), selected.treeIds(), selected.eventIds(), selected.albumIds(),
                    selected.guestEventIds() == null ? List.of() : selected.guestEventIds(),
                    selected.guestAlbumIds() == null ? List.of() : selected.guestAlbumIds(),
                    selected.guestTreeIds() == null ? List.of() : selected.guestTreeIds());
        } catch (JsonProcessingException ex) {
            throw WebsiteException.state();
        }
    }

    private boolean belongsToClan(Class<?> type, Long id, Long clanId) {
        if (FamilyTree.class.equals(type)) {
            Long count = em.createQuery(
                    "select count(t.id) from FamilyTree t where t.id=:id and t.clan.id=:clanId", Long.class)
                    .setParameter("id", id)
                    .setParameter("clanId", clanId)
                    .getSingleResult();
            return count != null && count > 0;
        }
        if (MediaAlbum.class.equals(type)) {
            Long count = em.createQuery(
                    "select count(a.id) from MediaAlbum a where a.id=:id and a.clan.id=:clanId", Long.class)
                    .setParameter("id", id)
                    .setParameter("clanId", clanId)
                    .getSingleResult();
            return count != null && count > 0;
        }
        return false;
    }

    private boolean publishedEvent(Long id, Long clanId) {
        Long count = em.createQuery(
                "select count(e.id) from Event e where e.id=:id and e.clan.id=:clanId and e.branch is null and e.status=:status", Long.class)
                .setParameter("id", id)
                .setParameter("clanId", clanId)
                .setParameter("status", EventStatus.PUBLISHED)
                .getSingleResult();
        return count != null && count > 0;
    }

    @Override
    public SlugSuggestionResponse suggestSlug(Long userId, Long clanId, String desiredSlug) {
        Clan clan = authority.owner(userId, clanId, false);
        String base;
        if (desiredSlug != null && !desiredSlug.trim().isEmpty()) {
            base = WebsiteSlugGenerator.slugify(desiredSlug);
        } else {
            base = WebsiteSlugGenerator.slugify(clan.getName());
        }

        boolean available = isValidAndAvailable(base);
        List<String> suggestions = new ArrayList<>();
        if (available) {
            suggestions.add(base);
        }

        if (clan.getCode() != null && !clan.getCode().trim().isEmpty()) {
            String codeSuffix = WebsiteSlugGenerator.slugify(clan.getCode());
            String candidateWithCode = candidateWithSuffix(base, codeSuffix);
            if (isValidAndAvailable(candidateWithCode) && !suggestions.contains(candidateWithCode)) {
                suggestions.add(candidateWithCode);
            }
        }

        int counter = 1;
        while (suggestions.size() < 4 && counter <= 50) {
            String candidate = candidateWithSuffix(base, String.valueOf(counter));
            if (isValidAndAvailable(candidate) && !suggestions.contains(candidate)) {
                suggestions.add(candidate);
            }
            counter++;
        }

        return new SlugSuggestionResponse(base, available, suggestions);
    }

    private boolean isValidAndAvailable(String candidate) {
        try {
            WebsiteInput.slug(candidate, 63);
            return !websites.existsBySlug(candidate);
        } catch (Exception ex) {
            return false;
        }
    }

    private String candidateWithSuffix(String base, String suffix) {
        int maxBaseLen = 63 - 1 - suffix.length();
        String truncatedBase = base.length() > maxBaseLen ? base.substring(0, maxBaseLen).replaceAll("-+$", "") : base;
        return truncatedBase + "-" + suffix;
    }

    private void requireSelectableTheme(String code) {
        // Website writes lock authority/website first, then theme; admin writes never lock websites.
        Long id = themes.lockCode(code).orElseThrow(WebsiteException::invalid);
        WebsiteTheme theme = themes.findById(id).orElseThrow(WebsiteException::invalid);
        em.refresh(theme);
        if (!theme.isActive()) {
            throw WebsiteException.state();
        }
    }

    private ClanWebsite locked(Long userId, Long clanId, long version) {
        authority.owner(userId, clanId, true);
        Long id = websites.lockId(clanId).orElseThrow(WebsiteAuthorization::notFound);
        ClanWebsite website = websites.findById(id).orElseThrow(WebsiteAuthorization::notFound);
        em.refresh(website);
        if (website.getVersion() != version) {
            throw WebsiteException.version();
        }
        return website;
    }

    private WebsiteManagementResponse saved(Long actor, ClanWebsite website, String action) {
        websites.flush();
        record(actor, website, action);
        return mapper.management(website);
    }

    private void record(Long actor, ClanWebsite website, String action) {
        audit.saveAndFlush(AuditLog.builder().actor(em.getReference(User.class, actor)).action(action)
                .entityType("CLAN_WEBSITE").entityId(website.getId())
                .details("{\"version\":" + website.getVersion() + "}").build());
    }
}
