package com.company.project.module.clan.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.dto.request.SuccessionCommand;
import com.company.project.module.clan.dto.request.SuccessionUploadCommand;
import com.company.project.module.storage.support.SuccessionProofPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public final class SuccessionInput {
    private SuccessionInput() {}

    public static SuccessionUploadCommand upload(JsonNode body) {
        ClanHeritageInput.object(body, Set.of("expectedVersion", "contentType", "sizeBytes"));
        String mime = ClanHeritageInput.text(body, "contentType", 100);
        SuccessionProofPolicy.extension(mime);
        Long size = ClanHeritageInput.reference(body, "sizeBytes");
        if (size == null) {
            throw invalid();
        }
        SuccessionProofPolicy.size(size);
        return new SuccessionUploadCommand(ClanHeritageInput.version(body), mime, size);
    }

    public static SuccessionCommand parse(JsonNode body, String action) {
        Set<String> fields = switch (action) {
            case "plan" -> Set.of("expectedVersion", "branchId", "primaryUserId", "backupUserId");
            case "plan-accept" -> Set.of("expectedVersion", "branchId", "choice", "accept");
            case "create" -> Set.of("branchId", "candidateUserId", "planId", "triggerType", "description");
            case "amend" -> Set.of("expectedVersion", "triggerType", "description");
            case "confirm" -> Set.of("expectedVersion", "decision", "evidenceVerified", "backupVerified", "reason");
            case "object", "resolve", "cancel" -> Set.of("expectedVersion", "reason");
            case "head" -> Set.of("expectedVersion", "candidateUserId");
            default -> Set.of("expectedVersion");
        };
        ClanHeritageInput.object(body, fields);
        long version = action.equals("create") ? 0 : ClanHeritageInput.version(body);
        String trigger = ClanHeritageInput.text(body, "triggerType", 32);
        String description = ClanHeritageInput.text(body, "description", 4000);
        String decision = ClanHeritageInput.text(body, "decision", 32);
        String choice = ClanHeritageInput.text(body, "choice", 16);
        String reason = ClanHeritageInput.text(body, "reason", 2000);
        if ((action.equals("create") || action.equals("amend"))
                && (trigger == null || !Set.of("DEATH", "INCAPACITY", "UNREACHABLE", "OTHER").contains(trigger)
                    || description == null)) {
            throw invalid();
        }
        if (action.equals("confirm") && (decision == null || !Set.of("CONFIRM", "REJECT").contains(decision))
                || Set.of("object", "resolve", "cancel").contains(action) && reason == null
                || action.equals("plan-accept") && (choice == null || !Set.of("PRIMARY", "BACKUP").contains(choice))) {
            throw invalid();
        }
        Long primary = ClanHeritageInput.reference(body, "primaryUserId");
        Long candidate = ClanHeritageInput.reference(body, "candidateUserId");
        if (action.equals("plan") && primary == null || Set.of("create", "head").contains(action) && candidate == null) {
            throw invalid();
        }
        return new SuccessionCommand(version, ClanHeritageInput.reference(body, "branchId"), primary,
                ClanHeritageInput.reference(body, "backupUserId"), candidate, ClanHeritageInput.reference(body, "planId"),
                choice, bool(body, "accept", action.equals("plan-accept")), trigger, description, decision,
                bool(body, "evidenceVerified", false), bool(body, "backupVerified", false), reason);
    }

    private static boolean bool(JsonNode body, String field, boolean required) {
        JsonNode value = body.get(field);
        if (value == null && !required) {
            return false;
        }
        if (value == null || !value.isBoolean()) {
            throw invalid();
        }
        return value.booleanValue();
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Invalid succession request");
    }
}
