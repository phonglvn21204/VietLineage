package com.company.project.module.website.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.website.dto.request.CreateWebsiteThemeRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteThemeRequest;
import com.company.project.module.website.dto.response.WebsiteThemeResponse;
import com.company.project.module.website.entity.WebsiteTheme;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.mapper.WebsiteThemeMapper;
import com.company.project.module.website.repository.WebsiteThemeRepository;
import com.company.project.module.website.service.WebsiteThemeService;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.website.validator.WebsiteThemeInput;
import jakarta.persistence.EntityManager;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
class WebsiteThemeServiceImpl implements WebsiteThemeService {
    private final PlatformAdminAccess admin;
    private final WebsiteAuthorization authority;
    private final WebsiteThemeRepository themes;
    private final WebsiteThemeMapper mapper;
    private final AuditLogService audit;
    private final EntityManager em;

    @Override
    @Transactional(readOnly = true)
    public PageResponse<WebsiteThemeResponse> available(Long userId, int page, int size) {
        authority.caller(userId);
        WebsiteThemeInput.page(page, size);
        return PageResponse.from(themes.findByActiveTrue(PageRequest.of(page, size, Sort.by("id"))).map(mapper::response));
    }

    @Override
    public PageResponse<WebsiteThemeResponse> list(int page, int size) {
        admin.require();
        WebsiteThemeInput.page(page, size);
        return PageResponse.from(themes.findAll(PageRequest.of(page, size, Sort.by("id"))).map(mapper::response));
    }

    @Override
    public WebsiteThemeResponse detail(Long id) {
        admin.require();
        return mapper.response(themes.findById(id).orElseThrow(WebsiteAuthorization::notFound));
    }

    @Override
    public WebsiteThemeResponse create(CreateWebsiteThemeRequest request) {
        Long actor = admin.require().getId();
        if (themes.existsByCode(request.code())) {
            throw WebsiteException.themeDuplicate();
        }
        if ("DEFAULT".equals(request.code()) && !request.active()) {
            throw WebsiteException.state();
        }
        WebsiteTheme theme = new WebsiteTheme();
        theme.setCode(request.code());
        theme.setName(request.name());
        theme.setDescription(request.description());
        theme.setPreviewImageUrl(request.previewImageUrl());
        theme.setActive(request.active());
        theme.setConfiguration(mapper.serialize(request.configuration()));
        themes.saveAndFlush(theme);
        record(actor, theme, "WEBSITE_THEME_CREATE");
        return mapper.response(theme);
    }

    @Override
    public WebsiteThemeResponse update(Long id, UpdateWebsiteThemeRequest request) {
        Long actor = admin.require().getId();
        themes.lockId(id).orElseThrow(WebsiteAuthorization::notFound);
        WebsiteTheme theme = themes.findById(id).orElseThrow(WebsiteAuthorization::notFound);
        em.refresh(theme);
        if (theme.getVersion() != request.version()) {
            throw WebsiteException.version();
        }
        if ("DEFAULT".equals(theme.getCode()) && Boolean.FALSE.equals(request.active())) {
            throw WebsiteException.state();
        }
        if (request.name() != null) {
            theme.setName(request.name());
        }
        if (request.description() != null) {
            theme.setDescription(request.description());
        }
        if (request.previewImageProvided()) {
            theme.setPreviewImageUrl(request.previewImageUrl());
        }
        if (request.active() != null) {
            theme.setActive(request.active());
        }
        if (request.configuration() != null) {
            theme.setConfiguration(mapper.serialize(request.configuration()));
        }
        themes.flush();
        record(actor, theme, "WEBSITE_THEME_UPDATE");
        return mapper.response(theme);
    }

    private void record(Long actor, WebsiteTheme theme, String action) {
        audit.append(new AuditEntry(actor, action, "WEBSITE_THEME", theme.getId(), Map.of("version", theme.getVersion())));
    }
}
