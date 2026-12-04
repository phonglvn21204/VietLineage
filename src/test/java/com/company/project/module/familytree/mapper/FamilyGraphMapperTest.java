package com.company.project.module.familytree.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

class FamilyGraphMapperTest {
    @Test
    void graphHttpContractKeepsDatesRelationshipFlagsAndOnlyAuthorizedFields() {
        FamilyGraphMapper mapper = Mappers.getMapper(FamilyGraphMapper.class);
        var date = LocalDate.of(1900, 1, 2);
        var node =
                new FamilyGraphSnapshot.Node(
                        1L,
                        "Đỗ Ánh",
                        Gender.UNKNOWN,
                        LifeStatus.UNKNOWN,
                        1900,
                        date,
                        date,
                        null,
                        null,
                        false,
                        null,
                        "https://cdn.example/avatar.png");
        var bounds =
                new FamilyGraphSnapshot.Bounds(
                        GenealogyCalendar.SOLAR,
                        DatePrecision.DAY,
                        DateQualifier.EXACT,
                        date,
                        date);
        var edge =
                new FamilyGraphSnapshot.Edge(
                        3L,
                        2L,
                        1L,
                        4L,
                        RelationshipType.PARENT_CHILD,
                        ParentageKind.BIOLOGICAL,
                        ParentRole.FATHER,
                        null,
                        null,
                        null,
                        bounds,
                        null);
        var response =
                new FamilyGraphResponse(
                        9L,
                        7L,
                        1L,
                        GraphDirection.FAMILY,
                        2,
                        List.of(mapper.toNode(node)),
                        List.of(mapper.toEdge(edge)),
                        false,
                        false,
                        "SCOPE_COMPLETE");
        var json =
                new ObjectMapper()
                        .findAndRegisterModules()
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                        .valueToTree(response);
        var person = json.path("nodes").get(0);
        var fieldNames = new ArrayList<String>();
        person.fieldNames().forEachRemaining(fieldNames::add);
        assertThat(fieldNames)
                .containsExactlyInAnyOrder(
                        "id",
                        "fullName",
                        "gender",
                        "lifeStatus",
                        "birthYear",
                        "earliestBirth",
                        "latestBirth",
                        "earliestDeath",
                        "latestDeath",
                        "archived",
                        "mergedIntoId",
                        "avatarUrl");
        assertThat(person.path("earliestBirth").asText()).isEqualTo("1900-01-02");
        assertThat(person.path("avatarUrl").asText()).isEqualTo("https://cdn.example/avatar.png");
        var relationship = json.path("edges").get(0);
        assertThat(relationship.path("parent").asBoolean()).isTrue();
        assertThat(relationship.path("partnership").asBoolean(true)).isFalse();
        assertThat(relationship.path("role").asText()).isEqualTo("FATHER");
        assertThat(relationship.path("validFrom").path("earliest").asText())
                .isEqualTo("1900-01-02");
        assertThat(relationship.path("validFrom").path("qualifier").asText()).isEqualTo("EXACT");
    }
}
