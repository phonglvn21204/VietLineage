package com.company.project.module.familytree.service.impl;

import com.company.project.module.familytree.dto.request.TreePresentationRequest;
import com.company.project.module.familytree.dto.response.TreePresentationResponse;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.TreePresentation;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.TreePresentationRepository;
import com.company.project.module.familytree.service.TreePresentationService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.validator.TreePresentationInput;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TreePresentationServiceImpl implements TreePresentationService {
    private final FamilyTreeAuthorization authorization;
    private final TreePresentationRepository repository;
    private final FamilyMemberRepository members;
    private final TreePresentationInput input;
    private final ObjectMapper json;

    @Override
    public TreePresentationResponse read(Long treeId, String view) {
        FamilyTree tree = authorization.readTree(treeId);
        String key = input.view(view);
        TreePresentation row = repository.findByTreeIdAndViewKey(treeId, key).orElse(null);
        JsonNode value = row == null ? (key.equals("appearance") ? defaults() : json.createObjectNode())
                : decode(row.getDocumentJson());
        if (!key.equals("appearance")) {
            value = permittedPositions(tree, value, false);
        }
        return new TreePresentationResponse(treeId, row == null ? 0 : row.getVersion(), value);
    }

    @Override
    @Transactional
    public TreePresentationResponse save(Long treeId, String view, TreePresentationRequest request) {
        String key = input.view(view);
        FamilyTree tree = authorization.lockTreeForWrite(treeId);
        input.validate(key, request.value());
        TreePresentation row = repository.findByTreeIdAndViewKey(treeId, key).orElse(null);
        long version = row == null ? 0 : row.getVersion();
        if (request.expectedVersion() == null || request.expectedVersion() != version) {
            throw new GenealogyException("VERSION_CONFLICT", "Presentation has changed", HttpStatus.CONFLICT);
        }
        if (!key.equals("appearance")) {
            permittedPositions(tree, request.value(), true);
        }
        if (row == null) {
            if (!key.equals("appearance") && repository.countByTreeIdAndViewKeyStartingWith(treeId, "layout:") >= 64) {
                throw new GenealogyException("PRESENTATION_LIMIT", "Too many saved views", HttpStatus.CONFLICT);
            }
            row = new TreePresentation();
            row.setTree(tree);
            row.setViewKey(key);
        }
        row.setDocumentJson(request.value().toString());
        row.setVersion(version + 1);
        repository.saveAndFlush(row);
        return new TreePresentationResponse(treeId, row.getVersion(), request.value());
    }

    private JsonNode permittedPositions(FamilyTree tree, JsonNode positions, boolean writing) {
        Set<Long> ids = new HashSet<>();
        positions.fieldNames().forEachRemaining(key -> ids.addAll(ids(key)));
        Set<Long> allowed = new HashSet<>();
        boolean owner = authorization.isOwner(tree.getClan());
        members.findAllById(ids).forEach(member -> {
            if (member.getFamilyTree().getId().equals(tree.getId()) && !member.isDirectIdentifiersRemoved()
                    && !member.isErasurePending() && member.getMergedInto() == null
                    && (owner || !member.isArchived() && member.getVisibility() == GenealogyVisibility.MEMBERS_ONLY)) {
                allowed.add(member.getId());
            }
        });
        ObjectNode result = json.createObjectNode();
        positions.fields().forEachRemaining(entry -> {
            if (allowed.containsAll(ids(entry.getKey()))) {
                result.set(entry.getKey(), entry.getValue());
            } else if (writing) {
                throw new GenealogyException("INVALID_PRESENTATION_REFERENCE", "Profile unavailable", HttpStatus.BAD_REQUEST);
            }
        });
        return result;
    }

    private Set<Long> ids(String key) {
        return new HashSet<>(Arrays.stream(key.substring(2).split(":")).map(Long::parseLong).toList());
    }

    private JsonNode defaults() {
        ObjectNode value = json.createObjectNode();
        value.put("backgroundColor", "#f5f0e6");
        value.put("pattern", "dots");
        value.put("font", "be-vietnam");
        value.put("fontSize", 14);
        value.put("imageOpacity", 0.15);
        value.putArray("decorations");
        return value;
    }

    private JsonNode decode(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Stored presentation is invalid", exception);
        }
    }
}
