package com.company.project.module.familytree.support;

import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.validator.GenealogyImportInput;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.metamodel.Attribute;

import lombok.RequiredArgsConstructor;

import org.hibernate.Hibernate;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class GenealogyImportInventory {
    private final EntityManager em;
    private final ObjectMapper json;

    public List<FamilyMember> members(Long tree) {
        return bounded(
                "select m from FamilyMember m where m.familyTree.id=:id order by m.id",
                tree,
                FamilyMember.class);
    }

    public List<FamilyRelationship> relationships(Long clan) {
        return bounded(
                "select r from FamilyRelationship r where r.fromMember.familyTree.clan.id=:id or"
                        + " r.toMember.familyTree.clan.id=:id order by r.id",
                clan,
                FamilyRelationship.class);
    }

    public List<FamilyBranch> branches(Long tree) {
        return bounded(
                "select b from FamilyBranch b where b.tree.id=:id order by b.id",
                tree,
                FamilyBranch.class);
    }

    private <T> List<T> bounded(String hql, Long id, Class<T> type) {
        List<T> rows =
                em.createQuery(hql, type)
                        .setParameter("id", id)
                        .setMaxResults(40001)
                        .getResultList();
        if (rows.size() > 40000) {
            GenealogyImportAccess.conflict("IMPORT_INVENTORY_LIMIT");
        }
        return rows;
    }

    public Scope scope(GenealogyImport request, JsonNode disclosure) {
        var people = members(request.getSourceTreeId());
        if (people.size() > 10000) {
            GenealogyImportAccess.conflict("IMPORT_INVENTORY_LIMIT");
        }
        var edges = relationships(request.getSourceClanId());
        var branches = branches(request.getSourceTreeId());
        Set<Long> branchIds = new HashSet<>();
        Set<Long> selected = new HashSet<>();
        if (request.getSourceBranchId() == null) {
            people.forEach(m -> selected.add(m.getId()));
            branches.forEach(b -> branchIds.add(b.getId()));
        } else {
            var start =
                    branches.stream()
                            .filter(b -> b.getId().equals(request.getSourceBranchId()))
                            .findFirst()
                            .orElseThrow();
            if (start.getRootMember() == null) {
                GenealogyImportAccess.conflict("IMPORT_SOURCE_BRANCH_UNANCHORED");
            }
            branchIds.add(start.getId());
            ArrayDeque<Long> queue = new ArrayDeque<>();
            Map<Long, List<Long>> children = new LinkedHashMap<>();
            for (var edge : edges) {
                if (edge.getStatus() == RelationshipStatus.ACCEPTED
                        && edge.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && edge.getFromMember()
                                .getFamilyTree()
                                .getId()
                                .equals(request.getSourceTreeId())
                        && edge.getToMember()
                                .getFamilyTree()
                                .getId()
                                .equals(request.getSourceTreeId())) {
                    children.computeIfAbsent(
                                    edge.getFromMember().getId(), unused -> new ArrayList<>())
                            .add(edge.getToMember().getId());
                }
            }
            boolean changed;
            do {
                int before = selected.size() + branchIds.size();
                for (var branch : branches) {
                    if (branch.getParentBranch() != null
                                    && branchIds.contains(branch.getParentBranch().getId())
                            || branch.getRootMember() != null
                                    && selected.contains(branch.getRootMember().getId())) {
                        branchIds.add(branch.getId());
                    }
                }
                branches.stream()
                        .filter(b -> branchIds.contains(b.getId()) && b.getRootMember() != null)
                        .forEach(b -> queue.add(b.getRootMember().getId()));
                while (!queue.isEmpty()) {
                    Long id = queue.remove();
                    if (selected.add(id)) {
                        queue.addAll(children.getOrDefault(id, List.of()));
                    }
                }
                changed = before != selected.size() + branchIds.size();
            } while (changed);
            Set<Long> lineage = Set.copyOf(selected);
            edges.stream()
                    .filter(
                            e ->
                                    e.getStatus() == RelationshipStatus.ACCEPTED
                                            && RelationshipType.isPartnership(
                                                    e.getRelationshipType()))
                    .filter(
                            e ->
                                    e.getFromMember()
                                                    .getFamilyTree()
                                                    .getId()
                                                    .equals(request.getSourceTreeId())
                                            && e.getToMember()
                                                    .getFamilyTree()
                                                    .getId()
                                                    .equals(request.getSourceTreeId()))
                    .filter(
                            e ->
                                    lineage.contains(e.getFromMember().getId())
                                            || lineage.contains(e.getToMember().getId()))
                    .forEach(
                            e -> {
                                selected.add(e.getFromMember().getId());
                                selected.add(e.getToMember().getId());
                            });
        }
        Set<Long> excluded = ids(disclosure.path("excludedMemberIds"));
        if (!selected.containsAll(excluded)) {
            throw GenealogyImportInput.invalid();
        }
        selected.removeAll(excluded);
        var result = people.stream().filter(m -> selected.contains(m.getId())).toList();
        var touching =
                edges.stream()
                        .filter(
                                e ->
                                        selected.contains(e.getFromMember().getId())
                                                || selected.contains(e.getToMember().getId()))
                        .toList();
        var internal =
                touching.stream()
                        .filter(
                                e ->
                                        selected.contains(e.getFromMember().getId())
                                                && selected.contains(e.getToMember().getId()))
                        .toList();
        var boundary = touching.stream().filter(e -> !internal.contains(e)).toList();
        var scope =
                new Scope(
                        result,
                        internal,
                        boundary,
                        branches.stream()
                                .filter(b -> branchIds.contains(b.getId()))
                                .filter(
                                        b ->
                                                !(b.getStatus() == BranchStatus.ARCHIVED
                                                        && b.getRootMember() != null
                                                        && excluded.contains(
                                                                b.getRootMember().getId())))
                                .toList(),
                        selected);
        if (disclosure.has("scopeMemberIds")
                && (!ids(disclosure.path("scopeMemberIds")).equals(scope.ids())
                        || !ids(disclosure.path("scopeRelationshipIds"))
                                .equals(
                                        scope.internal().stream()
                                                .map(FamilyRelationship::getId)
                                                .collect(Collectors.toSet()))
                        || !ids(disclosure.path("scopeBranchIds"))
                                .equals(
                                        scope.branches().stream()
                                                .map(FamilyBranch::getId)
                                                .collect(Collectors.toSet())))) {
            GenealogyImportAccess.conflict("IMPORT_SOURCE_SCOPE_CHANGED");
        }
        return scope;
    }

    public Map<String, List<Object>> dependencies(Set<Long> ids) {
        Map<String, List<Object>> result = new TreeMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        for (var type : em.getMetamodel().getEntities()) {
            List<String> predicates =
                    type.getSingularAttributes().stream()
                            .filter(a -> a.getJavaType() == FamilyMember.class)
                            .map(a -> "r." + a.getName() + ".id in :ids")
                            .sorted()
                            .toList();
            if (predicates.isEmpty()) {
                continue;
            }
            List<Object> rows =
                    em.createQuery(
                                    "select r from "
                                            + type.getName()
                                            + " r where "
                                            + String.join(" or ", predicates),
                                    Object.class)
                            .setParameter("ids", ids)
                            .setMaxResults(40001)
                            .getResultList();
            if (rows.size() > 40000) {
                GenealogyImportAccess.conflict("IMPORT_INVENTORY_LIMIT");
            }
            result.put(type.getName(), rows);
        }
        return result;
    }

    public Map<String, Object> fact(Object entity) {
        var type = em.getMetamodel().entity(Hibernate.getClass(entity));
        var bean = PropertyAccessorFactory.forBeanPropertyAccess(entity);
        Map<String, Object> result = new TreeMap<>();
        result.put("entity", type.getName());
        for (var a : type.getSingularAttributes()) {
            Object value = bean.getPropertyValue(a.getName());
            if (a.getPersistentAttributeType() == Attribute.PersistentAttributeType.MANY_TO_ONE
                    || a.getPersistentAttributeType()
                            == Attribute.PersistentAttributeType.ONE_TO_ONE) {
                value =
                        value == null
                                ? null
                                : em.getEntityManagerFactory()
                                        .getPersistenceUnitUtil()
                                        .getIdentifier(value);
            }
            result.put(a.getName(), value);
        }
        return result;
    }

    public void lockPeople(List<FamilyMember> people) {
        people.stream()
                .sorted(Comparator.comparing(FamilyMember::getId))
                .forEach(m -> em.refresh(m, LockModeType.PESSIMISTIC_WRITE));
    }

    public String hash(Object value) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            try (var stream = new DigestOutputStream(OutputStream.nullOutputStream(), digest);
                    var generator = json.getFactory().createGenerator(stream)) {
                writeCanonical(json.valueToTree(value), generator);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException | IOException failure) {
            throw new IllegalStateException("Unable to fingerprint genealogy import", failure);
        }
    }

    private void writeCanonical(JsonNode value, JsonGenerator generator) throws IOException {
        if (value.isObject()) {
            generator.writeStartObject();
            List<String> fields = new ArrayList<>();
            value.fieldNames().forEachRemaining(fields::add);
            fields.sort(String::compareTo);
            for (String field : fields) {
                generator.writeFieldName(field);
                writeCanonical(value.get(field), generator);
            }
            generator.writeEndObject();
        } else if (value.isArray()) {
            generator.writeStartArray();
            for (JsonNode element : value) {
                writeCanonical(element, generator);
            }
            generator.writeEndArray();
        } else {
            generator.writeTree(value);
        }
    }

    public static Set<Long> ids(JsonNode node) {
        Set<Long> result = new HashSet<>();
        node.forEach(n -> result.add(n.longValue()));
        return result;
    }

    public record Scope(
            List<FamilyMember> people,
            List<FamilyRelationship> internal,
            List<FamilyRelationship> boundary,
            List<FamilyBranch> branches,
            Set<Long> ids) {}
}
