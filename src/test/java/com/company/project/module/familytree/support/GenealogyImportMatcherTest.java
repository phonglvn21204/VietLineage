package com.company.project.module.familytree.support;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.List;

class GenealogyImportMatcherTest {
    private final ObjectMapper json = new ObjectMapper();
    private JsonNode person(long id, String name, Integer year) {
        var p = json.createObjectNode().put("id", id).put("fullName", name);
        if (year != null) {
            p.putObject("birthDate").put("year", year).put("calendar", "SOLAR").put("qualifier", "EXACT");
        }
        return p;
    }

    @Test
    void matchingNameAndYearSuggestButDifferentYearRequiresReview() {
        var suggestions = GenealogyImportMatcher.suggest(List.of(person(1, "Bùi Minh Quân", 2007)),
                List.of(person(2, "BUI MINH QUAN", 2004)), json.createArrayNode(), json.createArrayNode());
        assertThat(suggestions).hasSize(1);
        assertThat(suggestions.get(0).suggested()).isFalse();
        assertThat(suggestions.get(0).conflicts()).contains("BIRTH_CONFLICT");
        assertThat(suggestions.get(0).reasons()).contains("NAME_SIMILAR").doesNotContain("NAME_MATCH");
    }

    @Test
    void missingBirthDateCannotBecomeMatchEvidence() {
        var suggestions = GenealogyImportMatcher.suggest(List.of(person(1, "An", null)),
                List.of(person(2, "An", 2004)), json.createArrayNode(), json.createArrayNode());
        assertThat(suggestions.get(0).suggested()).isFalse();
        assertThat(suggestions.get(0).reasons()).containsExactly("NAME_MATCH");
    }

    @Test
    void repeatedNamesAndDatesNeverChooseAnArbitraryPerson() {
        var suggestions = GenealogyImportMatcher.suggest(List.of(person(1, "An", 2004)),
                List.of(person(2, "An", 2004), person(3, "An", 2004)), json.createArrayNode(), json.createArrayNode());
        assertThat(suggestions).hasSize(2).allMatch(s -> !s.suggested());
    }

    @Test
    void exactNameAndYearProposeUniqueMatch() {
        var suggestions = GenealogyImportMatcher.suggest(List.of(person(1, "An", 2004)),
                List.of(person(2, "An", 2004)), json.createArrayNode(), json.createArrayNode());
        assertThat(suggestions.get(0).suggested()).isTrue();
    }

    @Test
    void hiddenAndUnknownProfilesAreNeverSuggested() {
        var hidden = (ObjectNode) person(2, "An", 2004);
        hidden.put("unavailable", true);
        assertThat(GenealogyImportMatcher.suggest(List.of(person(1, "An", 2004)), List.of(hidden),
                json.createArrayNode(), json.createArrayNode())).isEmpty();
    }

    @Test
    void sharedParentIdentitySupportsChildWithMissingBirthDate() throws Exception {
        var suggestions = GenealogyImportMatcher.suggest(List.of(person(1, "Cha", 1970), person(2, "Con", null)),
                List.of(person(3, "Cha", 1970), person(4, "Con", null)),
                json.readTree("[{\"fromMemberId\":1,\"toMemberId\":2,\"type\":\"PARENT_CHILD\"}]"),
                json.readTree("[{\"fromMemberId\":3,\"toMemberId\":4,\"type\":\"PARENT_CHILD\"}]"));
        assertThat(suggestions).allMatch(s -> s.suggested());
        assertThat(suggestions.get(1).reasons()).contains("FAMILY_MATCH");
    }

    @Test
    void reversedParentDirectionDoesNotSupportIdentity() throws Exception {
        var suggestions = GenealogyImportMatcher.suggest(List.of(person(1, "Cha", 1970), person(2, "Con", null)),
                List.of(person(3, "Cha", 1970), person(4, "Con", null)),
                json.readTree("[{\"fromMemberId\":1,\"toMemberId\":2,\"type\":\"PARENT_CHILD\"}]"),
                json.readTree("[{\"fromMemberId\":4,\"toMemberId\":3,\"type\":\"PARENT_CHILD\"}]"));
        assertThat(suggestions.get(1).suggested()).isFalse();
        assertThat(suggestions.get(1).reasons()).doesNotContain("FAMILY_MATCH");
    }

    @Test
    void disclosedAliasCanMatchButUnknownNameCannot() {
        var source = (ObjectNode) person(1, "Nguyễn Văn An", 1970);
        source.putArray("names").addObject().put("value", "Nguyễn Văn Bình");
        var targets = List.of(person(2, "Nguyen Van Binh", 1970));
        assertThat(GenealogyImportMatcher.suggest(List.of(source), targets,
                json.createArrayNode(), json.createArrayNode())).singleElement().satisfies(s -> {
                    assertThat(s.suggested()).isFalse();
                    assertThat(s.reasons()).contains("NAME_SIMILAR");
                });
        source.put("unknownName", true);
        assertThat(GenealogyImportMatcher.suggest(List.of(source), targets,
                json.createArrayNode(), json.createArrayNode())).isEmpty();
    }

    @Test
    void differentCalendarsDoNotSupplyDateEvidence() {
        var source = (ObjectNode) person(1, "An", 1970);
        ((ObjectNode) source.path("birthDate")).put("calendar", "LUNAR");
        var suggestions = GenealogyImportMatcher.suggest(List.of(source), List.of(person(2, "An", 1970)),
                json.createArrayNode(), json.createArrayNode());
        assertThat(suggestions.get(0).suggested()).isFalse();
        assertThat(suggestions.get(0).reasons()).containsExactly("NAME_MATCH");
    }

    @Test
    void huongAndHuongWithDifferentToneAreOnlySimilarEvenWithMatchingBirthAndFamily() throws Exception {
        var suggestions = GenealogyImportMatcher.suggest(
                List.of(person(1, "Mẹ", 1920), person(2, "Phạm Thị Hương", 1965)),
                List.of(person(3, "Mẹ", 1920), person(4, "Phạm Thị Hường", 1965)),
                json.readTree("[{\"fromMemberId\":1,\"toMemberId\":2,\"type\":\"PARENT_CHILD\"}]"),
                json.readTree("[{\"fromMemberId\":3,\"toMemberId\":4,\"type\":\"PARENT_CHILD\"}]"));
        var child = suggestions.stream().filter(s -> s.sourceId() == 2L).findFirst().orElseThrow();
        assertThat(child.reasons()).contains("NAME_SIMILAR", "BIRTH_MATCH", "FAMILY_MATCH").doesNotContain("NAME_MATCH");
        assertThat(child.suggested()).isFalse();
    }
}
