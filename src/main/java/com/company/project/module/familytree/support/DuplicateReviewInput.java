package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.DuplicateReviewRequest;
import com.company.project.module.familytree.enums.DuplicateReviewAction;
import com.company.project.module.familytree.model.DuplicateDetectionSnapshot;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class DuplicateReviewInput {
    private static final Set<String> FIELDS = Set.of("memberAId", "memberBId", "action", "expectedTreeVersion",
            "expectedAVersion", "expectedBVersion", "expectedReviewVersion", "detectionMethod", "snapshotKey");
    private final ObjectMapper mapper;

    public DuplicateReviewRequest read(String raw) {
        if (raw == null || raw.length() > 4096) {
            throw invalid();
        }
        try {
            JsonNode body = mapper.readerFor(JsonNode.class).with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(raw);
            if (!body.isObject() || body.size() != FIELDS.size()) {
                throw invalid();
            }
            body.fieldNames().forEachRemaining(key -> {
                if (!FIELDS.contains(key)) {
                    throw invalid();
                }
            });
            long a = number(body, "memberAId", 1), b = number(body, "memberBId", 1);
            if (a == b) {
                throw invalid();
            }
            var action = DuplicateReviewAction.valueOf(text(body, "action"));
            String method = text(body, "detectionMethod"), key = text(body, "snapshotKey");
            if (!DuplicateDetectionSnapshot.METHOD.equals(method) || !key.matches("[0-9a-f]{64}")) {
                throw invalid();
            }
            return new DuplicateReviewRequest(a, b, action, number(body, "expectedTreeVersion", 0),
                    number(body, "expectedAVersion", 0), number(body, "expectedBVersion", 0),
                    number(body, "expectedReviewVersion", -1), method, key);
        } catch (IOException | IllegalArgumentException ex) {
            throw invalid();
        }
    }

    private static long number(JsonNode body, String field, long minimum) {
        JsonNode n = body.get(field);
        if (n == null || !n.isIntegralNumber() || !n.canConvertToLong() || n.longValue() < minimum) {
            throw invalid();
        }
        return n.longValue();
    }

    private static String text(JsonNode body, String field) {
        JsonNode n = body.get(field);
        if (n == null || !n.isTextual()) {
            throw invalid();
        }
        return n.textValue();
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Invalid duplicate review request");
    }
}

