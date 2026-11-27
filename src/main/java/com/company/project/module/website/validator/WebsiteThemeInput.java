package com.company.project.module.website.validator;

import com.company.project.module.website.dto.request.CreateWebsiteThemeRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteThemeRequest;
import com.company.project.module.website.dto.request.ThemeConfiguration;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;

public final class WebsiteThemeInput {
    private static final Set<String> LAYOUTS = Set.of("DEFAULT", "HERITAGE", "GARDEN", "RONG_PHUONG", "RONG_MAY", "CO_TRANG");
    private static final Set<String> FONTS = Set.of("BE_VIETNAM_PRO", "SERIF");
    private static final Set<String> CONFIG_FIELDS = Set.of("layout", "font", "primaryColor", "backgroundColor",
            "textColor", "accentColor", "backgroundImageUrl");

    private WebsiteThemeInput() {
    }

    public static String code(String value) {
        if (value == null || !value.matches("[A-Z][A-Z0-9_]{0,63}")) {
            throw WebsiteException.invalid();
        }
        return value;
    }

    public static void layout(String value) {
        if (value == null || !LAYOUTS.contains(value)) {
            throw WebsiteException.invalid();
        }
    }

    public static void font(String value) {
        if (value == null || !FONTS.contains(value)) {
            throw WebsiteException.invalid();
        }
    }

    public static void color(String value) {
        if (value == null || !value.matches("#[0-9a-fA-F]{6}")) {
            throw WebsiteException.invalid();
        }
    }

    public static void imageUrl(String value) {
        if (value == null) {
            return;
        }
        if (value.length() > 2048 || value.isBlank() || value.chars().anyMatch(c -> c <= 32 || c == 127)) {
            throw WebsiteException.invalid();
        }
        try {
            URI uri = new URI(value);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null) {
                throw WebsiteException.invalid();
            }
        } catch (URISyntaxException ex) {
            throw WebsiteException.invalid();
        }
    }

    public static void requiredConfiguration(ThemeConfiguration configuration) {
        if (configuration == null) {
            throw WebsiteException.invalid();
        }
    }

    public static void page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw WebsiteException.invalid();
        }
    }

    public static CreateWebsiteThemeRequest create(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("code", "name", "description", "previewImageUrl", "active", "configuration"));
        return new CreateWebsiteThemeRequest(WebsiteInput.text(body, "code", 64), WebsiteInput.text(body, "name", 120),
                WebsiteInput.text(body, "description", 1000), optionalImage(body, "previewImageUrl"),
                !body.has("active") || bool(body, "active"), configuration(body.path("configuration")));
    }

    public static UpdateWebsiteThemeRequest update(String raw) {
        JsonNode body = WebsiteInput.parse(raw, Set.of("version", "name", "description", "previewImageUrl", "active", "configuration"));
        return new UpdateWebsiteThemeRequest(WebsiteInput.version(body),
                body.has("name") ? WebsiteInput.text(body, "name", 120) : null,
                body.has("description") ? WebsiteInput.text(body, "description", 1000) : null,
                body.has("previewImageUrl"), optionalImage(body, "previewImageUrl"),
                body.has("active") ? bool(body, "active") : null,
                body.has("configuration") ? configuration(body.get("configuration")) : null);
    }

    public static ThemeConfiguration configuration(JsonNode value) {
        if (value == null || !value.isObject()) {
            throw WebsiteException.invalid();
        }
        value.fieldNames().forEachRemaining(field -> {
            if (!CONFIG_FIELDS.contains(field)) {
                throw WebsiteException.invalid();
            }
        });
        return new ThemeConfiguration(WebsiteInput.text(value, "layout", 32), WebsiteInput.text(value, "font", 32),
                WebsiteInput.text(value, "primaryColor", 7), WebsiteInput.text(value, "backgroundColor", 7),
                WebsiteInput.text(value, "textColor", 7), WebsiteInput.text(value, "accentColor", 7),
                optionalImage(value, "backgroundImageUrl"));
    }

    private static String optionalImage(JsonNode body, String field) {
        if (!body.has(field) || body.get(field).isNull()) {
            return null;
        }
        return WebsiteInput.text(body, field, 2048);
    }

    private static boolean bool(JsonNode body, String field) {
        if (!body.path(field).isBoolean()) {
            throw WebsiteException.invalid();
        }
        return body.path(field).booleanValue();
    }
}
