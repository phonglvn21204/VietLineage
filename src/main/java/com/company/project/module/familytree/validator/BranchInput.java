package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.validator.ClanHeritageInput;
import com.company.project.module.familytree.dto.request.BranchRequest;
import com.company.project.module.familytree.enums.BranchStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;

public final class BranchInput {
    private BranchInput() {}

    public static BranchRequest parse(JsonNode body, boolean patch) {
        ClanHeritageInput.object(body, patch
                ? Set.of("name", "description", "rootMemberId", "parentBranchId", "status", "expectedVersion")
                : Set.of("name", "description", "rootMemberId", "parentBranchId"));
        String name = ClanHeritageInput.text(body, "name", 255);
        if ((!patch || body.has("name")) && name == null) {
            throw new BadRequestException("Branch name is required");
        }
        BranchStatus status = BranchStatus.ACTIVE;
        if (body.has("status")) {
            JsonNode value = body.get("status");
            if (!value.isTextual()) {
                throw new BadRequestException("Invalid branch status");
            }
            try {
                status = BranchStatus.valueOf(value.textValue());
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("Invalid branch status");
            }
        }
        Set<String> fields = new HashSet<>();
        body.fieldNames().forEachRemaining(fields::add);
        return new BranchRequest(name, ClanHeritageInput.text(body, "description", 2000),
                ClanHeritageInput.reference(body, "rootMemberId"), ClanHeritageInput.reference(body, "parentBranchId"),
                status, patch ? ClanHeritageInput.version(body) : null, Set.copyOf(fields));
    }
}
