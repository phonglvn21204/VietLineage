package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import java.util.Map;
import java.util.List;
import java.util.HashMap;

@SpringBootTest
@AutoConfigureMockMvc
class TreePresentationIntegrationTest extends GenealogyTestFixture {
    private User owner;
    private User reader;
    private FamilyTree tree;
    private FamilyMember person;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        person = newMember(tree, "Visible person");
    }

    private String endpoint() {
        return "/api/v1/family-trees/" + tree.getId() + "/presentation";
    }

    private Map<String, Object> appearance() {
        return Map.of("backgroundColor", "#f5f0e6", "pattern", "dots",
                "font", "be-vietnam", "fontSize", 14, "imageOpacity", 0.15,
                "decorations", List.of(Map.of("id", "dragon-1", "art", "phoenix",
                        "x", 70, "y", 20, "size", 30)));
    }

    @Test
    void defaultsAndSavedArtAreSharedWithAnotherAccountWithoutChangingTreeVersion() throws Exception {
        mvc.perform(get(endpoint()).header("Authorization", bearer(reader)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(0));
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "value", appearance()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
        mvc.perform(get(endpoint()).header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.value.decorations[0].art").value("phoenix"))
                .andExpect(jsonPath("$.data.value.decorations[0].x").value(70));
        assertThat(trees.findById(tree.getId()).orElseThrow().getVersion()).isEqualTo(tree.getVersion());
    }

    @Test
    void readerCannotWriteAndOutsiderCannotRead() throws Exception {
        mvc.perform(put(endpoint()).header("Authorization", bearer(reader))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "value", appearance()))))
                .andExpect(status().isForbidden());
        mvc.perform(get(endpoint()).header("Authorization", bearer(newUser())))
                .andExpect(status().isNotFound());
    }

    @Test
    void staleVersionCannotOverwriteAndNewVersionCanSave() throws Exception {
        String body = json.writeValueAsString(Map.of("expectedVersion", 0, "value", appearance()));
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json").content(body)).andExpect(status().isOk());
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json").content(body)).andExpect(status().isConflict());
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 1, "value", appearance()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(2));
    }

    @Test
    void layoutPersistsButPrivateProfilesAndOtherTreesAreNotExposed() throws Exception {
        FamilyMember hidden = newMember(tree, "Private");
        hidden.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(hidden);
        var positions = Map.of("p:" + person.getId(), Map.of("x", 100, "y", 20),
                "p:" + hidden.getId(), Map.of("x", 90, "y", 30));
        mvc.perform(put(endpoint()).queryParam("view", "layout:whole")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "value", positions))))
                .andExpect(status().isOk());
        var result = mvc.perform(get(endpoint()).queryParam("view", "layout:whole")
                .header("Authorization", bearer(reader))).andExpect(status().isOk()).andReturn();
        var saved = json.readTree(result.getResponse().getContentAsString()).path("data").path("value");
        assertThat(saved.has("p:" + person.getId())).isTrue();
        assertThat(saved.has("p:" + hidden.getId())).isFalse();
        FamilyMember foreign = newMember(newTree(newClan(newUser())), "Other tree");
        mvc.perform(put(endpoint()).queryParam("view", "layout:whole")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 1, "value",
                        Map.of("p:" + foreign.getId(), Map.of("x", 1, "y", 2))))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsArbitraryImageUrlsAndOutOfBoundsPositions() throws Exception {
        var value = new HashMap<>(appearance());
        value.put("imageUrl", "https://example.test/private.png");
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json").content(json.writeValueAsString(Map.of("expectedVersion", 0, "value", value))))
                .andExpect(status().isBadRequest());
        mvc.perform(put(endpoint()).queryParam("view", "layout:whole")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "value",
                        Map.of("p:" + person.getId(), Map.of("x", 2000001, "y", 0))))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sharedBackgroundCanBeClearedWithoutResettingLayout() throws Exception {
        var image = new HashMap<>(appearance());
        String png = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";
        image.put("imageUrl", png);
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "value", image))))
                .andExpect(status().isOk());
        mvc.perform(get(endpoint()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.value.imageUrl").value(png));
        mvc.perform(put(endpoint()).queryParam("view", "layout:all:s:all")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "value",
                        Map.of("p:" + person.getId(), Map.of("x", 0, "y", 40))))))
                .andExpect(status().isOk());
        mvc.perform(put(endpoint()).header("Authorization", bearer(owner))
                .contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 1, "value", appearance()))))
                .andExpect(status().isOk());
        mvc.perform(get(endpoint()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.value.imageUrl").doesNotExist());
        mvc.perform(get(endpoint()).queryParam("view", "layout:all:s:all").header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.value['p:" + person.getId() + "'].y").value(40));
    }

    @Test
    void membershipRevocationImmediatelyStopsReading() throws Exception {
        var membership = memberships.findAll().stream()
                .filter(m -> m.getUser().getId().equals(reader.getId()) && m.getClan().getId().equals(tree.getClan().getId()))
                .findFirst().orElseThrow();
        membership.setStatus(MembershipStatus.REMOVED);
        memberships.saveAndFlush(membership);
        mvc.perform(get(endpoint()).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }
}
