package com.company.project.module.restoration.validator;

import com.company.project.module.restoration.dto.request.RestorationCreateRequest;
import com.company.project.module.restoration.dto.request.RestorationUploadRequest;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.exception.RestorationException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Set;

public final class RestorationInput {
    public static final int INPUT_BYTES = 10 * 1024 * 1024;
    public static final int OUTPUT_BYTES = 20 * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private RestorationInput() {
    }
    public static RestorationUploadRequest upload(String body) {
        JsonNode n = parse(body, Set.of("contentType", "fileSize"));
        String mime = n.path("contentType").asText("");
        if (!Set.of("image/jpeg", "image/png").contains(mime)) {
            throw RestorationException.invalid();
        }
        return new RestorationUploadRequest(mime, number(n, "fileSize", 1, INPUT_BYTES));
    }
    public static RestorationCreateRequest create(String body) {
        JsonNode n = parse(body, Set.of("uploadId", "uploadVersion", "mode"));
        try {
            return new RestorationCreateRequest(number(n, "uploadId", 1, Long.MAX_VALUE),
                    number(n, "uploadVersion", 0, Long.MAX_VALUE), RestorationMode.valueOf(n.path("mode").textValue()));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw RestorationException.invalid();
        }
    }
    public static long version(String body) {
        return number(parse(body, Set.of("expectedVersion")), "expectedVersion", 0, Long.MAX_VALUE);
    }
    public static long album(String body) {
        return number(parse(body, Set.of("albumId")), "albumId", 1, Long.MAX_VALUE);
    }
    public static void key(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{8,64}")) {
            throw RestorationException.invalid();
        }
    }
    public static void page(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > 100000) {
            throw RestorationException.invalid();
        }
    }
    private static long number(JsonNode n, String key, long min, long max) {
        JsonNode v = n.path(key);
        if (!v.isIntegralNumber() || !v.canConvertToLong() || v.longValue() < min || v.longValue() > max) {
            throw RestorationException.invalid();
        }
        return v.longValue();
    }
    private static JsonNode parse(String body, Set<String> fields) {
        if (body == null || body.length() > 2048) {
            throw RestorationException.invalid();
        }
        try (JsonParser parser = JSON.createParser(body)) {
            JsonNode n = JSON.readTree(parser);
            if (n == null || !n.isObject() || n.size() != fields.size() || parser.nextToken() != null) {
                throw RestorationException.invalid();
            }
            var names = n.fieldNames();
            while (names.hasNext()) {
                if (!fields.contains(names.next())) {
                    throw RestorationException.invalid();
                }
            }
            return n;
        } catch (IOException ex) {
            throw RestorationException.invalid();
        }
    }
}
