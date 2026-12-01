package com.company.project.module.website.support;

import com.company.project.module.website.dto.request.PostBlockInput;
import com.company.project.module.website.enums.PostBlockType;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.exception.WebsiteException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.util.MultiValueMap;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class PostInput {
    public static final int MAX_JSON_LENGTH = 310000;
    public static final int MAX_BLOCKS = 30;
    public static final int MAX_MEDIA_BLOCKS = 15;
    public static final int MAX_BLOCK_TEXT_LENGTH = 10000;
    public static final int MAX_CAPTION_LENGTH = 255;

    private PostInput() {
    }

    public static String excerpt(String value) {
        if (value != null && value.trim().length() > 255) {
            throw WebsiteException.invalid();
        }
        return value == null ? null : value.trim();
    }

    public static String excerpt(JsonNode body) {
        JsonNode value = body.get("excerpt");
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            throw WebsiteException.invalid();
        }
        return excerpt(value.textValue());
    }

    public static Long coverAssetId(JsonNode body) {
        JsonNode value = body.get("coverAssetId");
        if (value == null || value.isNull()) {
            return null;
        }
        return positiveId(value);
    }

    public static List<PostBlockInput> blocks(JsonNode body) {
        JsonNode value = body.get("blocks");
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isArray() || value.isEmpty() || value.size() > MAX_BLOCKS) {
            throw WebsiteException.invalid();
        }
        List<PostBlockInput> blocks = new ArrayList<>(value.size());
        int mediaCount = 0;
        long totalTextLength = 0;
        for (JsonNode item : value) {
            if (item == null || !item.isObject()) {
                throw WebsiteException.invalid();
            }
            PostBlockType type = blockType(item.get("type"));
            if (type == PostBlockType.TEXT) {
                validateBlockFields(item, Set.of("type", "text"));
                String text = WebsiteInput.text(item, "text", MAX_BLOCK_TEXT_LENGTH);
                totalTextLength += text.length();
                if (totalTextLength > 50000) {
                    throw WebsiteException.invalid();
                }
                blocks.add(new PostBlockInput(PostBlockType.TEXT, text, null, null));
            } else {
                validateBlockFields(item, Set.of("type", "assetId", "caption"));
                mediaCount++;
                if (mediaCount > MAX_MEDIA_BLOCKS) {
                    throw WebsiteException.invalid();
                }
                Long assetId = positiveId(item.get("assetId"));
                String caption = caption(item.get("caption"));
                blocks.add(new PostBlockInput(type, null, assetId, caption));
            }
        }
        return List.copyOf(blocks);
    }

    public static String deriveContent(String title, String content, List<PostBlockInput> blocks) {
        if (content != null) {
            return WebsiteInput.text(content, 50000);
        }
        if (blocks == null || blocks.isEmpty()) {
            throw WebsiteException.invalid();
        }
        String joinedText = blocks.stream()
                .filter(b -> b.type() == PostBlockType.TEXT && b.text() != null)
                .map(PostBlockInput::text)
                .collect(Collectors.joining("\n\n"));
        if (!joinedText.isBlank()) {
            return WebsiteInput.text(joinedText, 50000);
        }
        String joinedCaptions = blocks.stream()
                .map(PostBlockInput::caption)
                .filter(c -> c != null && !c.isBlank())
                .collect(Collectors.joining("\n"));
        if (!joinedCaptions.isBlank()) {
            return WebsiteInput.text(joinedCaptions, 50000);
        }
        return WebsiteInput.text(title, 50000);
    }

    public static String fileName(String raw) {
        if (raw == null) {
            throw WebsiteException.invalid();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 255
                || trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            throw WebsiteException.invalid();
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isISOControl(trimmed.charAt(i))) {
                throw WebsiteException.invalid();
            }
        }
        return trimmed;
    }

    public static boolean inlineDisposition(String value) {
        if (value == null || "inline".equals(value)) {
            return true;
        }
        if ("attachment".equals(value)) {
            return false;
        }
        throw WebsiteException.invalid();
    }

    private static PostBlockType blockType(JsonNode node) {
        if (node == null || !node.isTextual()) {
            throw WebsiteException.invalid();
        }
        try {
            return PostBlockType.valueOf(node.textValue());
        } catch (IllegalArgumentException ex) {
            throw WebsiteException.invalid();
        }
    }

    private static void validateBlockFields(JsonNode item, Set<String> allowed) {
        Iterator<String> fields = item.fieldNames();
        while (fields.hasNext()) {
            if (!allowed.contains(fields.next())) {
                throw WebsiteException.invalid();
            }
        }
    }

    private static Long positiveId(JsonNode node) {
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() <= 0) {
            throw WebsiteException.invalid();
        }
        return node.longValue();
    }

    private static String caption(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw WebsiteException.invalid();
        }
        String trimmed = node.textValue().trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_CAPTION_LENGTH) {
            throw WebsiteException.invalid();
        }
        return trimmed;
    }

    public static void noBody(String body) {
        if (body != null) {
            throw WebsiteException.invalid();
        }
    }

    public static void query(MultiValueMap<String, String> query, Set<String> allowed) {
        if (query.entrySet().stream().anyMatch(e -> !allowed.contains(e.getKey()) || e.getValue().size() != 1)) {
            throw WebsiteException.invalid();
        }
    }

    public static long number(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            throw WebsiteException.invalid();
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            throw WebsiteException.invalid();
        }
    }

    public static int page(MultiValueMap<String, String> query, String key, int fallback) {
        long value = query.containsKey(key) ? number(query.getFirst(key)) : fallback;
        if (value > Integer.MAX_VALUE || "size".equals(key) && (value < 1 || value > 100)) {
            throw WebsiteException.invalid();
        }
        return (int) value;
    }

    public static PostStatus status(String value) {
        if (value == null) {
            return null;
        }
        try {
            PostStatus status = PostStatus.valueOf(value);
            if (status == PostStatus.DELETED) {
                throw WebsiteException.invalid();
            }
            return status;
        } catch (IllegalArgumentException ex) {
            throw WebsiteException.invalid();
        }
    }
}
