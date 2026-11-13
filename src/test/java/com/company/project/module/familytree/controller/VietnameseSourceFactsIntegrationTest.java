package com.company.project.module.familytree.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class VietnameseSourceFactsIntegrationTest extends GenealogyTestFixture {
    User owner, reader;
    FamilyTree tree;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
    }

    @Test
    void lunarDeathAnniversaryHasNoInventedDeathYearOrConvertedSchedule() throws Exception {
        var body =
                Map.of(
                        "familyTreeId",
                        tree.getId(),
                        "fullName",
                        "Tổ tiên",
                        "lifeStatus",
                        "DECEASED",
                        "deathAnniversary",
                        Map.of(
                                "calendar",
                                "LUNAR",
                                "precision",
                                "DAY",
                                "qualifier",
                                "EXACT",
                                "month",
                                4,
                                "day",
                                30,
                                "leapMonth",
                                true,
                                "rawText",
                                "Giỗ ngày 30 tháng 4 nhuận"));
        var content =
                mvc.perform(
                                post("/api/v1/family-members")
                                        .header("Authorization", bearer(owner))
                                        .contentType("application/json")
                                        .content(json.writeValueAsString(body)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.deathAnniversary.day").value(30))
                        .andExpect(jsonPath("$.data.deathAnniversary.leapMonth").value(true))
                        .andExpect(jsonPath("$.data.dateOfDeath").doesNotExist())
                        .andExpect(
                                jsonPath("$.data.anniversarySchedulingStatus")
                                        .value("NOT_SCHEDULED"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = json.readTree(content).at("/data/id").asLong();
        mvc.perform(
                        patch("/api/v1/family-members/" + id)
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0,\"hometown\":\"Quê xưa\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deathAnniversary.day").value(30));
    }

    @Test
    void policyChosenWithoutGuessingLunarConversion() throws Exception {
        mvc.perform(
                        patch("/api/v1/family-trees/" + tree.getId() + "/settings")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"anniversaryLeapPolicy\":\"BOTH\",\"anniversaryDay30Policy\":\"LAST_DAY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.anniversaryLeapPolicy").value("BOTH"));
    }

    @Test
    void courtesyAndPenNamesHavePrivateSourceNotes() throws Exception {
        var body =
                Map.of(
                        "familyTreeId",
                        tree.getId(),
                        "fullName",
                        "Tên gốc",
                        "names",
                        List.of(
                                Map.of(
                                        "value",
                                        "Tên tự",
                                        "nameType",
                                        "COURTESY",
                                        "sourceNote",
                                        "Theo bia gia đình")));
        long id =
                json.readTree(
                                mvc.perform(
                                                post("/api/v1/family-members")
                                                        .header("Authorization", bearer(owner))
                                                        .contentType("application/json")
                                                        .content(json.writeValueAsString(body)))
                                        .andExpect(status().isCreated())
                                        .andExpect(
                                                jsonPath("$.data.names[0].sourceNote")
                                                        .value("Theo bia gia đình"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .at("/data/id")
                        .asLong();
        mvc.perform(get("/api/v1/family-members/" + id).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.names[0].sourceNote").doesNotExist());
    }

    @Test
    void unusualBiologicalAgeWarnsOwnerAndDoesNotBlockHistoricFact() throws Exception {
        var p = newMember(tree, "Parent");
        var c = newMember(tree, "Child");
        p.setDateOfBirth(LocalDate.of(1800, 1, 1));
        c.setDateOfBirth(LocalDate.of(1808, 1, 1));
        members.saveAndFlush(p);
        members.saveAndFlush(c);
        var mother = newMember(tree, "Mother");
        mother.setDateOfBirth(LocalDate.of(1780, 1, 1));
        members.saveAndFlush(mother);
        mvc.perform(
                        post("/api/v1/family-trees/" + tree.getId() + "/relationships")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "fromMemberId",
                                                        p.getId(),
                                                        "toMemberId",
                                                        mother.getId(),
                                                        "relationshipType",
                                                        "SPOUSE",
                                                        "partnershipState",
                                                        "ACTIVE",
                                                        "sourceNote",
                                                        "Hôn phối"))))
                .andExpect(status().isCreated());
        var body =
                Map.of(
                        "fromMemberId",
                        p.getId(),
                        "toMemberId",
                        c.getId(),
                        "relationshipType",
                        "PARENT_CHILD",
                        "parentageKind",
                        "BIOLOGICAL",
                        "parentRole",
                        "FATHER",
                        "otherParentId",
                        mother.getId(),
                        "sourceNote",
                        "Theo gia phả cũ");
        long id =
                json.readTree(
                                mvc.perform(
                                                post("/api/v1/family-trees/"
                                                                + tree.getId()
                                                                + "/relationships")
                                                        .header("Authorization", bearer(owner))
                                                        .contentType("application/json")
                                                        .content(json.writeValueAsString(body)))
                                        .andExpect(status().isCreated())
                                        .andExpect(
                                                jsonPath("$.data.warnings[0]")
                                                        .value(
                                                                "UNUSUAL_BIOLOGICAL_PARENT_AGE_REVIEW_SOURCE"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .at("/data/id")
                        .asLong();
        mvc.perform(
                        get("/api/v1/family-trees/" + tree.getId() + "/relationships/" + id)
                                .header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.warnings.length()").value(0));
    }
}
