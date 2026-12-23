package com.company.project.module.familytree.support;

import com.company.project.module.familytree.dto.request.GenealogyImportCommands.MatchSuggestion;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;

/** Suggestions use disclosed facts only. They never establish identity without owner review. */
public final class GenealogyImportMatcher {
    private GenealogyImportMatcher() {}

    public static List<MatchSuggestion> suggest(List<JsonNode> sources, List<JsonNode> targets,
            JsonNode sourceEdges, JsonNode targetEdges) {
        Map<String, List<JsonNode>> index = new HashMap<>();
        for (var target : targets) {
            for (var name : names(target)) {
                index.computeIfAbsent(name, key -> new ArrayList<>()).add(target);
            }
        }
        List<MatchSuggestion> matches = new ArrayList<>();
        for (var source : sources) {
            Set<Long> seen = new HashSet<>();
            for (var name : names(source)) {
                for (var target : index.getOrDefault(name, List.of())) {
                    if (!seen.add(target.path("id").asLong())) {
                        continue;
                    }
                    boolean exactName = exactNames(source).stream().anyMatch(exactNames(target)::contains);
                    List<String> reasons = new ArrayList<>(List.of(exactName ? "NAME_MATCH" : "NAME_SIMILAR"));
                    List<String> conflicts = new ArrayList<>();
                    compareDate(source.path("birthDate"), target.path("birthDate"), "BIRTH", reasons, conflicts);
                    compareDate(source.path("deathDate"), target.path("deathDate"), "DEATH", reasons, conflicts);
                    String a = source.path("gender").asText("UNKNOWN"), b = target.path("gender").asText("UNKNOWN");
                    if (Set.of("MALE", "FEMALE").contains(a) && Set.of("MALE", "FEMALE").contains(b) && !a.equals(b)) {
                        conflicts.add("GENDER_CONFLICT");
                    }
                    matches.add(new MatchSuggestion(source.path("id").asLong(), target.path("id").asLong(),
                            reasons, conflicts, exactName && conflicts.isEmpty() && reasons.contains("BIRTH_MATCH")));
                    if (matches.size() > 10000) {
                        GenealogyImportAccess.conflict("IMPORT_DUPLICATE_LIMIT");
                    }
                }
            }
        }
        Map<Long, Long> anchors = new HashMap<>();
        unique(matches).forEach(m -> anchors.put(m.sourceId(), m.targetId()));
        var sourceRelations = relations(sourceEdges);
        var targetRelations = relations(targetEdges);
        List<MatchSuggestion> expanded = new ArrayList<>();
        for (var match : matches) {
            List<String> reasons = new ArrayList<>(match.reasons());
            boolean relative = sourceRelations.getOrDefault(match.sourceId(), Map.of()).entrySet().stream()
                    .anyMatch(edge -> anchors.containsKey(edge.getKey())
                            && edge.getValue().stream().anyMatch(kind -> targetRelations
                                    .getOrDefault(match.targetId(), Map.of())
                                    .getOrDefault(anchors.get(edge.getKey()), Set.of()).contains(kind)));
            if (relative) {
                reasons.add("FAMILY_MATCH");
            }
            expanded.add(new MatchSuggestion(match.sourceId(), match.targetId(), reasons, match.conflicts(),
                    match.reasons().contains("NAME_MATCH") && match.conflicts().isEmpty() && (match.suggested() || relative)));
        }
        var selected = new HashSet<>(unique(expanded));
        return expanded.stream().map(m -> new MatchSuggestion(m.sourceId(), m.targetId(), m.reasons(), m.conflicts(),
                selected.contains(m))).toList();
    }

    private static List<MatchSuggestion> unique(List<MatchSuggestion> matches) {
        Map<Long, Integer> sourceCounts = new HashMap<>(), targetCounts = new HashMap<>();
        for (var m : matches) {
            if (m.suggested()) {
                sourceCounts.merge(m.sourceId(), 1, Integer::sum);
                targetCounts.merge(m.targetId(), 1, Integer::sum);
            }
        }
        return matches.stream().filter(m -> m.suggested() && sourceCounts.get(m.sourceId()) == 1
                && targetCounts.get(m.targetId()) == 1).toList();
    }

    private static Map<Long, Map<Long, Set<String>>> relations(JsonNode edges) {
        Map<Long, Map<Long, Set<String>>> result = new HashMap<>();
        for (var edge : edges) {
            long from = edge.path("fromMemberId").asLong(), to = edge.path("toMemberId").asLong();
            String type = edge.path("type").asText();
            boolean spouse = Set.of("SPOUSE", "PARTNER").contains(type);
            if (from == to) continue;
            result.computeIfAbsent(from, key -> new HashMap<>())
                    .computeIfAbsent(to, key -> new HashSet<>()).add(type + (spouse ? "" : ":OUT"));
            result.computeIfAbsent(to, key -> new HashMap<>())
                    .computeIfAbsent(from, key -> new HashSet<>()).add(type + (spouse ? "" : ":IN"));
        }
        return result;
    }

    private static Set<String> names(JsonNode person) {
        Set<String> result = new HashSet<>();
        if (person.path("unavailable").asBoolean() || person.path("unknownName").asBoolean()) {
            return result;
        }
        addName(result, person.path("fullName").asText(""));
        for (var alias : person.path("names")) {
            addName(result, alias.path("value").asText(""));
        }
        return result;
    }

    private static Set<String> exactNames(JsonNode person) {
        Set<String> result = new HashSet<>();
        addExactName(result, person.path("fullName").asText(""));
        for (var alias : person.path("names")) {
            addExactName(result, alias.path("value").asText(""));
        }
        return result;
    }

    private static void addExactName(Set<String> names, String value) {
        if (!value.isBlank()) names.add(VietnameseNameNormalizer.display(value).toLowerCase(Locale.ROOT));
    }

    private static void addName(Set<String> names, String value) {
        String name = VietnameseNameNormalizer.search(value);
        if (name != null && !name.isBlank()) {
            names.add(name);
        }
    }

    private static void compareDate(JsonNode a, JsonNode b, String label, List<String> reasons, List<String> conflicts) {
        if (!a.path("year").isIntegralNumber() || !b.path("year").isIntegralNumber()
                || !a.path("calendar").equals(b.path("calendar"))
                || !"EXACT".equals(a.path("qualifier").asText()) || !"EXACT".equals(b.path("qualifier").asText())) {
            return;
        }
        for (String part : List.of("year", "month", "day", "leapMonth")) {
            if (a.hasNonNull(part) && b.hasNonNull(part) && !a.path(part).equals(b.path(part))) {
                conflicts.add(label + "_CONFLICT");
                return;
            }
        }
        reasons.add(label + "_MATCH");
    }
}
