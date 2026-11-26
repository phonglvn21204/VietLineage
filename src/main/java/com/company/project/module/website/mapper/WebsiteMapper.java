package com.company.project.module.website.mapper;

import com.company.project.module.website.dto.request.ThemeConfiguration;
import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteManagementResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.WebsiteThemeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WebsiteMapper {
    private final WebsiteThemeRepository themes;
    private final WebsiteThemeMapper themeMapper;

    public WebsiteManagementResponse management(ClanWebsite website) {
        return new WebsiteManagementResponse(website.getId(), website.getClan().getId(), website.getSlug(),
                website.getTitle(), website.getDescription(), website.getTheme(), website.getVisibility(),
                website.getIsPublished(), website.getVersion(), configuration(website.getTheme()));
    }

    public WebsiteContentResponse content(ClanWebsite website) {
        return new WebsiteContentResponse(website.getSlug(), website.getTitle(), website.getDescription(),
                website.getTheme(), configuration(website.getTheme()));
    }

    public WebsiteContentResponse withConfiguration(WebsiteContentResponse content) {
        return new WebsiteContentResponse(content.slug(), content.title(), content.description(), content.theme(),
                configuration(content.theme()));
    }

    private ThemeConfiguration configuration(String code) {
        // Unreviewed legacy metadata remains readable by its owner without inventing a theme.
        return code == null ? null : themes.findByCode(code).map(themeMapper::configuration).orElse(null);
    }
}
