package com.company.project.module.website.mapper;

import com.company.project.module.website.dto.request.ThemeConfiguration;
import com.company.project.module.website.dto.response.WebsiteThemeResponse;
import com.company.project.module.website.entity.WebsiteTheme;
import com.company.project.module.website.validator.WebsiteThemeInput;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class WebsiteThemeMapper {
    private final ObjectMapper json;

    public WebsiteThemeResponse response(WebsiteTheme theme) {
        return new WebsiteThemeResponse(theme.getId(), theme.getCode(), theme.getName(), theme.getDescription(),
                theme.getPreviewImageUrl(), theme.isActive(), theme.getVersion(), configuration(theme));
    }

    public ThemeConfiguration configuration(WebsiteTheme theme) {
        try {
            return WebsiteThemeInput.configuration(json.readTree(theme.getConfiguration()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored theme configuration is invalid");
        }
    }

    public String serialize(ThemeConfiguration configuration) {
        try {
            return json.writeValueAsString(configuration);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize theme configuration");
        }
    }
}
