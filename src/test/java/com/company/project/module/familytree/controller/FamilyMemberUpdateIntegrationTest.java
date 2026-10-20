package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyMemberUpdateIntegrationTest extends GenealogyTestFixture {
    private User owner, reader;
    private FamilyTree tree;
    private FamilyMember member;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        member = newMember(tree, "Nguyễn Văn An");
        membership(reader, clan, MembershipStatus.ACTIVE);
    }

    @Test
    void unicodeSingleCharacterAndUnknownLifeAreAccepted() throws Exception {
        mvc.perform(
                        post("/api/v1/family-members")
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "familyTreeId",
                                                        tree.getId(),
                                                        "fullName",
                                                        "Đ"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.fullName").value("Đ"))
                .andExpect(jsonPath("$.data.lifeStatus").value("UNKNOWN"));
    }

    @Test
    void partialBirthNeverCreatesLegacyJanuaryFirst() throws Exception {
        JsonNode result =
                patchOwner(
                        "{\"expectedVersion\":0,\"birthDate\":{\"calendar\":\"SOLAR\",\"precision\":\"YEAR\",\"qualifier\":\"EXACT\",\"year\":1900}}");
        assertThat(result.at("/data/birthDate/year").intValue()).isEqualTo(1900);
        assertThat(
                        result.at("/data/dateOfBirth").isMissingNode()
                                || result.at("/data/dateOfBirth").isNull())
                .isTrue();
        assertThat(result.at("/data/version").longValue()).isEqualTo(1);
    }

    @Test
    void lunarDatePreservesUnknownLeapAndNoConversion() throws Exception {
        JsonNode result =
                patchOwner(
                        "{\"expectedVersion\":0,\"deathDate\":{\"calendar\":\"LUNAR\",\"precision\":\"DAY\",\"qualifier\":\"EXACT\",\"month\":7,\"day\":15}}");
        assertThat(result.at("/data/lifeStatus").textValue()).isEqualTo("DECEASED");
        assertThat(result.at("/data/lunarConversionStatus").textValue()).isEqualTo("NOT_CONVERTED");
    }

    @Test
    void deceasedCanHaveNoDateAndMissingIsDistinct() throws Exception {
        patchOwner("{\"expectedVersion\":0,\"lifeStatus\":\"DECEASED\"}");
        JsonNode result = patchOwner("{\"expectedVersion\":1,\"lifeStatus\":\"MISSING\"}");
        assertThat(result.at("/data/lifeStatus").textValue()).isEqualTo("MISSING");
    }

    @Test
    void omissionPreservesAndNullClearsOptionalField() throws Exception {
        patchOwner("{\"expectedVersion\":0,\"biography\":\"nguồn gia đình\"}");
        JsonNode preserved = patchOwner("{\"expectedVersion\":1,\"hometown\":\"Huế\"}");
        assertThat(preserved.at("/data/biography").textValue()).isEqualTo("nguồn gia đình");
        patchOwner("{\"expectedVersion\":2,\"biography\":null}");
        assertThat(members.findById(member.getId()).orElseThrow().getBiography()).isNull();
    }

    @Test
    void invalidCombinedEditRollsBackWholeProfile() throws Exception {
        patchStatus(
                "{\"expectedVersion\":0,\"fullName\":\"Tên mới\",\"dateOfBirth\":\"2000-01-01\",\"dateOfDeath\":\"1999-12-31\"}",
                400);
        assertThat(members.findById(member.getId()).orElseThrow().getFullName())
                .isEqualTo("Nguyễn Văn An");
    }

    @Test
    void incompatibleLegacyAndNewDatesAreRejected() throws Exception {
        patchStatus(
                "{\"expectedVersion\":0,\"dateOfBirth\":\"1900-01-01\",\"birthDate\":{\"calendar\":\"SOLAR\",\"precision\":\"YEAR\",\"qualifier\":\"EXACT\",\"year\":1900}}",
                400);
    }

    @Test
    void wrongVersionAndSensitiveFieldsAreRejected() throws Exception {
        patchStatus("{\"expectedVersion\":1,\"fullName\":\"Tên mới\"}", 409);
        patchStatus("{\"expectedVersion\":0,\"userId\":1}", 400);
        patchStatus("{\"expectedVersion\":0,\"branchId\":1}", 400);
        patchStatus("{\"expectedVersion\":0,\"lifeStatus\":1}", 400);
        patchStatus("{\"expectedVersion\":0,\"fullName\":null}", 400);
    }

    @Test
    void readerCannotEdit() throws Exception {
        mvc.perform(
                        patch("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(reader))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedVersion\":0,\"fullName\":\"Tên mới\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aliasesRespectIndependentVisibility() throws Exception {
        patchOwner(
                "{\"expectedVersion\":0,\"names\":[{\"value\":\"Tên tục\",\"visibility\":\"RESTRICTED\"},{\"value\":\"An\",\"visibility\":\"MEMBERS_ONLY\"}]}");
        mvc.perform(
                        get("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.names.length()").value(1))
                .andExpect(jsonPath("$.data.names[0].value").value("An"));
    }

    @Test
    void privateMemberExcludedFromCountsAndDetails() throws Exception {
        patchOwner("{\"expectedVersion\":0,\"visibility\":\"RESTRICTED\"}");
        mvc.perform(
                        get("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get("/api/v1/family-members")
                                .param("familyTreeId", tree.getId().toString())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void replacementNamesDoesNotLeaveDuplicatesAndIncrementsVersion() throws Exception {
        JsonNode first = patchOwner("{\"expectedVersion\":0,\"names\":[{\"value\":\"An\"}]}");
        assertThat(first.at("/data/version").longValue()).isEqualTo(1);
        JsonNode result = patchOwner("{\"expectedVersion\":1,\"names\":[{\"value\":\"An\"}]}");
        assertThat(result.at("/data/names").size()).isEqualTo(1);
        assertThat(result.at("/data/version").longValue()).isEqualTo(2);
        patchStatus(
                "{\"expectedVersion\":2,\"names\":[{\"value\":\"An\"},{\"value\":\"An\"}]}", 400);
    }

    private JsonNode patchOwner(String body) throws Exception {
        var result =
                mvc.perform(
                                patch("/api/v1/family-members/{id}", member.getId())
                                        .header("Authorization", bearer(owner))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isOk())
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private void patchStatus(String body, int statusCode) throws Exception {
        mvc.perform(
                        patch("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().is(statusCode));
    }
}
