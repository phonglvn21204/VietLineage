package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.MemberNameRequest;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.validator.GenealogyImportInput;
import com.company.project.module.familytree.validator.MemberProfileValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.StreamSupport;

@Component
@RequiredArgsConstructor
public class GenealogyImportProfiles {
    private final MemberNameRepository names;
    private final MemberProfileValidator validator;
    private final ObjectMapper json;

    public ObjectNode profile(FamilyMember m) {
        CreateFamilyMemberRequest p = new CreateFamilyMemberRequest();
        p.setFamilyTreeId(m.getFamilyTree().getId());
        p.setFullName(m.getFullName());
        p.setGender(m.getGender());
        p.setLifeStatus(m.getLifeStatus());
        p.setBirthDate(
                m.getBirthDate() == null
                        ? GenealogyDate.exact(m.getDateOfBirth())
                        : m.getBirthDate());
        p.setDeathDate(
                m.getDeathDate() == null
                        ? GenealogyDate.exact(m.getDateOfDeath())
                        : m.getDeathDate());
        p.setDeathAnniversary(m.getDeathAnniversary());
        p.setUnknownName(m.isUnknownName());
        p.setBiography(m.getBiography());
        p.setHometown(m.getHometown());
        p.setVisibility(m.getVisibility());
        p.setAvatarUrl(m.getAvatarUrl());
        p.setGenerationLevel(m.getGenerationLevel());
        p.setNames(
                names.findByMemberId(m.getId()).stream()
                        .map(
                                n -> {
                                    MemberNameRequest a = new MemberNameRequest();
                                    a.setValue(n.getValue());
                                    a.setNameType(n.getNameType());
                                    a.setSourceNote(n.getSourceNote());
                                    a.setVisibility(n.getVisibility());
                                    return a;
                                })
                        .toList());
        return json.valueToTree(p);
    }

    public ObjectNode disclosed(FamilyMember m, Set<String> fields) {
        ObjectNode result = json.createObjectNode();
        result.put("id", m.getId());
        result.put("version", m.getVersion());
        if (m.isErasurePending()
                || m.isDirectIdentifiersRemoved()
                || m.isArchived()
                || m.getMergedInto() != null) {
            result.put("unavailable", true);
            return result;
        }
        ObjectNode p = profile(m);
        fields.stream().sorted().forEach(field -> result.set(field, p.get(field)));
        return result;
    }

    public CreateFamilyMemberRequest validate(ObjectNode value, FamilyTree tree) {
        ObjectNode copy = value.deepCopy();
        copy.put("familyTreeId", tree.getId());
        CreateFamilyMemberRequest p;
        try {
            p = json.treeToValue(copy, CreateFamilyMemberRequest.class);
        } catch (Exception e) {
            throw GenealogyImportInput.invalid();
        }
        validator.validate(p);
        return p;
    }

    public void apply(FamilyMember m, CreateFamilyMemberRequest p) {
        m.setFullName(p.getFullName());
        m.setGender(p.getGender());
        m.setLifeStatus(p.getLifeStatus());
        m.setBirthDate(p.getBirthDate());
        m.setDeathDate(p.getDeathDate());
        m.setDeathAnniversary(p.getDeathAnniversary());
        m.setDateOfBirth(p.getDateOfBirth());
        m.setDateOfDeath(p.getDateOfDeath());
        m.setUnknownName(p.isUnknownName());
        m.setBiography(p.getBiography());
        m.setHometown(p.getHometown());
        m.setVisibility(p.getVisibility());
        m.setAvatarUrl(p.getAvatarUrl());
        m.setGenerationLevel(p.getGenerationLevel());
    }

    public static Set<String> fields(JsonNode disclosure) {
        return new TreeSet<>(
                StreamSupport.stream(disclosure.path("fields").spliterator(), false)
                        .map(JsonNode::textValue)
                        .toList());
    }
}
