package com.company.project.module.clan.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.dto.request.ClanHeritagePatch;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.validator.PatchRequestParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ClanHeritageInput {
    private ClanHeritageInput() {}

    public static ClanHeritagePatch patch(JsonNode body, ObjectMapper json) {
        object(body, Set.of("expectedVersion", "originHistory", "ancestralHomeland", "founderMemberId",
                "founderNote", "ancestralAnniversary", "sourceNote", "templeLocationIds", "tombLocationIds"));
        GenealogyDate date = null;
        if (body.hasNonNull("ancestralAnniversary")) {
            date = PatchRequestParser.parse(json, body.get("ancestralAnniversary"), true,
                    GenealogyDate.class, "Invalid ancestral anniversary");
            date.validate();
        }
        Set<String> fields = new HashSet<>();
        body.fieldNames().forEachRemaining(fields::add);
        return new ClanHeritagePatch(version(body), text(body, "originHistory", 20000),
                text(body, "ancestralHomeland", 500), reference(body, "founderMemberId"),
                text(body, "founderNote", 2000), date, text(body, "sourceNote", 2000),
                ids(body, "templeLocationIds"), ids(body, "tombLocationIds"), Set.copyOf(fields));
    }

    public static void object(JsonNode body, Set<String> allowed) {
        if (body == null || !body.isObject()) {
            throw invalid();
        }
        body.fieldNames().forEachRemaining(field -> {
            if (!allowed.contains(field)) {
                throw invalid();
            }
        });
    }

    public static long version(JsonNode body) {
        JsonNode value = body.get("expectedVersion");
        if (value == null || !value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw invalid();
        }
        return value.longValue();
    }

    public static Long reference(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() <= 0) {
            throw invalid();
        }
        return value.longValue();
    }

    public static String text(JsonNode body, String field, int max) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual() || value.textValue().length() > max) {
            throw invalid();
        }
        String text = value.textValue().strip();
        return text.isEmpty() ? null : text;
    }

    private static List<Long> ids(JsonNode body, String field) {
        JsonNode array = body.get(field);
        if (array == null || array.isNull()) {
            return List.of();
        }
        if (!array.isArray() || array.size() > 50) {
            throw invalid();
        }
        List<Long> result = new ArrayList<>();
        for (JsonNode id : array) {
            if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() <= 0
                    || result.contains(id.longValue())) {
                throw invalid();
            }
            result.add(id.longValue());
        }
        return List.copyOf(result);
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Invalid heritage or branch request");
    }
}
