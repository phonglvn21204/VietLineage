package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.validator.ClanHeritageInput;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.HashSet;
import java.util.Set;

public final class GenealogyImportInput {
    public static final Set<String> PROFILE_FIELDS =
            Set.of(
                    "fullName",
                    "gender",
                    "birthDate",
                    "deathDate",
                    "deathAnniversary",
                    "lifeStatus",
                    "unknownName",
                    "biography",
                    "hometown",
                    "names");

    private GenealogyImportInput() {}

    public static <T> T parse(JsonNode body, String action, ObjectMapper json, Class<T> type) {
        Set<String> fields =
                switch (action) {
                    case "create" ->
                            Set.of(
                                    "sourceTreeId",
                                    "sourceBranchId",
                                    "targetClanId",
                                    "fields",
                                    "evidenceIds",
                                    "excludedMemberIds");
                    case "disclosure" ->
                            Set.of(
                                    "expectedVersion",
                                    "side",
                                    "targetTreeId",
                                    "fields",
                                    "memberIds",
                                    "evidenceIds",
                                    "excludedMemberIds");
                    case "draft" -> Set.of("expectedVersion", "decisions", "rootSourceMemberId", "branchName", "visibility");
                    case "plan" ->
                            Set.of(
                                    "expectedVersion",
                                    "members",
                                    "distinctPairs",
                                    "connection",
                                    "branch",
                                    "visibility",
                                    "dependencies");
                    case "confirm" -> Set.of("expectedVersion", "previewHash", "side");
                    case "execute" -> Set.of("expectedVersion", "previewHash");
                    case "cancel" -> Set.of("expectedVersion", "reason");
                    default -> Set.of("expectedVersion");
                };
        ClanHeritageInput.object(body, fields);
        if (!action.equals("create")) {
            ClanHeritageInput.version(body);
        }
        validate(body, 0);
        T result =
                PatchRequestParser.parse(
                        json, body, true, type, "Invalid genealogy import payload");
        if (result instanceof GenealogyImportCommands.Create c
                && (c.sourceTreeId() == null || c.targetClanId() == null)) {
            throw invalid();
        }
        if (result instanceof GenealogyImportCommands.Draft d) {
            if (d.branchName() != null && (d.branchName().isBlank() || d.branchName().trim().length() > 120)
                    || d.visibility() != null && !Set.of("MEMBERS_ONLY", "RESTRICTED").contains(d.visibility())) {
                throw invalid();
            }
            if (d.decisions() != null && d.decisions().stream().anyMatch(choice -> choice.sourceId() == null)) {
                throw invalid();
            }
        }
        return result;
    }

    private static void validate(JsonNode node, int depth) {
        if (depth > 12
                || node.isTextual() && node.textValue().length() > 5000
                || node.isArray() && node.size() > 10000) {
            throw invalid();
        }
        if (node.isObject()) {
            node.fields()
                    .forEachRemaining(
                            entry -> {
                                String key = entry.getKey();
                                JsonNode value = entry.getValue();
                                if (key.equals("fields") && value.isObject()) {
                                    value.elements()
                                            .forEachRemaining(
                                                    choice -> {
                                                        if (choice.isNull()) {
                                                            throw invalid();
                                                        }
                                                    });
                                }
                                if ((key.endsWith("Id")
                                                || key.equals("sourceId")
                                                || key.equals("targetId"))
                                        && !value.isNull()
                                        && (!value.isIntegralNumber()
                                                || !value.canConvertToLong()
                                                || value.longValue() <= 0)) {
                                    throw invalid();
                                }
                                if (key.endsWith("Ids") && !value.isNull()) {
                                    if (!value.isArray()) {
                                        throw invalid();
                                    }
                                    Set<Long> ids = new HashSet<>();
                                    for (JsonNode id : value) {
                                        if (!id.isIntegralNumber()
                                                || !id.canConvertToLong()
                                                || id.longValue() <= 0
                                                || !ids.add(id.longValue())) {
                                            throw invalid();
                                        }
                                    }
                                }
                                validate(value, depth + 1);
                            });
        } else if (node.isArray()) {
            node.forEach(
                    value -> {
                        if (value.isNull()) {
                            throw invalid();
                        }
                        validate(value, depth + 1);
                    });
        }
    }

    public static BadRequestException invalid() {
        return new BadRequestException("Invalid genealogy import payload");
    }
}
