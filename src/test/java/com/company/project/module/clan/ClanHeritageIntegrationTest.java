package com.company.project.module.clan;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanHeritageProfileRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.repository.LocationRepository;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import java.util.UUID;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClanHeritageIntegrationTest extends GenealogyTestFixture {
    @Autowired ClanHeritageProfileRepository profiles;
    @Autowired LocationRepository locations;
    @Autowired ClanRoleRepository roles;
    User owner, reader;
    Clan clan;
    FamilyMember founder;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        clan = newClan(owner);
        founder = newMember(newTree(clan), "Thủy tổ");
        membership(reader, clan, MembershipStatus.ACTIVE);
    }

    @Test
    void emptyReadDoesNotWriteAndCreateClanBootstrapsEmptyProfile() throws Exception {
        long before = profiles.count();
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.configured").value(false));
        assertThat(profiles.count()).isEqualTo(before);
        String result = mvc.perform(post("/api/v1/clans").header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Dòng họ mới", "code", "H-" + UUID.randomUUID()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(profiles.findByClanId(json.readTree(result).path("data").path("id").longValue())).isPresent();
    }

    @Test
    void patchPersistsReferencesAndRecurringLunarDateAndRejectsStaleVersion() throws Exception {
        Location temple = location(clan, LocationVisibility.MEMBERS_ONLY);
        String body = """
                {"expectedVersion":0,"originHistory":"Lịch sử dòng họ","ancestralHomeland":"Bản quán cũ",
                 "founderMemberId":%d,"templeLocationIds":[%d],
                 "ancestralAnniversary":{"calendar":"LUNAR","precision":"DAY","qualifier":"EXACT",
                   "month":3,"day":10,"leapMonth":false}}
                """.formatted(founder.getId(), temple.getId());
        String response = mvc.perform(patch(route()).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.ancestralTemples[0].id").value(temple.getId()))
                .andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(response).path("data").path("ancestralAnniversary").path("year").isNull()).isTrue();
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.founderName").value("Thủy tổ"))
                .andExpect(jsonPath("$.data.originHistory").value("Lịch sử dòng họ"));
        mvc.perform(patch(route()).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void omittedFieldsArePreservedAndExplicitNullClearsReferences() throws Exception {
        update("{\"expectedVersion\":0,\"originHistory\":\"Nguồn gốc\",\"founderMemberId\":" + founder.getId() + "}");
        update("{\"expectedVersion\":1,\"ancestralHomeland\":\"Quê cũ\"}");
        mvc.perform(patch(route()).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":2,\"founderMemberId\":null,\"ancestralHomeland\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.originHistory").value("Nguồn gốc"))
                .andExpect(jsonPath("$.data.founderMemberId").doesNotExist())
                .andExpect(jsonPath("$.data.ancestralHomeland").doesNotExist());
    }

    @Test
    void privateAndErasedReferencesNeverLeakThroughHeritage() throws Exception {
        Location secret = location(clan, LocationVisibility.PRIVATE);
        update("{\"expectedVersion\":0,\"founderMemberId\":" + founder.getId()
                + ",\"tombLocationIds\":[" + secret.getId() + "]}");
        founder.setVisibility(GenealogyVisibility.RESTRICTED);
        founder = members.saveAndFlush(founder);
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.founderMemberId").doesNotExist())
                .andExpect(jsonPath("$.data.founderName").doesNotExist())
                .andExpect(jsonPath("$.data.ancestralTombs.length()").value(0));
        founder.setDirectIdentifiersRemoved(true);
        members.saveAndFlush(founder);
        mvc.perform(get(route()).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.data.founderMemberId").doesNotExist());
    }

    @Test
    void foreignReferencesRollBackTheEntirePatch() throws Exception {
        Clan other = newClan(newUser());
        Location foreign = location(other, LocationVisibility.PUBLIC);
        mvc.perform(patch(route()).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"originHistory\":\"Must rollback\",\"templeLocationIds\":[" + foreign.getId() + "]}"))
                .andExpect(status().isNotFound());
        assertThat(profiles.findByClanId(clan.getId())).isEmpty();
        FamilyMember foreignFounder = newMember(newTree(other), "Other ancestor");
        mvc.perform(patch(route()).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"founderMemberId\":" + foreignFounder.getId() + "}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyOwnerWritesAndOutsidersCannotRead() throws Exception {
        mvc.perform(patch(route()).header("Authorization", bearer(reader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"sourceNote\":\"test\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(route()).header("Authorization", bearer(newUser()))).andExpect(status().isNotFound());
        mvc.perform(get(route())).andExpect(status().isUnauthorized());
    }

    @Test
    void managerCanReadButCannotManageHeritageOrBranches() throws Exception {
        ClanRole role = roles.saveAndFlush(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_MANAGER)
                .name("Manager").build());
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setRole(role);
        memberships.saveAndFlush(membership);
        mvc.perform(get(route()).header("Authorization", bearer(reader))).andExpect(status().isOk());
        mvc.perform(patch(route()).header("Authorization", bearer(reader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"originHistory\":\"Denied\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/family-trees/" + founder.getFamilyTree().getId() + "/branches")
                        .header("Authorization", bearer(reader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Denied\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidDatesUnknownFieldsAndCoercedIdsAreRejected() throws Exception {
        for (String body : new String[]{"{\"expectedVersion\":0,\"ownerId\":1}",
                "{\"expectedVersion\":0,\"founderMemberId\":\"1\"}",
                "{\"expectedVersion\":0,\"templeLocationIds\":[1,1]}",
                "{\"expectedVersion\":0,\"ancestralAnniversary\":{\"calendar\":\"LUNAR\",\"precision\":\"DAY\",\"qualifier\":\"EXACT\",\"month\":1,\"day\":31}}"}) {
            mvc.perform(patch(route()).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void referencedLocationMustBeUnlinkedBeforeDeletion() throws Exception {
        Location tomb = location(clan, LocationVisibility.MEMBERS_ONLY);
        update("{\"expectedVersion\":0,\"tombLocationIds\":[" + tomb.getId() + "]}");
        String target = "/api/v1/clans/" + clan.getId() + "/locations/" + tomb.getId();
        mvc.perform(delete(target).header("Authorization", bearer(owner))).andExpect(status().isConflict());
        update("{\"expectedVersion\":1,\"tombLocationIds\":[]}");
        mvc.perform(delete(target).header("Authorization", bearer(owner))).andExpect(status().isNoContent());
    }

    private Location location(Clan target, LocationVisibility visibility) {
        return locations.saveAndFlush(Location.builder().clan(target).name("Di tích").visibility(visibility).build());
    }

    private void update(String body) throws Exception {
        mvc.perform(patch(route()).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private String route() {
        return "/api/v1/clans/" + clan.getId() + "/heritage-profile";
    }
}
