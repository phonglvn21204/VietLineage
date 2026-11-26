package com.company.project.module.website.service.impl;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.dto.request.CreateWebsiteRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.response.SlugSuggestionResponse;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class WebsiteServiceImpl implements WebsiteService {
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
        authority.owner(userId, clanId, false);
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
