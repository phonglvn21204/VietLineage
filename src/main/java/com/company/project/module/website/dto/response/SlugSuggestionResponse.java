package com.company.project.module.website.dto.response;

import java.util.List;

public record SlugSuggestionResponse(
        String baseSlug,
        boolean available,
        List<String> suggestions
) {
}
